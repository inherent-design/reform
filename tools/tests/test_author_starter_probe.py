"""Refuse incomplete author-starter evidence and ambiguous native input selection."""
import importlib.util
from pathlib import Path
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
spec = importlib.util.spec_from_file_location('author_starter_probe', TOOLS / 'native_platform_probe.py')
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


class AuthorStarterEvidence(unittest.TestCase):
    def test_missing_packaged_input_refuses_before_fixture_creation(self):
        with self.assertRaisesRegex(ValueError, 'exact packaged input'):
            probe.run('neoforge-1_21_1', None, 1, client=True, isolated_scene='author-starter')
        with self.assertRaisesRegex(ValueError, 'separate isolated'):
            probe.run('neoforge-1_21_1', None, 1, author_starter=Path('missing.jar'))

    def test_semantic_flags_require_actual_archive_and_changed_source(self):
        value = {'status': 'PASS', 'path': 'both', 'checks': [f'control-{i}' for i in range(12)],
                 'before': {'distance': 64}, 'after': {'distance': 77, 'label': 'Reviewed-77'},
                 'loadedStarter': {'resourceMatchesArchive': True}, 'captures': ['screen', 'settings']}
        flags = ['actualCommands', 'sameParent', 'freshScreen', 'invalidRetained', 'conditionalRetained',
                 'saved', 'activeConsumed', 'choiceOwner', 'worldClosed']
        value.update({key: True for key in flags})
        self.assertTrue(probe.author_starter_match(value))
        for key in flags:
            bad = dict(value); bad[key] = False
            self.assertFalse(probe.author_starter_match(bad), key)
        self.assertFalse(probe.author_starter_match({**value, 'loadedStarter': {}}))
        self.assertFalse(probe.author_starter_match({**value, 'after': {'distance': 64, 'label': 'Reviewed-64'}}))
        self.assertFalse(probe.author_starter_match({**value, 'checks': ['same'] * 12}))
