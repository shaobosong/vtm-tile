"""Local Git fixtures only; no terminal sessions or network access."""
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('prepare_deps', Path(__file__).parents[1] / 'prepare-deps.py')
deps = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deps)


class PreparationTest(unittest.TestCase):
    def test_exports_reuses_invalidates_and_rejects_bad_inputs(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / 'external/android/example'
            source.mkdir(parents=True)
            def git(*args):
                return subprocess.check_output(['git', *args], cwd=source)
            git('init', '-q')
            git('config', 'core.autocrlf', 'false')
            (source / 'hello').write_text('before\n', newline='\n')
            git('add', 'hello')
            git('-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.invalid',
                'commit', '-qm', 'Fixture')
            config = root / 'android/dependencies.json'
            config.parent.mkdir()
            config.write_text(json.dumps({'example': git('rev-parse', 'HEAD').decode().strip()}))
            original = deps.ROOT
            deps.ROOT = root
            try:
                first = deps.prepare()
                self.assertEqual(first, deps.prepare())
                patch = root / 'android/patches/example'
                patch.mkdir(parents=True)
                (patch / 'series').write_text('change.patch\n')
                text = 'diff --git a/hello b/hello\n--- a/hello\n+++ b/hello\n@@ -1 +1 @@\n-before\n+after\n'
                (patch / 'change.patch').write_text(text, newline='\n')
                second = deps.prepare()
                self.assertNotEqual(first, second)
                self.assertEqual((second / 'example/hello').read_text(), 'after\n')
                self.assertEqual((source / 'hello').read_text(), 'before\n')
                self.assertFalse(git('status', '--porcelain').strip())
                (patch / 'change.patch').write_text(text.replace('-before', '-missing'), newline='\n')
                with self.assertRaises(subprocess.CalledProcessError):
                    deps.prepare()
                (source / 'hello').write_text('local edit\n')
                with self.assertRaisesRegex(RuntimeError, 'local changes'):
                    deps.prepare()
                (source / 'hello').write_text('before\n', newline='\n')
                config.write_text(json.dumps({'example': '0' * 40}))
                with self.assertRaisesRegex(RuntimeError, 'differs'):
                    deps.prepare()
                config.write_text(json.dumps({'missing': '0' * 40}))
                with self.assertRaisesRegex(RuntimeError, 'Initialize'):
                    deps.prepare()
            finally:
                deps.ROOT = original


if __name__ == '__main__':
    unittest.main()
