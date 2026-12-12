#!/usr/bin/env python3
"""Check the Swift API of the package in the working directory against a distribution tag."""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path


VERSION = re.compile(r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")
RELEASE_ZIP = re.compile(r'/releases/download/v([^/]+)/MeshLinkKit\.xcframework\.zip"')
TAG_PREFIX = "refs/tags/"


def run(*command: str, directory: Path, capture: bool = False) -> str:
    result = subprocess.run(command, cwd=directory, check=True, text=True, stdout=subprocess.PIPE if capture else None)
    return result.stdout.strip() if capture else ""


def version_parts(version: str) -> tuple[int, int, int]:
    match = VERSION.fullmatch(version)
    if match is None:
        raise ValueError(f"expected a bare release version, got {version!r}")
    major, minor, patch = (int(part) for part in match.groups())
    return major, minor, patch


def previous_version(package: Path, repository: str, current: str, head: str | None) -> str | None:
    current_parts = version_parts(current)
    tags = run("git", "ls-remote", "--tags", "--", repository, directory=package, capture=True)
    references = {reference: revision for revision, reference in (line.split("\t") for line in tags.splitlines())}
    earlier = []
    for reference, revision in references.items():
        tag = reference.removeprefix(TAG_PREFIX)
        if VERSION.fullmatch(tag) is None:
            continue
        parts = version_parts(tag)
        # Release preflight runs before the distribution commit exists; even on rerun its own
        # version is not a baseline. Distribution CI can use that tag on later commits.
        if parts > current_parts or (head is None and parts == current_parts):
            continue
        if references.get(reference + "^{}", revision) != head:
            earlier.append((parts, tag))
    return max(earlier)[1] if earlier else None


def dump(package: Path, destination: Path) -> None:
    build = package / ".build/api"
    run(
        "xcodebuild", "build", "-scheme", "MeshLink", "-destination", "generic/platform=iOS Simulator",
        "-derivedDataPath", str(build), "ARCHS=arm64", "-quiet", directory=package,
    )
    products = str(build / "Build/Products/Debug-iphonesimulator")
    sdk = run("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path", directory=package, capture=True)
    run(
        "xcrun", "swift-api-digester", "-dump-sdk", "-module", "MeshLink", "-I", products, "-F", products,
        "-sdk", sdk, "-target", "arm64-apple-ios15.0-simulator", "-o", str(destination), directory=package,
    )


def summarize(message: str) -> None:
    print(message)
    if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(summary).open("a") as stream:
            stream.write(message + "\n")


def manifest_version(package: Path) -> str:
    match = RELEASE_ZIP.search((package / "Package.swift").read_text())
    if match is None:
        raise ValueError("Package.swift names no release ZIP")
    return match[1]


def check(package: Path, output: Path, current: str, repository: str, head: str | None) -> int:
    current_major, current_minor, _ = version_parts(current)
    output.mkdir(parents=True, exist_ok=True)
    candidate = output / "MeshLink.json"
    dump(package, candidate)
    previous = previous_version(package, repository, current, head)
    if previous is None:
        summarize(f"No earlier release: the {current} dump is the baseline.")
        return 0

    baseline = output / "MeshLink-previous.json"
    with tempfile.TemporaryDirectory(prefix="meshlink-swift-baseline-") as temporary:
        checkout = Path(temporary)
        run("git", "init", "--quiet", directory=checkout)
        reference = TAG_PREFIX + previous
        run("git", "fetch", "--quiet", "--depth=1", "--no-tags", "--", repository, reference, directory=checkout)
        run("git", "checkout", "--quiet", "--detach", "FETCH_HEAD", directory=checkout)
        dump(checkout, baseline)

    report = output / "diagnose.txt"
    run(
        "xcrun", "swift-api-digester", "-diagnose-sdk", "--input-paths", str(baseline), "--input-paths", str(candidate),
        "-o", str(report), directory=package,
    )
    # The digester exits successfully even when it reports breaking changes.
    breaking = [line for line in report.read_text().splitlines() if line.strip() and not line.startswith("/*")]
    if not breaking:
        summarize(f"No breaking API change since {previous}.")
        return 0

    summarize(f"Breaking API changes from {previous} to {current}:\n```\n" + "\n".join(breaking) + "\n```")
    previous_major, previous_minor, _ = version_parts(previous)
    if current_major > previous_major or (current_major == previous_major == 0 and current_minor > previous_minor):
        print(f"::warning::breaking API changes from {previous} to {current}, allowed by the version bump")
        return 0
    for line in breaking:
        print(f"::error::{line}")
    print(f"::error::{current} must bump the major version (the minor version while it is 0) for these changes")
    return 1


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("build/api"), help="API dump and comparison output directory")
    parser.add_argument("--version", help="release candidate version (otherwise read the distribution manifest)")
    parser.add_argument("--release-repository", help="distribution Git URL for a candidate not yet pushed")
    args = parser.parse_args()
    try:
        package = Path.cwd()
        output = args.out.resolve()
        if args.release_repository is not None:
            if args.version is None:
                parser.error("--release-repository requires --version")
            return check(package, output, args.version, args.release_repository, None)
        if args.version is not None:
            parser.error("--version requires --release-repository")
        head = run("git", "rev-parse", "HEAD", directory=package, capture=True)
        return check(package, output, manifest_version(package), str(package), head)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"::error::{error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
