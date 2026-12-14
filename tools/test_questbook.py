"""Regression checks for the seven retrievals exported to GTNH BetterQuesting."""
import base64
import json
import tempfile
import unittest
import uuid
from pathlib import Path

import build_questbook as book


def read_id(tag):
    data = b''.join(tag[f'questID{part}:4'].to_bytes(8, 'big', signed=True) for part in ('High', 'Low'))
    return uuid.UUID(bytes=data)


class RetrievalTest(unittest.TestCase):
    def setUp(self):
        _, self.quests = book.load()
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)

    def test_importable_stacks_and_links(self):
        book.stage_retrievals(self.quests, self.out)
        files = list((self.out / 'bq-staging').glob('*.json'))
        self.assertEqual(7, len(files))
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
            self.assertEqual('bq_standard:retrieval', task['taskID:8'])
            self.assertEqual((0, 0), (task['autoConsume:1'], task['consume:1']))
            props = data['properties:10']['betterquesting:10']
            self.assertEqual(draft['texts']['en_US']['title'], props['name:8'])
            self.assertEqual(draft['texts']['en_US']['description'], props['desc:8'])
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
        book.stage_retrievals(self.quests, self.out)
        for locale in ('en_US', 'ru_RU', 'de_DE'):
            lines = (self.out / 'bq-lang' / f'{locale}.lang').read_text(encoding='utf-8').splitlines()
            self.assertEqual(14, len(lines))
            translated = dict(line.split('=', 1) for line in lines)
            for q in self.quests.values():
                if q['objective']['kind'] != 'item':
                    continue
                suffix = base64.urlsafe_b64encode(uuid.UUID(q['uuid']).bytes).decode().rstrip('=')
                for prop, field in [('name', 'title'), ('desc', 'description')]:
                    text = translated[f'betterquesting.quest.{suffix}.{prop}']
                    self.assertEqual(q['texts'][locale][field], text % ())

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

    def test_no_unavailable_prerequisite(self):
        self.quests['network.terminal']['requires'].append('network.power')
        with self.assertRaisesRegex(ValueError, 'unstaged prerequisite'):
            book.validate_catalog(self.quests)

    def test_stale_fragment_is_rejected_and_preserved(self):
        directory = self.out / 'bq-staging'
        directory.mkdir()
        extra = directory / 'old.json'
        extra.write_text('{}', encoding='utf-8')
        with self.assertRaisesRegex(ValueError, 'unexpected staged quests'):
            book.stage_retrievals(self.quests, self.out)
        self.assertEqual('{}', extra.read_text(encoding='utf-8'))
