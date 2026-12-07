import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('generate_starters', Path(__file__).parents[1] / 'generate_starters.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class StartersTest(unittest.TestCase):
    def test_independent_outputs_follow_real_matrix_and_preserve_edits(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary) / 'starters'
            outputs = module.generate(root, '0.7.0-dev.22')
            matrix = json.loads((module.ROOT / 'gradle/minecraft-targets.json').read_text())['targets']
            self.assertEqual([p.name for p in outputs], [row['project'] for row in matrix])
            for target, path in zip(matrix, outputs):
                build = (path / 'build.gradle').read_text()
                self.assertIn('reform-' + target['loader'], build)
                self.assertIn("options.release = " + str(target['java']), build)
                self.assertIn('releases/download', build)
                self.assertNotIn('../../', build)
                self.assertTrue((path / 'gradle/wrapper/gradle-wrapper.jar').is_file())
                self.assertIn('distributionSha256Sum=', (path / 'gradle/wrapper/gradle-wrapper.properties').read_text())
                self.assertTrue((path / 'src/main/java/example/reform/ScreenExample.java').is_file())
                self.assertIn('examplescreen', (path / 'src/main/java/example/reform/ScreenClient.java').read_text())
                for command in ['examplesettings', 'examplechoices', 'exampleprefs', 'examplesubject', 'examplevalue']:
                    client_sources = '\n'.join(p.read_text() for p in (path / 'src/main/java/example/reform').glob('*.java'))
                    self.assertIn('"' + command + '"', client_sources)
                self.assertEqual((path / 'src/main/java/example/reform/ExampleSchema.java').read_bytes(),
                                 (module.SOURCE / 'src/main/java/example/reform/ExampleSchema.java').read_bytes())
            edited = outputs[0] / 'README.md'
            edited.write_text('user edit')
            with self.assertRaises(ValueError):
                module.generate(root, '0.7.0-dev.23')
            self.assertEqual(edited.read_text(), 'user edit')

    def test_screen_generation_contains_no_settings_schema_or_entry(self):
        with tempfile.TemporaryDirectory() as temporary:
            for path in module.generate(Path(temporary) / 'screen', '0.7.0-dev.22', 'screen'):
                sources = path / 'src/main/java/example/reform'
                self.assertFalse((sources / 'ExampleSchema.java').exists())
                self.assertFalse((sources / 'SettingsClient.java').exists())
                self.assertFalse((sources / 'ExampleClient.java').exists())
                self.assertIn('ScreenClient.register(registration)', (sources / 'ExampleEntry.java').read_text())
                self.assertEqual(json.loads((path / 'src/main/resources/reform-example-path.json').read_text()), {'path': 'screen'})

    def test_bad_coordinate_refuses_before_output_creation(self):
        with tempfile.TemporaryDirectory() as temporary:
            output = Path(temporary) / 'absent'
            with self.assertRaises(ValueError):
                module.generate(output, '../not-a-coordinate')
            self.assertFalse(output.exists())
