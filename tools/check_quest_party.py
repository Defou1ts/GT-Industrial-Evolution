"""Read the stopped quest-party-restore fixture and distinguish quest sync from task credit."""
import json

from build_questbook import RETRIEVALS, ROOT, STAGED, require, uid
from check_quest_merge import check_credit, read_world

# Forge FakePlayerFactory placement UUID and the separate QuestPartySmoke leader.
BUILDER = '41c82c87-7afb-4024-ba57-13d2c99cae77'
LEADER = '00000000-0000-0004-0000-000000000002'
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


def verify(world):
    require((world / 'gtie-quest-party.passed').is_file(), 'expected a successful party save')
    data = json.loads((world / 'betterquesting/QuestingParties.json').read_text(encoding='utf-8'))
    parties = data['parties:9']
    require(len(parties) == 1 and parties['0:10']['partyID:3'] == 0, 'unexpected party')
    members = parties['0:10']['members:9']
    roles = {m['uuid:8']: m['status:8'] for m in members.values()}
    require(len(members) == 2 and roles == {BUILDER: 'MEMBER', LEADER: 'OWNER'}, 'unexpected roles')

    _, quests, _, players = read_world(world)
    require(quests.keys() == {uid('quest/' + key) for key in STAGED}, 'unexpected quest IDs')
    require(players.keys() == roles.keys(), 'unexpected player records')
    shared = {uid('quest/' + key) for key in RETRIEVALS if key != 'network.terminal'}
    for player, rows in players.items():
        require(rows.keys() == quests.keys(), 'incomplete player records')
        for key in rows.keys() - {POWER}:
            check_credit(rows[key], player, key in shared or (key == CONNECT and player == BUILDER))
    check_shared_power(players[BUILDER][POWER], players[LEADER][POWER])


if __name__ == '__main__':
    verify(ROOT / 'run/gtie-smoke/gtie-smoke')
    print('PASS: shared retrievals and power quest, personal power and connection tasks')
