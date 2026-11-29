import importlib.util
import io
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

MODULE = Path(__file__).resolve().parents[1] / "check_release.py"
spec = importlib.util.spec_from_file_location("check_release", MODULE)
check_release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check_release)

CHANGELOG = """\
# Changelog

Intro.

## [Unreleased]

### Added

- Something new.

## [0.1.0] - 2026-12-01

Device evidence: [8-phone run](docs/evidence/2026-12-01-release/README.md).

### Added

- The first release.

## [0.0.9] - 2026-11-01

- Older.
"""


class CheckReleaseTest(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        (self.root / "docs/evidence/2026-12-01-release").mkdir(parents=True)
        (self.root / "docs/evidence/2026-12-01-release/README.md").write_text("# Evidence\n")
        self.write("0.1.0", CHANGELOG)

    def write(self, version, changelog):
        (self.root / "gradle.properties").write_text(f"org.gradle.caching=true\nmeshlink.version={version}\n")
        (self.root / "CHANGELOG.md").write_text(changelog)

    def run_check(self, *args):
        out = io.StringIO()
        with redirect_stdout(out):
            code = check_release.main(["--root", str(self.root), *args])
        return code, out.getvalue()

    def test_aTagThatMatchesTheVersionWithAnEvidencedSectionPasses(self):
        code, out = self.run_check("--tag", "v0.1.0")

        self.assertEqual(0, code, out)
        self.assertIn("version=0.1.0", out)

    def test_aTagThatDiffersFromTheVersionFails(self):
        code, out = self.run_check("--tag", "v0.1.1")

        self.assertEqual(1, code)
        self.assertIn("::error::tag v0.1.1 does not match meshlink.version 0.1.0", out)

    def test_aSnapshotVersionFailsATagRun(self):
        self.write("0.1.0-SNAPSHOT", CHANGELOG)

        code, out = self.run_check("--tag", "v0.1.0-SNAPSHOT")

        self.assertEqual(1, code)
        self.assertIn("::error::meshlink.version 0.1.0-SNAPSHOT is a snapshot", out)

    def test_aMissingChangelogSectionFailsATagRun(self):
        self.write("0.2.0", CHANGELOG)

        code, out = self.run_check("--tag", "v0.2.0")

        self.assertEqual(1, code)
        self.assertIn("::error::CHANGELOG.md has no [0.2.0] section", out)

    def test_aSectionWithoutAnEvidenceLinkFailsATagRun(self):
        self.write("0.0.9", CHANGELOG)

        code, out = self.run_check("--tag", "v0.0.9")

        self.assertEqual(1, code)
        self.assertIn("::error::CHANGELOG.md [0.0.9] links no device evidence record under docs/evidence/", out)

    def test_anEvidenceLinkThatDoesNotResolveFailsATagRun(self):
        (self.root / "docs/evidence/2026-12-01-release/README.md").unlink()

        code, out = self.run_check("--tag", "v0.1.0")

        self.assertEqual(1, code)
        self.assertIn("::error::docs/evidence/2026-12-01-release/README.md does not exist", out)

    def test_aDryRunBuildsTheSnapshotVersionWithoutItsSuffixAndWarnsOnlyForTheChangelog(self):
        self.write("0.2.0-SNAPSHOT", CHANGELOG)

        code, out = self.run_check("--dry-run")

        self.assertEqual(0, code, out)
        self.assertIn("version=0.2.0", out)
        self.assertIn("::warning::CHANGELOG.md has no [0.2.0] section", out)

    def test_theNotesAreTheVersionSectionWithoutItsHeading(self):
        notes = self.root / "notes.md"

        code, _ = self.run_check("--tag", "v0.1.0", "--notes", str(notes))

        self.assertEqual(0, code)
        self.assertEqual(
            "Device evidence: [8-phone run](docs/evidence/2026-12-01-release/README.md).\n\n"
            "### Added\n\n- The first release.\n",
            notes.read_text(),
        )

    def test_aDryRunWithoutASectionWritesPlaceholderNotes(self):
        self.write("0.2.0-SNAPSHOT", CHANGELOG)
        notes = self.root / "notes.md"

        self.run_check("--dry-run", "--notes", str(notes))

        self.assertEqual("Dry run: CHANGELOG.md has no [0.2.0] section.\n", notes.read_text())


if __name__ == "__main__":
    unittest.main()
