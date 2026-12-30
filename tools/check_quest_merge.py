"""Read-only check of the two stopped BetterQuesting fixtures after quest-reload."""
import json
from pathlib import Path
from uuid import UUID

from build_questbook import LINE_KEY, ROOT, STAGED, require, uid


def by_uuid(rows, field='questID'):
    """BQ may renumber list entries on save. Compare each original record by UUID."""
    result = {}
    for row in rows.values():
        raw = b''.join(row[f'{field}{half}:4'].to_bytes(8, 'big', signed=True) for half in ('High', 'Low'))
        key = UUID(bytes=raw)
        require(key not in result, f'duplicate {field} in saved data')
        result[key] = row
    return result


def read_world(world):
    folder = world / 'betterquesting'
    db = json.loads((folder / 'QuestDatabase.json').read_text(encoding='utf-8'))
    quests = by_uuid(db.pop('questDatabase:9'))
    lines = by_uuid(db.pop('questLines:9'), 'questLineID')
    players = {}
    for path in (folder / 'QuestProgress').glob('*.json'):
        progress = json.loads(path.read_text(encoding='utf-8'))
        players[path.stem] = by_uuid(progress['questProgress:9'])
    return db, quests, lines, players


def preserved(before, after, label):
    for key, value in before.items():
        require(after.get(key) == value, f'changed or missing original {label} {key}')


def check_credit(row, player, expected):
    completed = row['completed:9']
    require(len(completed) == int(expected), 'unexpected network completion')
    if expected:
        require(completed['0:10']['uuid:8'] == player, 'quest ownership mismatch')
    tasks = row['tasks:9']
    require(list(tasks) == ['0:10'], 'unexpected task count')
    task = tasks['0:10']
    require(task['completeUsers:9'] == ({'0:8': player} if expected else {}), 'task ownership mismatch')
    for entry in task.get('userProgress:9', {}).values():
        require(expected and entry['uuid:8'] == player, 'unexpected retrieval progress')


def verify(root):
    seed = root / 'quest-seed'
    copy = root / 'gtie-smoke'
    require((seed / 'gtie-quest-seed.passed').is_file() and (copy / 'gtie-quest-merge.passed').is_file(),
            'expected a seed and its merged copy')
    before, quests, lines, players = read_world(seed)
    after, merged, chapters, progress = read_world(copy)
    require(len(quests) == len(lines) == len(players) == 2, 'unexpected fixture counts')
    require(before == after, 'changed database settings')
    preserved(quests, merged, 'quest')
    preserved(lines, chapters, 'line')
    network = {uid('quest/' + key) for key in STAGED}
    require(merged.keys() - quests.keys() == network, 'unexpected added quest IDs')
    require(chapters.keys() - lines.keys() == {uid(LINE_KEY)}, 'unexpected added chapter IDs')
    chapter = chapters[uid(LINE_KEY)]
    require(chapter['order:3'] == 2 and by_uuid(chapter['quests:9']).keys() == network, 'line order or membership')
    require(players.keys() == progress.keys(), 'player list changed')
    owners = [player for player, rows in players.items() if any(r['completed:9'] for r in rows.values())]
    require(len(owners) == 1, 'expected exactly one seed owner with a completed task')
    expected = network - {uid('quest/network.' + name) for name in ('telemetry', 'diagnose', 'expand')}
    for player, original in players.items():
        require(original.keys() == quests.keys(), 'missing original player records')
        records = progress[player]
        preserved(original, records, 'progress')
        owner = player == owners[0]
        require(records.keys() <= merged.keys(), 'orphan progress')
        if owner:
            require(records.keys() == merged.keys(), 'incomplete owner records')
        for key in records.keys() & network:
            check_credit(records[key], player, owner and key in expected)


if __name__ == '__main__':
    verify(ROOT / 'run/gtie-smoke')
    print('PASS: original settings, quests, line order and both players preserved, nine owner completions')
