"""Distinguish quest sync, claims and task credit in the two stopped BQ party fixtures."""
import json
from uuid import UUID

from build_questbook import RETRIEVALS, ROOT, STAGED, require, uid
from check_quest_merge import check_credit, read_world

# Forge FakePlayerFactory placement UUID and the separate QuestPartySmoke leader.
BUILDER = '41c82c87-7afb-4024-ba57-13d2c99cae77'
LEADER = '00000000-0000-0004-0000-000000000002'
GUEST = '00000000-0000-0004-0000-000000000003'
PAPER = UUID('00000000-0000-0005-0000-000000000001')
POWER = uid('quest/network.power')
CONNECT = uid('quest/network.connect')


def check_shared_power(builder, leader):
    check_credit(builder, BUILDER, True)
    earned = builder['completed:9']['0:10']
    require(earned['timestamp:4'] > 0 and earned['claimed:1'] == 0, 'invalid power completion')
    require(leader['completed:9'] == {'0:10': {**earned, 'uuid:8': LEADER}}, 'invalid synchronized quest')
    tasks = leader['tasks:9']
    require(builder['tasks:9']['0:10']['taskID:8'] == 'gtie:controller_powered' and list(tasks) == ['0:10']
            and tasks['0:10']['taskID:8'] == 'gtie:controller_powered', 'invalid power task')
    require(tasks['0:10']['completeUsers:9'] == {}, 'power task shared with party leader')


def check_owner_credit(owner, rewarded, player=BUILDER):
    check_credit(owner, player, True)
    earned = owner['completed:9']['0:10']
    require(earned['timestamp:4'] > 0 and earned['claimed:1'] == int(rewarded), 'unexpected owner claim')
    return earned


def check_invited_credit(owner, guest, rewarded):
    earned = check_owner_credit(owner, rewarded)
    copy = {**earned, 'uuid:8': GUEST, 'claimed:1': 1}
    require(guest['completed:9'] == {'0:10': copy}, 'incorrect invite completion or claim')
    tasks = guest['tasks:9']
    require(list(tasks) == ['0:10'], 'guest task count')
    task = tasks['0:10']
    require(task['taskID:8'] == owner['tasks:9']['0:10']['taskID:8']
            and task['completeUsers:9'] == {} and task.get('userProgress:9', {}) == {},
            'stale or transferred guest task progress')


def check_invite(quests, players):
    network = {uid('quest/' + key) for key in STAGED}
    require(quests.keys() == network | {PAPER}, 'unexpected invite quest IDs')
    require(all(quests[key].get('rewards:9') == {} for key in network), 'reward on a staged GTIE quest')
    rewards = quests[PAPER]['rewards:9']
    require(list(rewards) == ['0:10'] and rewards['0:10']['rewardID:8'] == 'bq_standard:item',
            'unexpected fixture reward')
    items = rewards['0:10']['rewards:9']
    require(list(items) == ['0:10'] and items['0:10']['id:8'] == 'minecraft:paper'
            and items['0:10']['Count:3'] == 1, 'expected one paper')
    shared = {uid('quest/' + key) for key in RETRIEVALS if key != 'network.terminal'} | {POWER, PAPER}
    for key in quests:
        owner, guest = players[BUILDER][key], players[GUEST][key]
        if key in shared:
            check_invited_credit(owner, guest, key == PAPER)
        else:
            if key in (CONNECT, uid('quest/network.terminal')):
                check_owner_credit(owner, False)
            else:
                check_credit(owner, BUILDER, False)
            check_credit(guest, GUEST, False)


def verify(world):
    invite = (world / 'gtie-quest-invite.passed').is_file()
    require(invite != (world / 'gtie-quest-party.passed').is_file(), 'expected one party fixture marker')
    data = json.loads((world / 'betterquesting/QuestingParties.json').read_text(encoding='utf-8'))
    parties = data['parties:9']
    require(len(parties) == 1 and parties['0:10']['partyID:3'] == 0, 'unexpected party')
    members = parties['0:10']['members:9']
    roles = {m['uuid:8']: m['status:8'] for m in members.values()}
    expected = {BUILDER: 'OWNER', GUEST: 'MEMBER'} if invite else {BUILDER: 'MEMBER', LEADER: 'OWNER'}
    require(len(members) == 2 and roles == expected, 'unexpected roles')

    _, quests, _, players = read_world(world)
    require(players.keys() == roles.keys(), 'unexpected player records')
    require(all(rows.keys() == quests.keys() for rows in players.values()), 'incomplete player records')
    if invite:
        return check_invite(quests, players)
    require(quests.keys() == {uid('quest/' + key) for key in STAGED}, 'unexpected quest IDs')
    shared = {uid('quest/' + key) for key in RETRIEVALS if key != 'network.terminal'}
    for player, rows in players.items():
        for key in rows.keys() - {POWER}:
            check_credit(rows[key], player, key in shared or (key == CONNECT and player == BUILDER))
    check_shared_power(players[BUILDER][POWER], players[LEADER][POWER])


if __name__ == '__main__':
    verify(ROOT / 'run/gtie-smoke/gtie-smoke')
    print('PASS: saved party roles, quest completions, claims and task ownership')
