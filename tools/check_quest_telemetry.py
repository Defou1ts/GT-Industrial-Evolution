"""Compare stopped solo BQ snapshots before observation, after observation and after verification."""
import argparse
from pathlib import Path

from build_questbook import EVENTS, LINE_KEY, STAGED, require, uid
from check_quest_merge import by_uuid, check_credit, read_world
from check_quest_party import BUILDER, check_owner_credit


NETWORK = {uid('quest/' + key): key for key in STAGED}
ADDED = {uid('quest/network.' + name) for name in ('connect', 'terminal', 'telemetry')}
DIAGNOSE = uid('quest/network.diagnose')
EXPAND = uid('quest/network.expand')


def check_progress(players, observed, repair=False):
    require(players.keys() == {BUILDER}, 'expected only the solo owner')
    rows = players[BUILDER]
    require(rows.keys() == NETWORK.keys(), 'missing or unexpected progress')
    for key, row in rows.items():
        if key == EXPAND or (key == DIAGNOSE and not repair) or (key in ADDED and not observed):
            check_credit(row, BUILDER, False)
        else:
            check_owner_credit(row, False)
        event = EVENTS.get(NETWORK[key])
        expected = 'gtie:' + (event.task or event.target) if event else 'bq_standard:retrieval'
        require(row['tasks:9']['0:10']['taskID:8'] == expected, 'wrong saved task')
    return rows


def verify(saved, restored, verified, repair=False):
    paths = (saved, restored, verified)
    require(len({p.resolve() for p in paths}) == 3, 'supply three distinct snapshots')
    before, after, final = map(read_world, paths)
    require(before[:3] == after[:3] == final[:3], 'changed settings, quests or lines')
    settings, quests, lines, players = before
    require(settings['build:8'] == '3.8.92-GTNH', 'wrong BQ build')
    require(quests.keys() == NETWORK.keys() and lines.keys() == {uid(LINE_KEY)}, 'unexpected chapter')
    require(by_uuid(lines[uid(LINE_KEY)]['quests:9']).keys() == NETWORK.keys(), 'wrong line membership')
    require(all(q.get('rewards:9') == {} for q in quests.values()), 'unexpected reward')
    original = check_progress(players, False)
    updated = check_progress(after[3], True, repair)
    added = ADDED | {DIAGNOSE} if repair else ADDED
    require({k for k in original if original[k] != updated[k]} == added, 'changed earlier or pending progress')
    require(after[3] == final[3], 'progress changed on verification')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repair', action='store_true', help='require quest-repair and quest-repair-verify progress')
    for name in ('saved', 'restored', 'verified'):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    verify(**vars(args))
    count = 'four' if args.repair else 'three'
    print(f'PASS: seven original completions, {count} new owner tasks, no changes on reload')
