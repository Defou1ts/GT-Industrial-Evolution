"""Compare stopped solo BQ snapshots across observation or a cold integrated client restart."""
import argparse
from pathlib import Path
from uuid import UUID

from build_questbook import EVENTS, LINE_KEY, STAGED, require, uid
from check_quest_merge import by_uuid, check_credit, read_world
from check_quest_party import BUILDER, check_owner_credit


NETWORK = {uid('quest/' + key): key for key in STAGED}
ADDED = {uid('quest/network.' + name) for name in ('connect', 'terminal', 'telemetry')}
DIAGNOSE = uid('quest/network.diagnose')
EXPAND = uid('quest/network.expand')
PENDING = ADDED | {DIAGNOSE, EXPAND}


def check_progress(players, added, owner=BUILDER):
    require(players.keys() == {owner}, 'expected only the solo owner')
    rows = players[owner]
    require(rows.keys() == NETWORK.keys(), 'missing or unexpected progress')
    for key, row in rows.items():
        if key in PENDING and key not in added:
            check_credit(row, owner, False)
        else:
            check_owner_credit(row, False, owner)
        event = EVENTS.get(NETWORK[key])
        expected = 'gtie:' + (event.task or event.target) if event else 'bq_standard:retrieval'
        require(row['tasks:9']['0:10']['taskID:8'] == expected, 'wrong saved task')
    return rows


def check_chapter(settings, quests, lines):
    require(settings['build:8'] == '3.8.92-GTNH', 'wrong BQ build')
    require(quests.keys() == NETWORK.keys() and lines.keys() == {uid(LINE_KEY)}, 'unexpected chapter')
    require(by_uuid(lines[uid(LINE_KEY)]['quests:9']).keys() == NETWORK.keys(), 'wrong line membership')
    require(all(q.get('rewards:9') == {} for q in quests.values()), 'unexpected reward')


def local_owner(world):
    profiles = [p.stem for p in (world / 'playerdata').glob('*.dat') if p.is_file()]
    require(len(profiles) == 1, 'expected a single local player')
    return str(UUID(profiles[0]))


def milestones(repair, expand):
    require(not (repair and expand), 'select one observation mode')
    added = ADDED.copy()
    if repair or expand:
        added.add(DIAGNOSE)
    if expand:
        added.add(EXPAND)
    return added


def verify_restart(saved, restored, repair=False, expand=False):
    require(saved.resolve() != restored.resolve(), 'use a copy for the client restart')
    before = read_world(saved)
    check_chapter(*before[:3])
    owner = local_owner(saved)
    check_progress(before[3], milestones(repair, expand), owner)
    require(local_owner(restored) == owner, 'changed local player')
    require(read_world(restored) == before, 'changed BQ definitions or progress on restart')


def verify(saved, restored, verified, repair=False, expand=False):
    added = milestones(repair, expand)
    paths = (saved, restored, verified)
    require(len({p.resolve() for p in paths}) == 3, 'supply three distinct snapshots')
    before, after, final = map(read_world, paths)
    require(before[:3] == after[:3] == final[:3], 'changed settings, quests or lines')
    check_chapter(*before[:3])
    original = check_progress(before[3], set())
    updated = check_progress(after[3], added)
    require({k for k in original if original[k] != updated[k]} == added, 'changed earlier or pending progress')
    require(after[3] == final[3], 'progress changed on verification')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--repair', action='store_true', help='require diagnosis with expansion still pending')
    mode.add_argument('--expand', action='store_true', help='require diagnosis and eight-machine expansion')
    parser.add_argument('--restart', action='store_true', help='compare two stopped Survival quest worlds')
    parser.add_argument('saved', type=Path)
    parser.add_argument('restored', type=Path)
    parser.add_argument('verified', type=Path, nargs='?')
    args = parser.parse_args()
    if args.restart:
        if args.verified is not None:
            parser.error('--restart needs two worlds')
        verify_restart(args.saved, args.restored, args.repair, args.expand)
        count = 'twelve' if args.expand else 'eleven' if args.repair else 'ten'
        print(f'PASS: {count} owner completions, unchanged BQ definitions and progress')
    else:
        if args.verified is None:
            parser.error('supply three snapshots or select --restart')
        verify(args.saved, args.restored, args.verified, args.repair, args.expand)
        count = 'five' if args.expand else 'four' if args.repair else 'three'
        print(f'PASS: seven original completions, {count} new owner tasks, no changes on reload')
