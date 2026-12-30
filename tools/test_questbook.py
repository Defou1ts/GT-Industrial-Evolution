"""Regression checks for the quests exported to GTNH BetterQuesting."""
import base64
import json
import tempfile
import unittest
import uuid
from pathlib import Path
from unittest.mock import patch

import build_questbook as book
import check_quest_merge as merge
import check_quest_party as party
import check_quest_telemetry as telemetry


EXPECTED_EVENTS = {
    'network.power': ('controller_powered', ['network.controller'], 'gregtech:gt.blockmachines', 29300),
    'network.connect': ('sensors_connected', ['network.power', 'network.cover', 'network.cable'],
                        'gtie:monitoring_cover', 0),
    'network.telemetry': ('telemetry_seen', ['network.connect', 'network.terminal'], 'gtie:industrial_terminal', 0),
    'network.diagnose': ('disconnect_recovered', ['network.telemetry'], 'gtie:data_cable', 0),
    'network.expand': ('eight_machines_connected', ['network.diagnose'], 'gtie:monitoring_cover', 0),
}


def read_id(tag, field='questID'):
    data = b''.join(tag[f'{field}{part}:4'].to_bytes(8, 'big', signed=True) for part in ('High', 'Low'))
    return uuid.UUID(bytes=data)


class QuestExportTest(unittest.TestCase):
    def setUp(self):
        self.chapters, self.quests = book.load()
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)

    def test_importable_stacks_and_links(self):
        book.stage_quests(self.chapters, self.quests, self.out)
        files = list((self.out / 'bq-staging').glob('*.json'))
        self.assertEqual(12, len(files))
        self.assertEqual({q['key'] for q in self.quests.values() if q['objective']['kind'] == 'item'}
                         | EXPECTED_EVENTS.keys(), {path.name.split('-', 1)[0] for path in files})
        for path in files:
            key = path.name.split('-', 1)[0]
            draft = self.quests[key]
            data = json.loads(path.read_text(encoding='utf-8'))
            self.assertEqual(draft['uuid'], str(read_id(data)))
            self.assertEqual([self.quests[k]['uuid'] for k in draft['requires']],
                             [str(read_id(tag)) for tag in data['preRequisites:9'].values()])
            self.assertEqual({}, data['rewards:9'])
            self.assertEqual(['0:10'], list(data['tasks:9']))
            task = data['tasks:9']['0:10']
            props = data['properties:10']['betterquesting:10']
            self.assertEqual(draft['texts']['en_US']['title'], props['name:8'])
            self.assertEqual(draft['texts']['en_US']['description'], props['desc:8'])
            if key in EXPECTED_EVENTS:
                target, parents, item, meta = EXPECTED_EVENTS[key]
                self.assertEqual({'taskID:8': 'gtie:' + target, 'index:3': 0}, task)
                self.assertEqual(parents, draft['requires'])
                self.assertEqual((0, 0, -1), (props.get('isGlobal:1', 0), props['globalShare:1'], props['repeatTime:3']))
                self.assertEqual({'id:8': item, 'Damage:2': meta, 'Count:3': 1, 'OreDict:8': ''}, props['icon:10'])
                continue
            self.assertEqual('bq_standard:retrieval', task['taskID:8'])
            self.assertEqual((0, 0), (task['autoConsume:1'], task['consume:1']))
            obj = draft['objective']
            self.assertEqual('item', obj['kind'])
            if key == 'network.controller':
                registry, meta = 'gregtech:gt.blockmachines', 29300
            else:
                registry, meta = 'gtie:' + obj['target'], 0
            icon = {'id:8': registry, 'Damage:2': meta, 'Count:3': 1, 'OreDict:8': ''}
            self.assertEqual(icon, props['icon:10'])
            self.assertEqual({'0:10': {**icon, 'Count:3': obj['count']}}, task['requiredItems:9'])

    def test_uuid_translations(self):
        book.stage_quests(self.chapters, self.quests, self.out)
        for locale in ('en_US', 'ru_RU', 'de_DE'):
            lines = (self.out / 'bq-lang' / f'{locale}.lang').read_text(encoding='utf-8').splitlines()
            self.assertEqual(26, len(lines))
            resource = book.ROOT / 'src/main/resources/assets/gtie/lang' / f'{locale}.lang'
            shipped = resource.read_text(encoding='utf-8').splitlines()
            self.assertEqual(lines, [line for line in shipped if line.startswith('betterquesting.quest')])
            translated = dict(line.split('=', 1) for line in lines)
            prefix = 'betterquesting.questline.A_ICa0o8WB2kh69ADLiX2w'
            chapter = self.chapters['network']
            self.assertEqual(chapter['titles'][locale], translated[prefix + '.name'] % ())
            self.assertEqual(chapter['tier'], translated[prefix + '.desc'] % ())
            for q in self.quests.values():
                if q['objective']['kind'] != 'item' and q['key'] not in EXPECTED_EVENTS:
                    continue
                suffix = base64.urlsafe_b64encode(uuid.UUID(q['uuid']).bytes).decode().rstrip('=')
                for prop, field in [('name', 'title'), ('desc', 'description')]:
                    text = translated[f'betterquesting.quest.{suffix}.{prop}']
                    self.assertEqual(q['texts'][locale][field], text % ())

    def test_network_line(self):
        book.stage_quests(self.chapters, self.quests, self.out)
        files = list((self.out / 'bq-lines').glob('*.json'))
        self.assertEqual(['network-A_ICa0o8WB2kh69ADLiX2w==.json'], [f.name for f in files])
        line = json.loads(files[0].read_text(encoding='utf-8'))
        self.assertEqual('03f2026b-4a3c-581d-a487-af400cb897db', str(read_id(line, 'questLineID')))
        self.assertEqual(0, line['order:3'])
        props = line['properties:10']['betterquesting:10']
        self.assertEqual('Eyes of Industry', props['name:8'])
        self.assertEqual('LV–MV', props['desc:8'])
        self.assertEqual(29300, props['icon:10']['Damage:2'])
        entries = line['quests:9']
        self.assertEqual([f'{i}:10' for i in range(12)], list(entries))
        positions = {}
        for entry in entries.values():
            self.assertEqual((24, 24), (entry['sizeX:3'], entry['sizeY:3']))
            x, y = entry['x:3'], entry['y:3']
            for px, py in positions.values():
                self.assertTrue(abs(x - px) >= 24 or abs(y - py) >= 24)
            positions[str(read_id(entry))] = (x, y)
        network = [q for q in self.quests.values() if q['chapter'] == 'network']
        self.assertEqual({q['uuid'] for q in network}, positions.keys())
        for quest in network:
            for parent in quest['requires']:
                self.assertLess(positions[self.quests[parent]['uuid']][0], positions[quest['uuid']][0])

    def test_stale_line_prevents_partial_generation(self):
        stale = self.out / 'bq-lines' / 'old.json'
        stale.parent.mkdir()
        stale.write_text('preserve', encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'unexpected staged lines'):
            book.stage_quests(self.chapters, self.quests, self.out)
        self.assertFalse((self.out / 'bq-staging').exists())
        self.assertEqual('preserve', stale.read_text(encoding='utf-8'))

    def test_missing_or_renumbered_draft(self):
        self.quests['network.power']['uuid'] = str(uuid.UUID(int=0))
        with self.assertRaisesRegex(ValueError, 'network.power'):
            book.validate_catalog(self.quests)
        del self.quests['network.power']
        with self.assertRaisesRegex(ValueError, 'network.power'):
            book.validate_catalog(self.quests)

    def test_unsupported_or_changed_objective(self):
        self.quests['network.power']['objective']['kind'] = 'item'
        with self.assertRaisesRegex(ValueError, 'network.power'):
            book.validate_catalog(self.quests)
        self.quests['network.power']['objective']['kind'] = 'event'
        self.quests['network.processor']['objective']['count'] = 1
        with self.assertRaisesRegex(ValueError, 'network.processor'):
            book.validate_catalog(self.quests)

    def test_power_event_is_bound_to_one_objective(self):
        event = self.quests['network.power']
        for field, value in [('target', 'sensors_connected'), ('count', 2)]:
            original = event['objective'][field]
            event['objective'][field] = value
            with self.assertRaisesRegex(ValueError, 'wrong event objective network.power'):
                book.validate_catalog(self.quests)
            event['objective'][field] = original
        for parents in ([], ['network.terminal'], ['network.controller', 'network.cable']):
            event['requires'] = parents
            with self.assertRaisesRegex(ValueError, 'wrong prerequisite for network.power'):
                book.validate_catalog(self.quests)

    def test_connect_requires_all_three_parents_and_exactly_one_sensor(self):
        event = self.quests['network.connect']
        original = event['objective']
        for objective in (self.quests['network.expand']['objective'], self.quests['network.power']['objective']):
            event['objective'] = objective
            with self.assertRaisesRegex(ValueError, 'wrong event objective network.connect'):
                book.validate_catalog(self.quests)
        event['objective'] = original
        parents = event['requires']
        for parent in parents:
            event['requires'] = [key for key in parents if key != parent]
            with self.assertRaisesRegex(ValueError, 'wrong prerequisite for network.connect'):
                book.validate_catalog(self.quests)

    def test_telemetry_requires_the_terminal_and_connection(self):
        event = self.quests['network.telemetry']
        for parents in (['network.connect'], ['network.terminal'], ['network.power', 'network.terminal']):
            event['requires'] = parents
            with self.assertRaisesRegex(ValueError, 'wrong prerequisite for network.telemetry'):
                book.validate_catalog(self.quests)
        event['requires'] = ['network.connect', 'network.terminal']
        event['objective']['target'] = 'sensors_connected'
        with self.assertRaisesRegex(ValueError, 'wrong event objective network.telemetry'):
            book.validate_catalog(self.quests)

    def test_diagnose_requires_telemetry_and_one_recovery(self):
        event = self.quests['network.diagnose']
        for parents in ([], ['network.connect'], ['network.telemetry', 'network.cable']):
            event['requires'] = parents
            with self.assertRaisesRegex(ValueError, 'wrong prerequisite for network.diagnose'):
                book.validate_catalog(self.quests)
        event['requires'] = ['network.telemetry']
        for target, count in [('telemetry_seen', 1), ('disconnect_recovered', 2)]:
            event['objective'].update(target=target, count=count)
            with self.assertRaisesRegex(ValueError, 'wrong event objective network.diagnose'):
                book.validate_catalog(self.quests)

    def test_expansion_is_eight_sensors_after_diagnosis(self):
        event = self.quests['network.expand']
        self.assertEqual({'kind': 'event', 'target': 'sensors_connected', 'count': 8}, event['objective'])
        for parents in ([], ['network.connect'], ['network.diagnose', 'network.terminal']):
            event['requires'] = parents
            with self.assertRaisesRegex(ValueError, 'wrong prerequisite for network.expand'):
                book.validate_catalog(self.quests)
        event['requires'] = ['network.diagnose']
        for target, count in [('sensors_connected', 1), ('sensors_connected', 7),
                              ('sensors_connected', 9), ('eight_machines_connected', 8)]:
            event['objective'].update(target=target, count=count)
            with self.assertRaisesRegex(ValueError, 'wrong event objective network.expand'):
                book.validate_catalog(self.quests)

    def test_no_unavailable_prerequisite(self):
        self.quests['network.terminal']['requires'].append('network.power')
        with self.assertRaisesRegex(ValueError, 'unstaged prerequisite'):
            book.validate_catalog(self.quests)

    def test_unsafe_reward_aborts_before_any_fragment_is_written(self):
        original = book.quest_fragment

        def unsafe(quest):
            fragment = original(quest)
            if quest['key'] == 'network.expand':
                fragment['rewards:9'] = {'0:10': {'rewardID:8': 'bq_standard:item'}}
            return fragment

        with patch.object(book, 'quest_fragment', unsafe):
            with self.assertRaisesRegex(ValueError, 'unsafe BQ reward on network.expand'):
                book.stage_quests(self.chapters, self.quests, self.out)
        self.assertEqual([], list(self.out.rglob('*.json')))

    def test_stale_fragment_is_rejected_and_preserved(self):
        directory = self.out / 'bq-staging'
        directory.mkdir()
        extra = directory / 'old.json'
        extra.write_text('{}', encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'unexpected staged quests'):
            book.stage_quests(self.chapters, self.quests, self.out)
        self.assertEqual('{}', extra.read_text(encoding='utf-8'))


class SavedQuestTest(unittest.TestCase):
    def test_reindexing_is_safe_but_duplicate_uuid_is_not(self):
        line = {'questLineIDHigh:4': -1, 'questLineIDLow:4': 7, 'order:3': 1}
        original = merge.by_uuid({'0:10': line}, 'questLineID')
        moved = merge.by_uuid({'2:10': line}, 'questLineID')
        self.assertEqual([read_id(line, 'questLineID')], list(moved))
        merge.preserved(original, moved, 'line')
        with self.assertRaisesRegex(ValueError, 'duplicate questLineID'):
            merge.by_uuid({'0:10': line, '1:10': dict(line)}, 'questLineID')
        with self.assertRaisesRegex(ValueError, 'original line'):
            merge.preserved(original, merge.by_uuid({'2:10': {**line, 'order:3': 0}}, 'questLineID'), 'line')

    def test_missing_or_changed_progress(self):
        def record(count):
            return merge.by_uuid({'0:10': {'questIDHigh:4': 3, 'questIDLow:4': 2,
                                           'tasks:9': {'0:10': {'userProgress:9': {'0:10': {'data:11': [count]}}}}}})

        original = record(1)
        for changed in ({}, record(0), record(2)):
            with self.assertRaisesRegex(ValueError, 'original progress'):
                merge.preserved(original, changed, 'progress')

    def test_saved_retrieval_requires_the_same_owner_at_every_level(self):
        completion = {'uuid:8': 'owner'}
        task = {'completeUsers:9': {'0:8': 'owner'}, 'userProgress:9': {'0:10': {'uuid:8': 'owner', 'data:11': [1]}}}
        row = {'completed:9': {'0:10': completion}, 'tasks:9': {'0:10': task}}
        merge.check_credit(row, 'owner', True)
        for field, key in ((completion, 'uuid:8'), (task['completeUsers:9'], '0:8'),
                           (task['userProgress:9']['0:10'], 'uuid:8')):
            field[key] = 'other'
            with self.assertRaises(ValueError):
                merge.check_credit(row, 'owner', True)
            field[key] = 'owner'
        row['completed:9'].clear()
        task['completeUsers:9'].clear()
        with self.assertRaisesRegex(ValueError, 'unexpected retrieval progress'):
            merge.check_credit(row, 'owner', False)


class SavedTelemetryTest(unittest.TestCase):
    def snapshot(self, observed, repaired=False, expanded=False):
        player = party.BUILDER
        pending = set() if expanded else {'network.expand'}
        if not repaired:
            pending.add('network.diagnose')
        if not observed:
            pending.update(('network.connect', 'network.terminal', 'network.telemetry'))
        quests, entries, progress = {}, {}, {}
        for i, key in enumerate(book.STAGED):
            qid = book.uid('quest/' + key)
            quests[qid] = {'rewards:9': {}}
            entries[f'{i}:10'] = book.idparts('quest/' + key)
            task_id = 'gtie:' + EXPECTED_EVENTS[key][0] if key in EXPECTED_EVENTS else 'bq_standard:retrieval'
            users, completed = {}, {}
            if key not in pending:
                completed['0:10'] = {'uuid:8': player, 'timestamp:4': 100 + i, 'claimed:1': 0}
                users['0:8'] = player
            progress[qid] = {'completed:9': completed,
                             'tasks:9': {'0:10': {'taskID:8': task_id, 'completeUsers:9': users}}}
        lines = {book.uid(book.LINE_KEY): {'quests:9': entries}}
        return {'build:8': '3.8.92-GTNH'}, quests, lines, {player: progress}

    def setUp(self):
        self.before, self.after, self.final = self.snapshot(False), self.snapshot(True), self.snapshot(True)
        self.event = self.after[3][party.BUILDER][book.uid('quest/network.telemetry')]

    def verify(self, repair=False, expand=False):
        with patch.object(telemetry, 'read_world', side_effect=[self.before, self.after, self.final]):
            telemetry.verify(Path('saved'), Path('restored'), Path('verified'), repair, expand)

    def restart(self, player=party.BUILDER, extra=False, **mode):
        with tempfile.TemporaryDirectory() as tmp:
            worlds = [Path(tmp) / name for name in ('source', 'copy')]
            for world in worlds:
                (world / 'playerdata').mkdir(parents=True)
                (world / 'playerdata' / (player + '.dat')).touch()
            if extra:
                (worlds[1] / 'playerdata' / (party.GUEST + '.dat')).touch()
            with patch.object(telemetry, 'read_world', side_effect=[self.after, self.final]):
                telemetry.verify_restart(*worlds, **mode)

    def test_client_restart_requires_matching_milestones(self):
        for repair, expand in ((False, False), (True, False), (False, True)):
            self.after, self.final = (self.snapshot(True, repair or expand, expand) for _ in range(2))
            for mode in ({}, {'repair': True}, {'expand': True}):
                with self.subTest(repair=repair, expand=expand, mode=mode):
                    if (repair, expand) == (bool(mode.get('repair')), bool(mode.get('expand'))):
                        self.restart(**mode)
                    else:
                        with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
                            self.restart(**mode)

    def test_expansion_restart_rejects_changed_diagnosis_timestamp(self):
        self.after, self.final = self.snapshot(True, True, True), self.snapshot(True, True, True)
        self.final[3][party.BUILDER][telemetry.DIAGNOSE]['completed:9']['0:10']['timestamp:4'] += 1
        with self.assertRaisesRegex(ValueError, 'changed BQ'):
            self.restart(expand=True)

    def test_client_restart_uses_local_owner(self):
        with self.assertRaisesRegex(ValueError, 'solo owner'):
            self.restart(party.GUEST)
        for snapshot in (self.after, self.final):
            records = snapshot[3].pop(party.BUILDER)
            snapshot[3][party.GUEST] = records
            for row in records.values():
                if row['completed:9']:
                    row['completed:9']['0:10']['uuid:8'] = party.GUEST
                    row['tasks:9']['0:10']['completeUsers:9']['0:8'] = party.GUEST
        self.restart(party.GUEST)

    def test_client_restart_rejects_another_profile(self):
        with self.assertRaisesRegex(ValueError, 'single local player'):
            self.restart(extra=True)

    def test_client_restart_rejects_recredit_and_definition_changes(self):
        self.restart()
        self.final[3][party.BUILDER][party.POWER]['completed:9']['0:10']['timestamp:4'] += 1
        with self.assertRaisesRegex(ValueError, 'changed BQ'):
            self.restart()
        self.final = self.snapshot(True)
        self.final[1][party.POWER]['rewards:9'] = {'0:10': {}}
        with self.assertRaisesRegex(ValueError, 'changed BQ'):
            self.restart()

    def test_client_restart_rejects_identical_claims_and_in_place_input(self):
        for snapshot in (self.after, self.final):
            snapshot[3][party.BUILDER][party.POWER]['completed:9']['0:10']['claimed:1'] = 1
        with self.assertRaisesRegex(ValueError, 'owner claim'):
            self.restart()
        with self.assertRaisesRegex(ValueError, 'use a copy'):
            telemetry.verify_restart(Path('source'), Path('source/../source'))

    def test_repair_requires_diagnosis_only_in_the_repair_branch(self):
        with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
            self.verify(repair=True)
        self.after, self.final = self.snapshot(True, True), self.snapshot(True, True)
        self.verify(repair=True)
        with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
            self.verify()
        self.final = self.snapshot(True)
        with self.assertRaisesRegex(ValueError, 'changed on verification'):
            self.verify(repair=True)

    def test_repair_rejects_foreign_task_and_premature_expansion(self):
        self.after, self.final = self.snapshot(True, True), self.snapshot(True, True)
        records = self.after[3][party.BUILDER]
        diagnosis = records[book.uid('quest/network.diagnose')]
        users = diagnosis['tasks:9']['0:10']['completeUsers:9']
        users['0:8'] = party.GUEST
        with self.assertRaisesRegex(ValueError, 'task ownership'):
            self.verify(repair=True)
        users['0:8'] = party.BUILDER
        records[book.uid('quest/network.expand')]['completed:9'] = diagnosis['completed:9']
        with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
            self.verify(repair=True)

    def test_expansion_requires_diagnosis_and_all_twelve_completions(self):
        self.after, self.final = self.snapshot(True, True, True), self.snapshot(True, True, True)
        self.verify(expand=True)
        with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
            self.verify(repair=True)
        for repaired, expanded in ((True, False), (False, True)):
            self.after = self.snapshot(True, repaired, expanded)
            with self.assertRaisesRegex(ValueError, 'unexpected network completion'):
                self.verify(expand=True)

    def test_expansion_rejects_foreign_credit_claims_and_connection_alias(self):
        self.final = self.snapshot(True, True, True)
        for field, value, error in [('uuid:8', party.GUEST, 'quest ownership'), ('claimed:1', 1, 'owner claim')]:
            self.after = self.snapshot(True, True, True)
            self.after[3][party.BUILDER][telemetry.EXPAND]['completed:9']['0:10'][field] = value
            with self.assertRaisesRegex(ValueError, error):
                self.verify(expand=True)
        self.after = self.snapshot(True, True, True)
        task = self.after[3][party.BUILDER][telemetry.EXPAND]['tasks:9']['0:10']
        task['completeUsers:9']['0:8'] = party.GUEST
        with self.assertRaisesRegex(ValueError, 'task ownership'):
            self.verify(expand=True)
        task['completeUsers:9']['0:8'] = party.BUILDER
        task['taskID:8'] = 'gtie:sensors_connected'
        with self.assertRaisesRegex(ValueError, 'wrong saved task'):
            self.verify(expand=True)

    def test_expansion_files_survive_reindexing_but_not_a_rewritten_timestamp(self):
        def write(world, snapshot, reverse=False):
            settings, quests, lines, players = snapshot
            folder = world / 'betterquesting'
            progress = folder / 'QuestProgress'
            progress.mkdir(parents=True)
            database, records = {}, {}
            keys = list(reversed(book.STAGED)) if reverse else book.STAGED
            for i, key in enumerate(keys):
                tag = book.idparts('quest/' + key)
                qid = book.uid('quest/' + key)
                database[f'{i}:10'] = {**tag, **quests[qid]}
                records[f'{i}:10'] = {**tag, **players[party.BUILDER][qid]}
            line = {**book.idparts(book.LINE_KEY, 'questLineID'), **lines[book.uid(book.LINE_KEY)]}
            db = {**settings, 'questDatabase:9': database, 'questLines:9': {'0:10': line}}
            (folder / 'QuestDatabase.json').write_text(json.dumps(db), encoding='utf-8')
            path = progress / (party.BUILDER + '.json')
            path.write_text(json.dumps({'questProgress:9': records}), encoding='utf-8')
            return path

        with tempfile.TemporaryDirectory() as tmp:
            saved, restored, verified = (Path(tmp) / name for name in ('saved', 'expanded', 'verified'))
            write(saved, self.before)
            write(restored, self.snapshot(True, True, True))
            path = write(verified, self.snapshot(True, True, True), reverse=True)
            telemetry.verify(saved, restored, verified, expand=True)
            data = json.loads(path.read_text(encoding='utf-8'))
            for row in data['questProgress:9'].values():
                if read_id(row, 'questID') == telemetry.EXPAND:
                    row['completed:9']['0:10']['timestamp:4'] += 1
            path.write_text(json.dumps(data), encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'changed on verification'):
                telemetry.verify(saved, restored, verified, expand=True)

    def test_only_three_new_completions(self):
        self.verify()
        self.before[3][party.BUILDER][party.POWER]['completed:9']['0:10']['timestamp:4'] += 1
        with self.assertRaisesRegex(ValueError, 'earlier or pending progress'):
            self.verify()

    def test_no_foreign_or_substituted_telemetry_task(self):
        task = self.event['tasks:9']['0:10']
        task['completeUsers:9']['0:8'] = party.GUEST
        with self.assertRaisesRegex(ValueError, 'task ownership'):
            self.verify()
        task['completeUsers:9']['0:8'] = party.BUILDER
        task['taskID:8'] = 'gtie:sensors_connected'
        with self.assertRaisesRegex(ValueError, 'wrong saved task'):
            self.verify()

    def test_reload_cannot_overwrite_completion_time(self):
        self.event['completed:9']['0:10']['timestamp:4'] += 1
        with self.assertRaisesRegex(ValueError, 'changed on verification'):
            self.verify()


class SavedPartyTest(unittest.TestCase):
    @staticmethod
    def power(player, earned):
        info = {'uuid:8': player, 'timestamp:4': 4000, 'claimed:1': 0}
        task = {'taskID:8': 'gtie:controller_powered', 'completeUsers:9': {'0:8': player} if earned else {}}
        return {'completed:9': {'0:10': info}, 'tasks:9': {'0:10': task}}

    def test_sync_copies_the_quest_without_machine_evidence(self):
        owner = self.power(party.BUILDER, True)
        leader = self.power(party.LEADER, False)
        party.check_shared_power(owner, leader)
        with self.assertRaisesRegex(ValueError, 'power task shared'):
            party.check_shared_power(owner, self.power(party.LEADER, True))
        with self.assertRaisesRegex(ValueError, 'task ownership mismatch'):
            party.check_shared_power(self.power(party.BUILDER, False), leader)

    def test_sync_requires_the_power_task_for_both_players(self):
        for player in (party.BUILDER, party.LEADER):
            owner = self.power(party.BUILDER, True)
            leader = self.power(party.LEADER, False)
            changed = owner if player == party.BUILDER else leader
            changed['tasks:9']['0:10']['taskID:8'] = 'gtie:sensors_connected'
            with self.assertRaisesRegex(ValueError, 'invalid power task'):
                party.check_shared_power(owner, leader)

    def test_sync_preserves_completion_time_and_claim_state(self):
        owner = self.power(party.BUILDER, True)
        for key, value in (('timestamp:4', 4001), ('uuid:8', party.BUILDER), ('claimed:1', 1)):
            leader = self.power(party.LEADER, False)
            leader['completed:9']['0:10'][key] = value
            with self.assertRaisesRegex(ValueError, 'invalid synchronized quest'):
                party.check_shared_power(owner, leader)

    def test_invitation_marks_guest_claimed_without_changing_owner(self):
        owner = self.power(party.BUILDER, True)
        guest = self.power(party.GUEST, False)
        with self.assertRaisesRegex(ValueError, 'incorrect invite completion or claim'):
            party.check_invited_credit(owner, guest, False)
        guest['completed:9']['0:10']['claimed:1'] = 1
        party.check_invited_credit(owner, guest, False)
        with self.assertRaisesRegex(ValueError, 'unexpected owner claim'):
            party.check_invited_credit(owner, guest, True)
        owner['completed:9']['0:10']['claimed:1'] = 1
        party.check_invited_credit(owner, guest, True)
        guest['completed:9']['0:10']['timestamp:4'] += 1
        with self.assertRaisesRegex(ValueError, 'incorrect invite completion or claim'):
            party.check_invited_credit(owner, guest, True)

    def test_invitation_cannot_preserve_partial_or_transfer_personal_tasks(self):
        owner = self.power(party.BUILDER, True)
        guest = self.power(party.GUEST, False)
        guest['completed:9']['0:10']['claimed:1'] = 1
        task = guest['tasks:9']['0:10']
        for key, value in (('completeUsers:9', {'0:8': party.GUEST}),
                           ('userProgress:9', {'0:10': {'uuid:8': party.GUEST, 'data:11': [1]}})):
            task[key] = value
            with self.assertRaisesRegex(ValueError, 'stale or transferred'):
                party.check_invited_credit(owner, guest, False)
            task[key] = {}

    def test_ambiguous_or_missing_party_save_marker(self):
        with tempfile.TemporaryDirectory() as tmp:
            world = Path(tmp)
            with self.assertRaisesRegex(ValueError, 'one party fixture marker'):
                party.verify(world)
            for mode in ('invite', 'party'):
                (world / f'gtie-quest-{mode}.passed').touch()
            with self.assertRaisesRegex(ValueError, 'one party fixture marker'):
                party.verify(world)
