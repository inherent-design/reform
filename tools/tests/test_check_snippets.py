"""Source excerpts must retain Unicode independently of the host's default encoding."""

import contextlib
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from tools import check_snippets


class ExcerptEncodingTests(unittest.TestCase):
    def check_with_windows_default(self, root):
        def read(path, encoding=None, errors=None):
            return path.read_bytes().decode(encoding or "cp1252", errors or "strict")
        with patch.object(check_snippets, "ROOT", root), patch.object(Path, "read_text", read):
            diagnostics = io.StringIO()
            with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(diagnostics):
                result = check_snippets.main()
            self.diagnostics = diagnostics.getvalue()
            return result

    def test_unicode_markdown_and_java_source_match_under_a_cp1252_default(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            (root / "docs").mkdir()
            source = 'final class Example { String label = "Café"; }\n'
            (root / "Example.java").write_text(source, encoding="utf-8")
            (root / "docs/example.md").write_text(
                '# “Example”\n\n<!-- snippet: Example.java -->\n```java\n' + source + '```\n',
                encoding="utf-8")
            self.assertEqual(0, self.check_with_windows_default(root))

    def test_unicode_does_not_hide_an_actual_excerpt_mismatch(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            (root / "docs").mkdir()
            (root / "Example.java").write_text('class Example { String label = "Café"; }\n', encoding="utf-8")
            (root / "docs/example.md").write_text(
                '<!-- snippet: Example.java -->\n```java\nclass Example {}\n```\n', encoding="utf-8")
            self.assertEqual(1, self.check_with_windows_default(root))
            self.assertIn("excerpt differs from Example.java", self.diagnostics)


if __name__ == "__main__":
    unittest.main()
