import os
import subprocess
import sys
import tempfile
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

import check_docs  # noqa: E402

REGISTER = """
| lychee | 0.24.2 | `lycheeverse/lychee-action` v2.9.0 | MIT | Links | none |
| markdownlint-cli2 | 0.24.2 | action | MIT | Lint | none |
| typos | 1.53.0 | `crate-ci/typos` v1.53.0 | MIT | Spelling | none |
"""


class CheckDocsTest(unittest.TestCase):
    def test_every_run_step_of_the_required_jobs_runs_locally(self):
        # Arrange
        workflow = Path(check_docs.WORKFLOW).read_text()
        register = Path(check_docs.REGISTER).read_text()
        required = workflow.split("\n  links:")[0]
        runs = [line.strip().removeprefix("run: ") for line in required.splitlines() if line.strip().startswith("run: ")]

        # Act
        steps = check_docs.workflow_steps(workflow, register)

        # Assert
        commands = [command for step in steps for command in step.commands]
        self.assertEqual(runs, [command for command in commands if command in runs])
        self.assertEqual(
            ["Markdown lint", "Spelling", "Links (repository)"],
            [step.name for step in steps if step.tool],
        )

    def test_an_action_without_a_local_equivalent_fails(self):
        # Arrange
        workflow = "jobs:\n  lint:\n    steps:\n      - uses: example/new-linter@0123 # v1\n"

        # Act and assert
        with self.assertRaisesRegex(ValueError, "example/new-linter"):
            check_docs.workflow_steps(workflow, REGISTER)

    def test_tools_run_at_the_register_version(self):
        # Arrange
        workflow = "jobs:\n  lint:\n    steps:\n      - uses: crate-ci/typos@0123 # v1.53.0\n"

        # Act
        steps = check_docs.workflow_steps(workflow, REGISTER)

        # Assert
        self.assertEqual("typos 1.53.0", steps[0].tool)

    def test_a_regeneration_that_changes_a_file_fails_even_in_a_dirty_tree(self):
        with tempfile.TemporaryDirectory() as repository:
            # Arrange
            git = ["git", "-C", repository, "-c", "user.name=t", "-c", "user.email=t@example.com"]
            subprocess.run(["git", "init", "-q", repository], check=True)
            Path(repository, "vector.json").write_text("1\n")
            subprocess.run([*git, "add", "."], check=True)
            subprocess.run([*git, "commit", "-qm", "init"], check=True)
            Path(repository, "unrelated.md").write_text("edit\n")
            original = check_docs.ROOT
            check_docs.ROOT = repository
            try:
                # Act
                unchanged = check_docs.run_command("true && git diff --exit-code")
                rewritten = check_docs.run_command("echo 2 > vector.json && git diff --exit-code")
            finally:
                check_docs.ROOT = original

            # Assert
            self.assertEqual(0, unchanged[0])
            self.assertEqual(1, rewritten[0])

    def test_steps_ignore_the_repository_a_git_hook_points_to(self):
        with tempfile.TemporaryDirectory() as checkout, tempfile.TemporaryDirectory() as hooked:
            # Arrange
            subprocess.run(["git", "init", "-q", checkout], check=True)
            subprocess.run(["git", "init", "-q", hooked], check=True)
            original = check_docs.ROOT
            check_docs.ROOT = checkout
            hook = {"GIT_DIR": str(Path(hooked, ".git")), "GIT_INDEX_FILE": str(Path(hooked, ".git", "index"))}
            try:
                with unittest.mock.patch.dict(os.environ, hook):
                    # Act
                    code, output = check_docs.run_command("git rev-parse --absolute-git-dir")
            finally:
                check_docs.ROOT = original

            # Assert
            self.assertEqual(0, code)
            self.assertEqual(str(Path(checkout, ".git").resolve()), str(Path(output.strip()).resolve()))


if __name__ == "__main__":
    unittest.main()
