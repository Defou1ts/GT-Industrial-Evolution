"""Append the MV chapter to a new copy of a stopped GTNH 2.9.0 world backup."""
import argparse
import hashlib
import json
import os
import shutil
import tempfile
from pathlib import Path

from build_questbook import LINE_KEY, STAGED, load, network_content, require, uid
from check_quest_merge import by_uuid

DATABASE = Path('betterquesting/QuestDatabase.json')
QUEST_IDS = {uid('quest/' + key) for key in STAGED}


def unique_object(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), 'duplicate JSON key')
    return obj


def read_json(path):
    with path.open(encoding='utf-8') as stream:
        return json.load(stream, object_pairs_hook=unique_object)


def records(rows, field='questID'):
    # Reject sparse lists before appending at len(rows). BQ stores signed long pairs.
    require(isinstance(rows, dict) and rows.keys() == {f'{i}:10' for i in range(len(rows))},
            f'invalid {field} list')
    for row in rows.values():
        for half in ('High', 'Low'):
            value = row[f'{field}{half}:4']
            require(type(value) is int and -(1 << 63) <= value < (1 << 63), f'invalid {field}')
    return by_uuid(rows, field)


def append_chapter(db, folder):
    require(db['format:8'] == '3.1.0' and db['build:8'] == '3.8.92-GTNH', 'unsupported BQ version')
    require(isinstance(db['questSettings:10']['betterquesting:10'], dict), 'missing BQ settings')
    quests = records(db['questDatabase:9'])
    lines = records(db['questLines:9'], 'questLineID')
    require(uid(LINE_KEY) not in lines and QUEST_IDS.isdisjoint(quests),
            'GTIE chapter already present or conflicting UUIDs')
    order = [line['order:3'] for line in lines.values()]
    require(all(type(n) is int for n in order) and sorted(order) == list(range(len(lines))), 'invalid line order')
    for line in lines.values():
        require(QUEST_IDS.isdisjoint(records(line['quests:9'])), 'existing line references a GTIE quest')
    for quest in quests.values():
        require(QUEST_IDS.isdisjoint(records(quest['preRequisites:9'])), 'existing GTIE prerequisite')

    # A previous installation can leave owner credit even after its definitions were removed.
    require(not (folder / 'QuestProgress.json').exists(), 'legacy BQ progress')
    progress = folder / 'QuestProgress'
    if progress.exists():
        for path in progress.iterdir():
            if path.suffix.lower() == '.json':
                require(QUEST_IDS.isdisjoint(records(read_json(path)['questProgress:9'])),
                        'existing GTIE progress without definitions')

    fragments, chapter = network_content(*load())
    chapter['order:3'] = len(lines)
    db['questLines:9'][f'{len(lines)}:10'] = chapter
    for index, quest in enumerate(fragments.values(), len(quests)):
        db['questDatabase:9'][f'{index}:10'] = quest


def manifest(root):
    files = {}
    for path in root.rglob('*'):
        require(not path.is_symlink(), 'world contains a symbolic link')
        name = path.relative_to(root)
        if path.is_dir():
            files[name] = None
        else:
            require(path.is_file(), 'world contains a special file')
            with path.open('rb') as stream:
                files[name] = hashlib.file_digest(stream, 'sha256').digest()
    return files


def prepare(backup, output):
    require(not backup.is_symlink() and backup.is_dir(), 'expected a stopped world backup')
    backup = backup.resolve(strict=True)
    require(not output.is_symlink() and not output.exists(), 'output must be a new directory')
    output = output.parent.resolve(strict=True) / output.name
    require(backup not in output.parents and backup != output, 'output inside backup')
    before = manifest(backup)
    require(before.get(Path('level.dat')) and (backup / 'level.dat').stat().st_size and before.get(DATABASE),
            'missing level.dat or BQ database')
    require(not any(p.name.endswith('.mca.gz') for p in before), 'restore archived regions first')
    db = read_json(backup / DATABASE)
    append_chapter(db, backup / DATABASE.parent)
    data = json.dumps(db, ensure_ascii=False, allow_nan=False, separators=(',', ':')).encode('utf-8')

    # Work privately on the output filesystem. Publish a whole world only after verification.
    with tempfile.TemporaryDirectory(dir=output.parent, prefix='.gtie-') as temp:
        staged = Path(temp) / backup.name
        shutil.copytree(backup, staged, symlinks=True, copy_function=shutil.copyfile)
        require(manifest(staged) == before, 'copy differs from backup')
        with (staged / DATABASE).open('wb') as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        require(read_json(staged / DATABASE) == db, 'database verification failed')
        require(manifest(backup) == before, 'backup changed during copy')
        output.mkdir(mode=0o700)
        staged.rename(output / backup.name)
    return output / backup.name


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('backup', type=Path, help='offline backup containing level.dat and betterquesting/')
    parser.add_argument('output', type=Path, help='new, separate directory to receive the prepared world')
    args = parser.parse_args()
    try:
        world = prepare(args.backup, args.output)
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.error(str(error))
    print(f'Prepared {world} with Eyes of Industry, {len(STAGED)} quests and no rewards.')
