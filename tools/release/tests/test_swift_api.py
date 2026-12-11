import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


SCRIPT = Path(__file__).resolve().parents[3] / "swift/ci/check_api.py"

# A compiler fixture exposes only the declarations in the package being built. Like the real
# digester, it exits successfully even when its report contains a removal.
XCRUN = """\
import pathlib
import sys

args = sys.argv[1:]
if args[0] == '--sdk':
    print('/fixture/sdk')
else:
    report = pathlib.Path(args[args.index('-o') + 1])
    if '-dump-sdk' in args:
        report.write_text(pathlib.Path('declarations').read_text())
    else:
        previous, current = [pathlib.Path(args[index + 1]) for index, arg in enumerate(args) if arg == '--input-paths']
        removed = set(previous.read_text().splitlines()) - set(current.read_text().splitlines())
        report.write_text('/* Removed declarations */\\n\\n' + ''.join(f'{name} has been removed\\n' for name in sorted(removed)))
"""


class SwiftApiTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.work = Path(work.name)
        self.candidate = self.work / "swift-local"
        self.releases = self.work / "meshlink-swift"
        self.bin = self.work / "bin"
        for directory in (self.candidate, self.releases, self.bin):
            directory.mkdir()
        self.git("init", "--quiet")
        self.git("config", "user.name", "Release fixture")
        self.git("config", "user.email", "release-fixture@invalid")
        self.git("config", "commit.gpgsign", "false")
        self.git("config", "tag.gpgSign", "false")
        self.tool("xcrun", f"#!{sys.executable}\n{XCRUN}")
        self.tool("xcodebuild", '#!/bin/sh\ntest -f declarations\n')

    def git(self, *args):
        subprocess.run(["git", *args], cwd=self.releases, check=True, capture_output=True)

    def tool(self, name, content):
        executable = self.bin / name
        executable.write_text(content)
        executable.chmod(0o755)

    def commit(self, version, *declarations):
        (self.releases / "declarations").write_text("\n".join(declarations))
        url = f'https://example.invalid/releases/download/v{version}/MeshLinkKit.xcframework.zip'
        (self.releases / "Package.swift").write_text(f'url: "{url}",\n')
        self.git("add", ".")
        self.git("commit", "--quiet", "--allow-empty", "-m", f"Package at {version}")

    def tag(self, version):
        self.git("tag", "--annotate", version, "-m", f"MeshLink {version}")

    def check(self, version=None, declarations=()):
        args = [sys.executable, str(SCRIPT), "--out", str(self.work / "api")]
        if version is not None:
            (self.candidate / "declarations").write_text("\n".join(declarations))
            args += ["--version", version, "--release-repository", self.releases.as_uri()]
        return subprocess.run(
            args,
            cwd=self.releases if version is None else self.candidate,
            env={**os.environ, "PATH": f"{self.bin}{os.pathsep}{os.environ['PATH']}", "GITHUB_STEP_SUMMARY": str(self.work / "summary")},
            capture_output=True,
            text=True,
            timeout=10,
        )

    def test_first_release_dumps_the_candidate_without_diagnosing(self):
        result = self.check("0.1.0", declarations=("MeshNode",))

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("No earlier release", (self.work / "summary").read_text())
        self.assertEqual("MeshNode", (self.work / "api/MeshLink.json").read_text())
        self.assertFalse((self.work / "api/diagnose.txt").exists())

    def test_incompatible_patch_fails_against_numeric_latest_earlier_tag(self):
        self.commit("0.1.9", "MeshNode")
        self.tag("0.1.9")
        self.commit("0.1.10", "MeshNode", "NodeID")
        self.tag("0.1.10")
        self.commit("0.1.11", "MeshNode")
        self.tag("0.1.11")  # The same release tagged by an earlier attempt is not the previous release.
        self.tag("v0.1.10")
        self.commit("9.0.0", "FutureOnly")
        self.tag("9.0.0")

        result = self.check("0.1.11", declarations=("MeshNode",))

        self.assertEqual(1, result.returncode)
        self.assertIn("NodeID has been removed", result.stdout)
        self.assertIn("Breaking API changes from 0.1.10 to 0.1.11", (self.work / "summary").read_text())

    def test_unavailable_distribution_repository_is_not_the_first_release(self):
        self.releases.rename(self.work / "unavailable")

        result = self.check("0.1.0", declarations=("MeshNode",))

        self.assertEqual(1, result.returncode)
        self.assertIn("git", result.stderr)
        self.assertFalse((self.work / "summary").exists())

    def test_compatible_patch_passes(self):
        self.commit("0.1.0", "MeshNode")
        self.tag("0.1.0")

        result = self.check("0.1.1", declarations=("MeshNode",))

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("No breaking API change since 0.1.0", (self.work / "summary").read_text())

    def test_breaks_need_a_minor_at_zero_or_a_major_thereafter(self):
        self.commit("0.1.0", "MeshNode")
        self.tag("0.1.0")
        self.commit("1.0.0", "MeshNode")
        self.tag("1.0.0")
        for version, expected in (("0.2.0", 0), ("1.1.0", 1), ("2.0.0", 0)):
            with self.subTest(version=version):
                result = self.check(version)

                self.assertEqual(expected, result.returncode, result.stderr)
                self.assertIn("MeshNode has been removed", (self.work / "api/diagnose.txt").read_text())

    def test_distribution_uses_its_current_version_tag_on_later_commits(self):
        self.commit("0.1.0", "MeshNode")
        self.tag("0.1.0")
        self.commit("0.1.0", "Replacement")

        result = self.check()

        self.assertEqual(1, result.returncode)
        self.assertIn("MeshNode has been removed", result.stdout)

    def test_distribution_on_the_tagged_commit_compares_to_the_previous_release(self):
        self.commit("0.1.0", "MeshNode")
        self.tag("0.1.0")
        self.commit("0.1.1", "Replacement")
        self.tag("0.1.1")

        result = self.check()

        self.assertEqual(1, result.returncode)
        self.assertIn("Breaking API changes from 0.1.0 to 0.1.1", (self.work / "summary").read_text())


if __name__ == "__main__":
    unittest.main()
