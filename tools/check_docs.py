#!/usr/bin/env python3
"""Run the required checks of `.github/workflows/docs.yml` locally.

Python 3 standard library only; the pre-commit hook `.githooks/pre-commit` runs it.
It reads the steps from `docs.yml` itself, so the local run can't drift from CI:

- every `run:` step of the `lint` and `spec` jobs runs as written, the `spec` job's
  steps in order; `<command> && git diff --exit-code` fails if the command changes
  any file, so a dirty work tree doesn't fail it;
- every `uses:` action runs its local tool at the version the dependency register
  (`docs/reference/dependencies.md`) lists, and the `links` job runs lychee offline,
  as on a pull request. An action without a local equivalent fails the run.

It also runs the Gradle tasks of `build.yml`'s `check` that verify docs and
sources without compiling them (`GRADLE_DOCS_STEP`): generated pages, ADR index,
dependency register, doc code regions, ticket references, names and file sizes
(Constitution D9). They need a few seconds once compiled.

It checks the work tree, not only the staged files. Exits non-zero if any step
fails or a tool is missing or at another version.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WORKFLOW = os.path.join(ROOT, ".github", "workflows", "docs.yml")
REGISTER = os.path.join(ROOT, "docs", "reference", "dependencies.md")
JOBS = ("lint", "spec", "links")
SEQUENTIAL_JOBS = ("spec",)
DIFF_CHECK = " && git diff --exit-code"
SKIPPED_ACTIONS = ("actions/checkout",)
GRADLE_DOCS_TASKS = (
    "checkAgentDocs",
    "checkDependencyRegister",
    "checkDocumentationRegions",
    "checkTicketReferences",
    "checkNames",
    "checkFileSizes",
    ":meshlink:testAndroidHostTest --tests '*ReferenceTest'",
)


@dataclass
class Step:
    """One check: a display name and the shell commands it runs in order."""

    name: str
    commands: list = field(default_factory=list)
    tool: str = ""


def register_version(register: str, tool: str) -> str:
    """The version the register's CI tools table lists for [tool]."""
    match = re.search(rf"^\| {re.escape(tool)} \| ([^ |]+) \|", register, re.MULTILINE)
    if match is None:
        raise ValueError(f"{tool} has no row in {os.path.relpath(REGISTER, ROOT)}")
    return match.group(1)


def action_step(action: str, settings: dict, register: str) -> Step | None:
    """The local equivalent of the `uses:` [action] with its `with:` [settings]."""
    if action in SKIPPED_ACTIONS:
        return None
    if action == "DavidAnson/markdownlint-cli2-action":
        version = register_version(register, "markdownlint-cli2")
        globs = settings.get("globs", "").strip('"')
        return Step("Markdown lint", [f'npx --yes markdownlint-cli2@{version} "{globs}"'], tool="npx")
    if action == "crate-ci/typos":
        return Step("Spelling", ["typos"], tool=f"typos {register_version(register, 'typos')}")
    if action == "lycheeverse/lychee-action":
        version = register_version(register, "lychee")
        return Step("Links (repository)", ["lychee --no-progress --offline ."], tool=f"lychee {version}")
    raise ValueError(f"docs.yml uses {action}, which has no local equivalent in tools/check_docs.py")


def workflow_steps(workflow: str, register: str) -> list:
    """The checks of [workflow]'s required jobs; a sequential job's steps become one step."""
    steps, job, job_name, name, action, settings = [], None, None, None, None, {}
    grouped = {}

    def flush_action():
        nonlocal action, settings
        if action is not None and job in JOBS:
            step = action_step(action, settings, register)
            if step is not None and step.name not in {existing.name for existing in steps}:
                steps.append(step)
        action, settings = None, {}

    for line in workflow.splitlines():
        if re.match(r"^  [a-z-]+:$", line):
            flush_action()
            job = line.strip().rstrip(":")
            job_name = job
            continue
        if line.startswith("    name: "):
            job_name = line.strip().removeprefix("name: ")
            continue
        stripped = line.strip()
        if stripped.startswith("- "):
            flush_action()
            name = None
            stripped = stripped[2:]
        if stripped.startswith("name: ") and line.startswith("      "):
            name = stripped.removeprefix("name: ")
        elif stripped.startswith("uses: "):
            action = stripped.removeprefix("uses: ").split("@")[0]
        elif action is not None and re.match(r"^[a-zA-Z]+: ", stripped) and line.startswith("          "):
            key, value = stripped.split(": ", 1)
            settings[key] = value
        elif stripped.startswith("run: ") and job in JOBS:
            command = stripped.removeprefix("run: ")
            if job in SEQUENTIAL_JOBS:
                group = grouped.setdefault(job, Step(job_name))
                if group not in steps:
                    steps.append(group)
                group.commands.append(command)
            else:
                steps.append(Step(name or command, [command]))
    flush_action()
    return steps


def missing_tool(tool: str) -> str | None:
    """Why [tool] ("name" or "name version") can't run here, or `None`."""
    if not tool:
        return None
    name, _, version = tool.partition(" ")
    if shutil.which(name) is None:
        return f"{name} is not installed (see the CI tools in docs/reference/dependencies.md)"
    if version:
        output = subprocess.run([name, "--version"], capture_output=True, text=True).stdout
        if version not in output.split():
            return f"{name} is {output.strip()}, CI runs {version}"
    return None


def step_environment() -> dict:
    """This process's environment without the repository variables a git hook sets.

    A pre-commit hook exports `GIT_DIR` and `GIT_INDEX_FILE`; a step that runs git
    in another repository (a test's temporary one) would act on the hooked one.
    """
    local = subprocess.run(["git", "rev-parse", "--local-env-vars"], capture_output=True, text=True).stdout.split()
    return {name: value for name, value in os.environ.items() if name not in local}


def changes() -> str:
    """The work tree's changes, to detect a command that rewrites files."""
    environment = step_environment()
    status = subprocess.run(
        ["git", "status", "--porcelain", "--untracked-files=all"], cwd=ROOT, capture_output=True, env=environment
    )
    diff = subprocess.run(["git", "diff", "--binary"], cwd=ROOT, capture_output=True, env=environment)
    return (status.stdout + diff.stdout).decode(errors="replace")


def gradle_docs_step() -> Step:
    """The Gradle docs, names and file-size checks that `./gradlew check` runs in `build.yml`."""
    return Step("Gradle docs checks (build.yml)", [f"./gradlew -q {' '.join(GRADLE_DOCS_TASKS)}"])


def run_command(command: str) -> tuple:
    """Runs [command] from the repository root; returns its exit code and output."""
    regenerates = command.endswith(DIFF_CHECK)
    before = changes() if regenerates else ""
    shell = command.removesuffix(DIFF_CHECK) if regenerates else command
    result = subprocess.run(["bash", "-c", shell], cwd=ROOT, capture_output=True, text=True, env=step_environment())
    output = result.stdout + result.stderr
    if result.returncode == 0 and regenerates and changes() != before:
        return 1, output + f"`{shell}` changed files; commit the regenerated files.\n"
    return result.returncode, output


def run_step(step: Step) -> tuple:
    """Runs [step]'s commands until one fails; returns its exit code and output."""
    problem = missing_tool(step.tool)
    if problem is not None:
        return 1, problem + "\n"
    output = ""
    for command in step.commands:
        code, text = run_command(command)
        output += text
        if code != 0:
            return code, output
    return 0, output


def main() -> int:
    with open(WORKFLOW, encoding="utf-8") as file:
        workflow = file.read()
    with open(REGISTER, encoding="utf-8") as file:
        register = file.read()
    steps = [*workflow_steps(workflow, register), gradle_docs_step()]
    serial = [step for step in steps if any(command.endswith(DIFF_CHECK) for command in step.commands)]
    parallel = [step for step in steps if step not in serial]
    outcome = {step.name: run_step(step) for step in serial}
    if parallel:
        with ThreadPoolExecutor(max_workers=len(parallel)) as pool:
            for step, result in zip(parallel, pool.map(run_step, parallel)):
                outcome[step.name] = result
    results = [outcome[step.name] for step in steps]
    failed = 0
    for step, (code, output) in zip(steps, results):
        print(f"{'ok  ' if code == 0 else 'FAIL'} {step.name}")
        if code != 0:
            failed += 1
            print("     " + output.strip().replace("\n", "\n     "))
    if failed:
        print(f"{failed} docs check(s) failed, as CI would; skip once with `git commit --no-verify`.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
