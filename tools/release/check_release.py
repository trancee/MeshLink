#!/usr/bin/env python3
"""Checks a release before the approval gate (ADR 0019 decision 7, step 1; ticket 60a).

A tag run (--tag vX.Y.Z) fails unless the tag is v + meshlink.version from gradle.properties, the version
is not a snapshot, CHANGELOG.md has a "## [X.Y.Z]" section, and that section links at least one device
evidence record under docs/evidence/ that exists (ADR 0017 decision 7). A dry run (--dry-run) builds
meshlink.version without "-SNAPSHOT" and reports the changelog findings as warnings.

Prints "version=X.Y.Z" (append it to $GITHUB_OUTPUT) and writes the section, without its heading, to
--notes for the GitHub Release. Standard library only.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

SNAPSHOT = "-SNAPSHOT"
LINK = re.compile(r"\]\(((?:\./)?docs/evidence/[^)#\s]+)\)")


def gradle_version(root: Path) -> str:
    for line in (root / "gradle.properties").read_text().splitlines():
        key, _, value = line.partition("=")
        if key.strip() == "meshlink.version":
            return value.strip()
    raise SystemExit("::error::gradle.properties has no meshlink.version")


def changelog_section(text: str, version: str) -> str | None:
    """The body of "## [version]" up to the next "## " heading, or None."""
    heading = re.compile(rf"^## \[{re.escape(version)}\](?:\s.*)?$", re.MULTILINE)
    match = heading.search(text)
    if match is None:
        return None
    rest = text[match.end():]
    following = re.search(r"^## ", rest, re.MULTILINE)
    body = rest[: following.start()] if following else rest
    return body.strip() + "\n"


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--tag", help="the pushed release tag, for example v0.1.0")
    mode.add_argument("--dry-run", action="store_true", help="warn instead of failing on changelog findings")
    parser.add_argument("--root", default=Path(__file__).resolve().parents[2], type=Path)
    parser.add_argument("--notes", type=Path, help="write the changelog section here")
    args = parser.parse_args(argv)

    errors: list[str] = []
    findings: list[str] = []
    declared = gradle_version(args.root)
    if args.dry_run:
        version = declared.removesuffix(SNAPSHOT)
    else:
        version = declared
        if declared.endswith(SNAPSHOT):
            errors.append(f"meshlink.version {declared} is a snapshot")
        if args.tag != f"v{declared}":
            errors.append(f"tag {args.tag} does not match meshlink.version {declared}")

    section = changelog_section((args.root / "CHANGELOG.md").read_text(), version)
    if section is None:
        findings.append(f"CHANGELOG.md has no [{version}] section")
    else:
        links = LINK.findall(section)
        if not links:
            findings.append(f"CHANGELOG.md [{version}] links no device evidence record under docs/evidence/")
        for link in links:
            path = link.removeprefix("./")
            if not (args.root / path).is_file():
                findings.append(f"{path} does not exist")

    if args.dry_run:
        for finding in findings:
            print(f"::warning::{finding}")
    else:
        errors += findings
    for error in errors:
        print(f"::error::{error}")

    if args.notes is not None:
        args.notes.write_text(section if section is not None else f"Dry run: CHANGELOG.md has no [{version}] section.\n")
    print(f"version={version}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
