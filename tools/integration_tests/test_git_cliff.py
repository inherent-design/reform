"""Exercise pinned git-cliff against real disposable Git histories; no releases or network."""

from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class GitCliffIntegration(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="reform-cliff-test-")
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.git("init", "-q")
        self.git("config", "user.name", "Fixture")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        shutil.copy2(ROOT / "cliff.toml", self.root / "cliff.toml")
        (self.root / ".gitignore").write_text("build/\n")
        (self.root / "gradle.properties").write_text("mod_version=1.1.0\n")
        (self.root / "CHANGELOG.md").write_text(
            "# Changelog\n\n<!-- git-cliff: end of header -->\n\n"
            "## 1.0.0\n\n- Retained published history.\n")
        self.git("add", ".")
        self.git("commit", "-qm", "Historical baseline without conventional syntax")
        self.git("tag", "v1.0.0")

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.root), *args],
                                       stderr=subprocess.STDOUT, text=True)

    def commit(self, message):
        self.git("commit", "--allow-empty", "-qm", message)

    def cliff(self, *args, check=True):
        return subprocess.run([
            "git-cliff", "--config", str(self.root / "cliff.toml"),
            "--repository", str(self.root), "--offline", "--no-exec", *args,
        ], cwd=self.root, check=check, capture_output=True, text=True)

    def test_current_tag_notes_exclude_prior_release(self):
        self.commit("feat(editor): retain selected value")
        self.commit("fix: preserve the original owner")
        self.commit("chore(release): prepare 1.1.0")
        self.git("tag", "v1.1.0")
        notes = self.cliff("--current", "--strip", "all").stdout
        self.assertIn("## 1.1.0", notes)
        self.assertIn("Retain selected value", notes)
        self.assertIn("Preserve the original owner", notes)
        self.assertNotIn("Historical baseline", notes)
        self.assertNotIn("1.0.0", notes)
        self.assertNotIn("prepare 1.1.0", notes)

    def test_candidate_reservations_are_quiet_but_breaking_changes_remain(self):
        self.commit("chore: reserve the next candidate")
        self.commit("build: Reserve preview candidate")
        self.commit("fix(icons): align inline glyphs")
        self.commit("build: reserve incompatible artifact layout\n\n"
                    "BREAKING CHANGE: consumers must update their artifact paths")
        notes = self.cliff("--unreleased", "--strip", "all").stdout
        self.assertNotIn("Reserve the next candidate", notes)
        self.assertNotIn("Reserve preview candidate", notes)
        self.assertIn("Align inline glyphs", notes)
        self.assertIn("[breaking] Reserve incompatible artifact layout", notes)

    def test_prepend_preserves_published_history(self):
        original = (self.root / "CHANGELOG.md").read_text()
        self.commit("feat: expose an exact editor")
        self.cliff("--unreleased", "--tag", "v1.1.0", "--prepend", "CHANGELOG.md")
        actual = (self.root / "CHANGELOG.md").read_text()
        self.assertIn("## 1.1.0", actual)
        self.assertIn("Expose an exact editor", actual)
        self.assertEqual(actual.count("# Changelog"), 1)
        published = original[original.index("## 1.0.0"):]
        self.assertTrue(actual.endswith(published))

    def test_new_unconventional_commit_is_refused(self):
        self.commit("just fix stuff")
        result = self.cliff("--unreleased", "--strip", "all", check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("not conventional", result.stderr)

    def test_unknown_conventional_type_is_refused(self):
        self.commit("unknown: hide an unclassified change")
        result = self.cliff("--unreleased", "--strip", "all", check=False)
        self.assertNotEqual(result.returncode, 0)

    def test_breaking_changes_are_preserved(self):
        self.commit("feat(editor)!: replace an incompatible contract")
        notes = self.cliff("--unreleased", "--strip", "all").stdout
        self.assertIn("[breaking]", notes)
        self.assertIn("Replace an incompatible contract", notes)

    def test_release_maintenance_breaking_footer_is_preserved(self):
        self.commit("chore(release): change artifact layout\n\n"
                    "BREAKING CHANGE: consumers must use the new artifact layout")
        result = self.cliff("--unreleased", "--strip", "all", check=False)
        self.assertEqual(result.returncode, 0, result.stderr)
        notes = result.stdout
        self.assertIn("### Maintenance", notes)
        self.assertIn("[breaking] Change artifact layout", notes)
        self.assertIn("Change artifact layout. consumers must use the new artifact layout", notes)


if __name__ == "__main__":
    unittest.main()
