#!/usr/bin/env python3
"""Build and validate GTIE quest content. Exports are staging files, never installed automatically."""
import base64, csv, html, json, re, uuid
from pathlib import Path
from collections import Counter
from typing import NamedTuple
ROOT=Path(__file__).resolve().parents[1]
LOCALES=('en_US','ru_RU','de_DE')
TIERS={s:i for i,s in enumerate('Steam LV MV HV EV IV LuV ZPM UV UHV UEV UIV UMV UXV'.split())}
NAMESPACE=uuid.UUID('f618e25f-8cd2-4199-82c4-5c0ba4be459e')
KEY=re.compile(r'^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)?$')
def require(ok,msg):
    if not ok: raise ValueError(msg)
def read(path):
    return list(csv.reader((line for line in path.read_text(encoding='utf-8').splitlines() if line.strip() and not line.startswith('#')),delimiter='|',quoting=csv.QUOTE_NONE))
def uid(key):return uuid.uuid5(NAMESPACE,key)
def idparts(key, field='questID'):
    b=uid(key).bytes
    return {f'{field}High:4': int.from_bytes(b[:8], 'big', signed=True),
            f'{field}Low:4': int.from_bytes(b[8:], 'big', signed=True)}


# The catalog target is a stable design key. Only these retrievals have registered stacks.
# Values are (target, required count, registry name, metadata). A quest may require several batches.
RETRIEVALS = {
    'network.transceiver': ('data_transceiver', 2, 'gtie:data_transceiver', 0),
    'network.cable': ('data_cable', 8, 'gtie:data_cable', 0),
    'network.cover': ('monitoring_cover', 1, 'gtie:monitoring_cover', 0),
    'network.tool': ('configuration_tool', 1, 'gtie:configuration_tool', 0),
    'network.processor': ('control_processor', 2, 'gtie:control_processor', 0),
    'network.controller': ('industrial_controller', 1, 'gregtech:gt.blockmachines', 29300),
    'network.terminal': ('industrial_terminal', 1, 'gtie:industrial_terminal', 0),
}


class Event(NamedTuple):
    target: str
    icon: str
    parents: list
    count: int = 1
    task: str = ''


# The one- and eight-host objectives share a catalog target. BQ needs a distinct factory per task.
EVENTS = {
    'network.power': Event('controller_powered', 'network.controller', ['network.controller']),
    'network.connect': Event('sensors_connected', 'network.cover', ['network.power', 'network.cover', 'network.cable']),
    'network.telemetry': Event('telemetry_seen', 'network.terminal', ['network.connect', 'network.terminal']),
    'network.diagnose': Event('disconnect_recovered', 'network.cable', ['network.telemetry']),
    'network.expand': Event('sensors_connected', 'network.cover', ['network.diagnose'],
                            count=8, task='eight_machines_connected'),
}
STAGED = (*RETRIEVALS, *EVENTS)
LINE_KEY = 'chapter/network'
# Coordinates in BQ's 24-pixel cells. Keep a lane for each prerequisite branch.
NETWORK_LAYOUT = {
    'network.transceiver': (0, 3),
    'network.cable': (2, 0), 'network.cover': (2, 2),
    'network.tool': (2, 4), 'network.processor': (2, 6),
    'network.controller': (4, 5),
    'network.power': (6, 4), 'network.terminal': (6, 6),
    'network.connect': (8, 2), 'network.telemetry': (10, 4),
    'network.diagnose': (12, 4), 'network.expand': (14, 4),
}


def validate_catalog(quests):
    original = read(ROOT / 'questbook/ids.tsv')
    require(len(original) == len(dict(original)) == 62, 'invalid original quest ID list')
    for key, expected in original:
        require(key in quests and quests[key]['uuid'] == expected, f'missing or changed quest ID {key}')

    items = {key for key, quest in quests.items() if quest['objective']['kind'] == 'item'}
    require(items == RETRIEVALS.keys(), f'unsupported or missing retrievals: {sorted(items ^ RETRIEVALS.keys())}')
    for key, (target, count, _, _) in RETRIEVALS.items():
        quest = quests[key]
        obj = quest['objective']
        require((obj['target'], obj['count']) == (target, count), f'wrong retrieval objective {key}')
        parents = quest['requires']
        require(len(parents) == len(set(parents)) and set(parents) <= items,
                f'duplicate or unstaged prerequisite for {key}')

    for key, event in EVENTS.items():
        require(quests[key]['objective'] == {'kind': 'event', 'target': event.target, 'count': event.count},
                f'wrong event objective {key}')
        require(quests[key]['requires'] == event.parents, f'wrong prerequisite for {key}')


def bq_uuid(key):
    return base64.urlsafe_b64encode(uid('quest/' + key).bytes).decode('ascii')


def quest_fragment(quest):
    key = quest['key']
    event = EVENTS.get(key)
    _, count, registry, damage = RETRIEVALS[event.icon if event else key]

    def stack(amount):
        return {'Count:3': amount, 'Damage:2': damage, 'OreDict:8': '', 'id:8': registry}

    if event:
        task = {'taskID:8': 'gtie:' + (event.task or event.target), 'index:3': 0}
    else:
        task = {
            'taskID:8': 'bq_standard:retrieval', 'index:3': 0,
            'autoConsume:1': 0, 'consume:1': 0, 'groupDetect:1': 0, 'requireOnlyOneItem:1': 0,
            'ignoreNBT:1': 1, 'partialMatch:1': 1, 'requiredItems:9': {'0:10': stack(count)},
        }
    # BQ 3.8.92 reads UUID translation keys and otherwise displays these values literally.
    english = quest['texts']['en_US']
    properties = {
        'name:8': english['title'], 'desc:8': english['description'], 'icon:10': stack(1),
        'autoClaim:1': 0, 'countAsQuest:1': 1, 'globalShare:1': 0, 'isMain:1': 1,
        'isSilent:1': 0, 'lockedProgress:1': 0, 'questLogic:8': 'AND', 'taskLogic:8': 'AND',
        'repeatTime:3': -1, 'simultaneous:1': 0, 'visibility:8': 'NORMAL',
    }
    return {
        **idparts('quest/' + key),
        'preRequisites:9': {f'{i}:10': idparts('quest/' + p) for i, p in enumerate(quest['requires'])},
        'properties:10': {'betterquesting:10': properties},
        'tasks:9': {'0:10': task}, 'rewards:9': {},
    }


def network_line(chapter, fragments):
    require(set(NETWORK_LAYOUT) == fragments.keys(), 'missing or unexpected network line member')
    require(len(set(NETWORK_LAYOUT.values())) == len(NETWORK_LAYOUT), 'overlapping network line entries')
    return {
        **idparts(LINE_KEY, 'questLineID'), 'order:3': 0,
        'properties:10': {'betterquesting:10': {
            'name:8': chapter['titles']['en_US'], 'desc:8': chapter['tier'],
            'icon:10': fragments['network.controller']['properties:10']['betterquesting:10']['icon:10'],
            'visibility:8': 'NORMAL',
        }},
        'quests:9': {
            f'{i}:10': {**idparts('quest/' + key), 'x:3': x * 24, 'y:3': y * 24,
                        'sizeX:3': 24, 'sizeY:3': 24}
            for i, (key, (x, y)) in enumerate(NETWORK_LAYOUT.items())
        },
    }


def network_content(chapters, quests):
    fragments = {key: quest_fragment(quests[key]) for key in STAGED}
    # BQ 3.8.92 resets personal claim flags on party changes. Never stage an unguarded payout.
    for key, fragment in fragments.items():
        require(fragment.get('rewards:9') == {}, f'unsafe BQ reward on {key}')
    return fragments, network_line(chapters['network'], fragments)


def stage_quests(chapters, quests, out):
    directory = out / 'bq-staging'
    files = {key: directory / f'{key}-{bq_uuid(key)}.json' for key in STAGED}
    extra = set(directory.rglob('*.json')) - set(files.values())
    require(not extra, f'unexpected staged quests, move aside before regenerating: {sorted(extra)}')
    chapter = chapters['network']
    line_id = base64.urlsafe_b64encode(uid(LINE_KEY).bytes).decode('ascii')
    line_file = out / 'bq-lines' / f'network-{line_id}.json'
    extra = set(line_file.parent.rglob('*.json')) - {line_file}
    require(not extra, f'unexpected staged lines, move aside before regenerating: {sorted(extra)}')
    fragments, line = network_content(chapters, quests)
    for key, path in files.items():
        save(path, fragments[key])
    save(line_file, line)
    languages = out / 'bq-lang'
    languages.mkdir(exist_ok=True)
    for locale in LOCALES:
        lines = []
        for key in STAGED:
            prefix = 'betterquesting.quest.' + bq_uuid(key).rstrip('=')
            texts = quests[key]['texts'][locale]
            for suffix, field in [('name', 'title'), ('desc', 'description')]:
                value = texts[field].replace('%', '%%')
                lines.append(f'{prefix}.{suffix}={value}')
        prefix = 'betterquesting.questline.' + line_id.rstrip('=')
        lines.append(f"{prefix}.name=" + chapter['titles'][locale].replace('%', '%%'))
        lines.append(f"{prefix}.desc=" + chapter['tier'].replace('%', '%%'))
        (languages / f'{locale}.lang').write_text('\n'.join(lines) + '\n', encoding='utf-8')


def save(path,obj):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
def load():
    chapters={}; quests={}
    for r in read(ROOT/'questbook/chapters.tsv'):
        require(len(r)==5,f'bad chapter: {r}'); k,t,*names=r
        require(KEY.fullmatch(k) and k not in chapters,f'duplicate/invalid chapter {k}')
        require(all(names),f'missing chapter translation {k}')
        chapters[k]={'key':k,'tier':t,'titles':dict(zip(LOCALES,names))}
    parts=sorted((ROOT/'questbook/parts').glob('*.tsv'))
    require(bool(parts),'missing quest catalog')
    for r in [row for part in parts for row in read(part)]:
        require(len(r)==10,f'bad quest: {r[:4]}'); k,t,parents,obj,*texts=r
        require(KEY.fullmatch(k) and '.' in k and k not in quests,f'duplicate/invalid key {k}')
        require(k.split('.')[0] in chapters and t in TIERS,f'bad tier/chapter {k}')
        kind,target,count=obj.split(':'); count=int(count)
        require(kind in ('item','event') and KEY.fullmatch(target) and 0<count<=1000000,f'bad objective {k}')
        require(all(x.strip() for x in texts),f'missing translation {k}')
        quests[k]={'key':k,'uuid':str(uid('quest/'+k)),'chapter':k.split('.')[0],'tier':t,'requires':parents.split(',') if parents else [],'objective':{'kind':kind,'target':target,'count':count},'texts':{lang:{'title':texts[i*2],'description':texts[i*2+1]} for i,lang in enumerate(LOCALES)}}
    seen=set(); visiting=set()
    def visit(k):
        require(k in quests,f'unknown prerequisite {k}')
        require(k not in visiting,f'cycle at {k}')
        if k in seen:return
        visiting.add(k)
        for p in quests[k]['requires']:
            visit(p);require(TIERS[quests[p]['tier']]<=TIERS[quests[k]['tier']],f'tier inversion {p} -> {k}')
        visiting.remove(k);seen.add(k)
    for k in quests:visit(k)
    require(len({q['uuid'] for q in quests.values()})==len(quests),'UUID collision')
    require(set(q['chapter'] for q in quests.values())==set(chapters),'empty chapter')
    validate_catalog(quests)
    return chapters,quests

def main():
    chapters,quests=load();out=ROOT/'generated';out.mkdir(exist_ok=True)
    save(out/'questbook.json',{'schema':1,'status':'development_draft','chapters':list(chapters.values()),'quests':list(quests.values())})
    for locale in LOCALES:
        lines=[]
        for k,c in chapters.items():lines.append(f'gtie.chapter.{k}.name={c["titles"][locale]}')
        for k,q in quests.items():
            lines.extend(f'gtie.quest.{k}.{s}={q["texts"][locale][field]}' for s,field in [('name','title'),('desc','description')])
        path=out/'lang'/f'{locale}.lang';path.parent.mkdir(exist_ok=True);path.write_text('\n'.join(lines)+'\n',encoding='utf-8')
    stage_quests(chapters, quests, out)
    counts=Counter(q['chapter'] for q in quests.values())
    parts=['<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>GTIE Questbook preview</title><style>body{font:16px system-ui;background:#111b23;color:#e5edf1;max-width:900px;margin:auto;padding:20px}section{border-top:1px solid #465663;margin-top:24px}details{background:#1b2933;margin:10px 0;padding:14px;border-radius:8px}summary{cursor:pointer;font-weight:650}small{color:#a7bac5}select{font:inherit;padding:8px}p{line-height:1.55}.lang{display:none}.lang.ru_RU{display:block}</style><h1>GTIE Questbook</h1><p>'+str(len(quests))+' quests • development preview / черновик / Entwicklungsentwurf</p><label>Language <select id="lang"><option value="ru_RU">Русский</option><option value="en_US">English</option><option value="de_DE">Deutsch</option></select></label>']
    esc=html.escape
    for lang in LOCALES:
        parts.append(f'<main class="lang {lang}">')
        for k,c in chapters.items():
            parts.append(f'<section><h2>{esc(c["titles"][lang])} <small>{esc(c["tier"])} · {counts[k]}</small></h2>')
            for q in quests.values():
                if q['chapter']!=k:continue
                t=q['texts'][lang];pre=', '.join(quests[p]['texts'][lang]['title'] for p in q['requires']) or '—';o=q['objective']
                parts.append(f'<details><summary>{esc(t["title"])} <small>· {q["tier"]}</small></summary><p>{esc(t["description"])}</p><small>Prerequisites / Условия / Voraussetzungen: {esc(pre)}<br>Objective: {esc(o["target"])} × {o["count"]} ({o["kind"]})</small></details>')
            parts.append('</section>')
        parts.append('</main>')
    parts.append('<script>document.getElementById("lang").onchange=function(){document.querySelectorAll(".lang").forEach(e=>e.style.display=e.classList.contains(this.value)?"block":"none")}</script></html>')
    (out/'questbook-preview.html').write_text('\n'.join(parts),encoding='utf-8')
    print(f'PASS: {len(chapters)} chapters, {len(quests)} quests, {len(LOCALES)} languages, {len(quests)*len(LOCALES)} localized quest entries, acyclic prerequisites, stable unique IDs')
    print('BQ staging retrieval fragments:',sum(q['objective']['kind']=='item' for q in quests.values()))
    print('BQ staging event fragments:', len(EVENTS))
    print('BQ network line entries:', len(NETWORK_LAYOUT))
if __name__=='__main__':main()
