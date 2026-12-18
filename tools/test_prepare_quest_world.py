import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from build_questbook import LINE_KEY, STAGED, idparts, uid
from check_quest_merge import by_uuid, read_world
from prepare_quest_world import DATABASE, QUEST_IDS, manifest, prepare


class PrepareQuestWorldTest(unittest.TestCase):
    def setUp(self):
        root = tempfile.TemporaryDirectory()
        self.addCleanup(root.cleanup)
        self.source = Path(root.name) / 'backup'
        self.output = Path(root.name) / 'candidate'
        self.file = self.source / DATABASE
        self.file.parent.mkdir(parents=True)
        (self.source / 'level.dat').write_bytes(b'stopped')
        self.quest = {**idparts('original'), 'preRequisites:9': {}, 'rewards:9': {'0:10': {'other:8': 'keep'}}}
        self.line = {**idparts('first', 'questLineID'), 'order:3': 0, 'quests:9': {'0:10': idparts('original')}}
        self.db = {'build:8': '3.8.92-GTNH', 'format:8': '3.1.0',
                   'questSettings:10': {'betterquesting:10': {'name:8': 'Pack'}},
                   'questDatabase:9': {'0:10': self.quest}, 'questLines:9': {'0:10': self.line}}
        self.progress = self.file.parent / 'QuestProgress/owner.json'
        self.progress.parent.mkdir()
        self.progress.write_text(json.dumps({'questProgress:9': {'0:10': {
            **idparts('original'), 'completed:9': {'0:10': {'timestamp:4': 123}}}}}), encoding='utf-8')
        self.network = idparts('quest/' + STAGED[0])
        self.save()

    def save(self):
        self.file.write_text(json.dumps(self.db), encoding='utf-8')

    def reject(self):
        before = manifest(self.source)
        with self.assertRaises(ValueError):
            prepare(self.source, self.output)
        self.assertFalse(self.output.exists())
        self.assertEqual(before, manifest(self.source))

    def test_preserve_backup_settings_progress_and_order(self):
        before = manifest(self.source)
        world = prepare(self.source, self.output)
        self.assertEqual(before, manifest(self.source))
        after = manifest(world)
        self.assertEqual(before.keys(), after.keys())
        self.assertEqual([DATABASE], [k for k in before if before[k] != after[k]])
        settings, quests, lines, progress = read_world(world)
        self.assertEqual(settings['questSettings:10'], self.db['questSettings:10'])
        self.assertEqual(progress, read_world(self.source)[3])
        self.assertEqual(quests[uid('original')], self.quest)
        self.assertEqual(lines[uid('first')], self.line)
        self.assertEqual(quests.keys(), QUEST_IDS | {uid('original')})
        chapter = lines[uid(LINE_KEY)]
        self.assertEqual(1, chapter['order:3'])
        self.assertEqual(QUEST_IDS, by_uuid(chapter['quests:9']).keys())
        self.assertTrue(all(quests[key]['rewards:9'] == {} for key in QUEST_IDS))
        with self.assertRaises(ValueError):
            prepare(world, self.output.parent / 'again')
        with self.assertRaises(ValueError):
            prepare(self.source, self.output)
        self.assertEqual(after, manifest(world))

    def test_conflicts_and_orphan_progress(self):
        for row, changes in [(self.line, idparts(LINE_KEY, 'questLineID')), (self.quest, self.network),
                             (self.quest, {'preRequisites:9': {'0:10': self.network}}),
                             (self.line, {'quests:9': {'0:10': self.network}}), (self.line, {'order:3': 1}),
                             (self.db, {'format:8': 'future'}), (self.db, {'build:8': 'other'}),
                             (self.db, {'questDatabase:9': {'1:10': self.quest}})]:
            with self.subTest(changes=changes), patch.dict(row, changes):
                self.save()
                self.reject()
        self.save()
        self.progress.write_text(json.dumps({'questProgress:9': {'0:10': self.network}}), encoding='utf-8')
        self.reject()

    def test_duplicate_json_key(self):
        self.file.write_text('{"format:8": "future",' + json.dumps(self.db)[1:], encoding='utf-8')
        self.reject()

    def test_incomplete_backups_and_legacy_progress(self):
        (self.file.parent / 'QuestProgress.json').write_text('{}', encoding='utf-8')
        self.reject()
        (self.file.parent / 'QuestProgress.json').unlink()
        (self.source / 'r.0.0.mca.gz').write_bytes(b'archived')
        self.reject()

    def test_refuse_nested_destination_and_symlinks(self):
        with self.assertRaises(ValueError):
            prepare(self.source, self.source / 'copy')
        (self.source / 'linked').symlink_to(self.file)
        with self.assertRaises(ValueError):
            prepare(self.source, self.output)
        self.assertFalse(self.output.exists())

    def test_failed_verification_never_publishes_a_world(self):
        before = manifest(self.source)
        with patch('prepare_quest_world.manifest', side_effect=[before, before, {}]):
            self.reject()
        self.assertEqual([self.source], list(self.source.parent.iterdir()))

    def test_interrupted_write(self):
        before = manifest(self.source)
        with patch('os.fsync', side_effect=OSError('disk full')), self.assertRaises(OSError):
            prepare(self.source, self.output)
        self.assertEqual([self.source], list(self.source.parent.iterdir()))
        self.assertEqual(before, manifest(self.source))
