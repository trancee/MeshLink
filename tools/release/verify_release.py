#!/usr/bin/env python3
"""Verifies a published release the way a consumer receives it (ADR 0019 decision 7, step 7; ticket 60a).

From each root artifact's Gradle .module it follows every available-at module, then checks that every
listed file matches the digests in its .module, and that every file plus each .module and .pom carries a
detached signature by the release key. --checksums also requires matching .sha1 sidecars (Maven Central
writes them; Gradle's mavenLocal does not). --package-swift downloads the MeshLinkKit ZIP its
binaryTarget names and compares the SHA-256 that SwiftPM checks against the manifest's checksum.

--swift checks the published Swift package: the Package.swift at meshlink-swift's bare version tag must
name this release's MeshLinkKit ZIP, whose SHA-256 must match the manifest's checksum and the GitHub
Release asset digest; `gh attestation verify` must accept the ZIP as built by release.yml; and a fresh
SwiftPM consumer under build/release/ must resolve the tag. Needs gh (authenticated) and swift.

The release key's fingerprint comes from docs/reference/release-infrastructure.md unless --fingerprint
names one; its public key comes from keyserver.ubuntu.com, then keys.openpgp.org, unless --key names a file. Needs gpg; standard
library otherwise.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import posixpath
import re
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from collections.abc import Callable
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GROUP_PATH = "ch/trancee/meshlink"
ARTIFACTS = ("meshlink", "meshlink-core", "meshlink-crypto-sodium", "meshlink-testing")
CENTRAL = "https://repo1.maven.org/maven2"
REPOSITORY = "trancee/MeshLink"
SWIFT_REPOSITORY = "trancee/meshlink-swift"
ZIP = "MeshLinkKit.xcframework.zip"
# Maven Central reads both; the release key is on keyserver.ubuntu.com only (release-infrastructure.md).
KEYSERVERS = (
    "https://keyserver.ubuntu.com/pks/lookup?op=get&options=mr&search=0x{}",
    "https://keys.openpgp.org/vks/v1/by-fingerprint/{}",
)
DIGESTS = ("sha512", "sha256", "sha1", "md5")


def module_files(module: dict) -> tuple[dict[str, dict[str, str]], list[str]]:
    """The files a .module lists, with their digests, and the distinct available-at module URLs."""
    files: dict[str, dict[str, str]] = {}
    linked: list[str] = []
    for variant in module.get("variants", []):
        for entry in variant.get("files", []):
            files[entry["url"]] = {key: entry[key] for key in DIGESTS if key in entry}
        url = variant.get("available-at", {}).get("url")
        if url is not None and url not in linked:
            linked.append(url)
    return files, linked


def valid_signers(status: str) -> set[str]:
    """Signing and primary key fingerprints of every VALIDSIG line in gpg --status-fd output."""
    signers: set[str] = set()
    for line in status.splitlines():
        fields = line.split()
        if fields[:2] == ["[GNUPG:]", "VALIDSIG"]:
            signers.add(fields[2])
            if len(fields) > 11:
                signers.add(fields[11])
    return signers


def documented_fingerprint(text: str) -> str | None:
    """The backticked 40-hex value on the "signing key fingerprint" row of the infrastructure table."""
    for line in text.splitlines():
        if line.startswith("|") and "signing key fingerprint" in line.lower():
            match = re.search(r"`([0-9A-Fa-f]{40})`", line)
            if match:
                return match.group(1).upper()
    return None


def public_key(fingerprint: str, fetch: Callable[[str], bytes | None]) -> bytes | None:
    """The armored public key from the first keyserver that has it."""
    for keyserver in KEYSERVERS:
        key = fetch(keyserver.format(fingerprint))
        if key is not None:
            return key
    return None


def swift_binary_target(text: str) -> tuple[str, str]:
    match = re.search(r'name: "MeshLinkKit",\s*url: "([^"]+)",\s*checksum: "([0-9a-f]{64})"', text)
    if match is None:
        raise ValueError("Package.swift has no MeshLinkKit binaryTarget(url:checksum:)")
    return match.group(1), match.group(2)


def release_asset_digest(release: dict, name: str) -> str | None:
    """The SHA-256 GitHub recorded for the named asset of a Releases API response."""
    for asset in release.get("assets", []):
        if asset.get("name") == name and str(asset.get("digest", "")).startswith("sha256:"):
            return asset["digest"].removeprefix("sha256:")
    return None


def consumer_manifest(url: str, tag: str) -> str:
    return f"""// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "ReleaseConsumer",
    platforms: [.iOS(.v15)],
    dependencies: [.package(url: "{url}", exact: "{tag}")],
    targets: [
        .target(name: "ReleaseConsumer", dependencies: [.product(name: "MeshLink", package: "meshlink-swift")]),
    ]
)
"""


def command(args: list[str], cwd: Path | None = None) -> subprocess.CompletedProcess:
    return subprocess.run(args, cwd=cwd, capture_output=True, text=True)


def swift_release(version: str, work: Path, errors: list[str]) -> list[str]:
    """Appends to errors what is wrong with the meshlink-swift tag of this version, and returns them."""
    url = f"https://github.com/{REPOSITORY}/releases/download/v{version}/{ZIP}"
    manifest = fetch(f"https://raw.githubusercontent.com/{SWIFT_REPOSITORY}/{version}/Package.swift")
    if manifest is None:
        errors.append(f"meshlink-swift has no Package.swift at tag {version}")
        return errors
    named, checksum = swift_binary_target(manifest.decode())
    if named != url:
        errors.append(f"meshlink-swift {version} Package.swift names {named}, not {url}")
    archive = fetch(url)
    if archive is None:
        errors.append(f"{url} is missing")
        return errors
    if hashlib.sha256(archive).hexdigest() != checksum:
        errors.append("MeshLinkKit ZIP sha256 does not match the Package.swift checksum")
    release = command(["gh", "api", f"repos/{REPOSITORY}/releases/tags/v{version}"])
    if release.returncode != 0:
        errors.append(f"gh api failed for release v{version}: {release.stderr.strip()}")
    else:
        digest = release_asset_digest(json.loads(release.stdout or "{}"), ZIP)
        if digest != checksum:
            errors.append(f"GitHub Release v{version} {ZIP} digest does not match Package.swift")
    zip_path = work / ZIP
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    zip_path.write_bytes(archive)
    attestation = command(
        ["gh", "attestation", "verify", str(zip_path), "--repo", REPOSITORY,
         "--signer-workflow", f"{REPOSITORY}/.github/workflows/release.yml",
         "--source-ref", f"refs/tags/v{version}"]
    )
    if attestation.returncode != 0:
        errors.append(f"gh attestation verify failed for {ZIP}: {attestation.stderr.strip()}")
    consumer = work / "swift-consumer"
    (consumer / "Sources/ReleaseConsumer").mkdir(parents=True, exist_ok=True)
    (consumer / "Sources/ReleaseConsumer/Consumer.swift").write_text("import MeshLink\n")
    (consumer / "Package.swift").write_text(consumer_manifest(f"https://github.com/{SWIFT_REPOSITORY}", version))
    resolved = command(["swift", "package", "resolve"], cwd=consumer)
    if resolved.returncode != 0:
        errors.append(f"swift package resolve of meshlink-swift {version} failed: {resolved.stderr.strip()}")
    if not errors:
        print(f"meshlink-swift {version} resolves, and its ZIP matches the release and its attestation")
    return errors


def fetch(location: str) -> bytes | None:
    if "://" not in location:
        path = Path(location)
        return path.read_bytes() if path.is_file() else None
    try:
        with urllib.request.urlopen(location, timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        raise
    except urllib.error.URLError as error:
        if isinstance(error.reason, FileNotFoundError):
            return None
        raise


class Verifier:
    def __init__(self, repository: str, fingerprint: str, home: Path, checksums: bool):
        self.base = repository.rstrip("/") + "/" + GROUP_PATH
        self.fingerprint = fingerprint
        self.home = home
        self.checksums = checksums
        self.errors: list[str] = []
        self.files = 0
        self.modules: set[str] = set()

    def verify_module(self, location: str) -> None:
        """location is group-relative, for example meshlink-core/0.1.0/meshlink-core-0.1.0.module."""
        if location in self.modules:
            return
        self.modules.add(location)
        data = self.verify_file(location, {})
        if data is None:
            return
        directory = posixpath.dirname(location)
        self.verify_file(location.removesuffix(".module") + ".pom", {})
        files, linked = module_files(json.loads(data))
        for name, digests in files.items():
            self.verify_file(f"{directory}/{name}", digests)
        for url in linked:
            self.verify_module(posixpath.normpath(posixpath.join(directory, url)))

    def verify_file(self, location: str, digests: dict[str, str]) -> bytes | None:
        data = fetch(f"{self.base}/{location}")
        if data is None:
            self.errors.append(f"{location} is missing")
            return None
        self.files += 1
        for algorithm, expected in digests.items():
            if hashlib.new(algorithm, data).hexdigest() != expected:
                self.errors.append(f"{location} {algorithm} does not match its .module")
        if self.checksums:
            sidecar = fetch(f"{self.base}/{location}.sha1")
            if sidecar is None:
                self.errors.append(f"{location}.sha1 is missing")
            else:
                tokens = sidecar.decode().split()
                if not tokens or tokens[0] != hashlib.sha1(data).hexdigest():
                    self.errors.append(f"{location}.sha1 does not match")
        signature = fetch(f"{self.base}/{location}.asc")
        if signature is None:
            self.errors.append(f"{location}.asc is missing")
        elif self.fingerprint not in self.signers(data, signature):
            self.errors.append(f"{location} has no valid signature by {self.fingerprint}")
        return data

    def signers(self, data: bytes, signature: bytes) -> set[str]:
        with tempfile.TemporaryDirectory() as scratch:
            (Path(scratch) / "file").write_bytes(data)
            (Path(scratch) / "file.asc").write_bytes(signature)
            result = gpg(self.home, "--status-fd", "1", "--verify", f"{scratch}/file.asc", f"{scratch}/file")
        return valid_signers(result.stdout)


def gpg(home: Path, *args: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["gpg", "--batch", "--no-tty", "--homedir", str(home), *args], capture_output=True, text=True
    )


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--version", required=True)
    parser.add_argument("--repo", default=CENTRAL, help="Maven repository URL or directory")
    parser.add_argument("--artifact", action="append", help="root artifact IDs (default: the four libraries)")
    parser.add_argument("--fingerprint", help="release key fingerprint (default: release-infrastructure.md)")
    parser.add_argument("--key", type=Path, help="armored public key (default: the keyservers)")
    parser.add_argument("--checksums", action="store_true", help="also require matching .sha1 sidecars")
    parser.add_argument("--package-swift", type=Path, help="a rendered Package.swift whose ZIP to check")
    parser.add_argument("--swift", action="store_true", help="also check the published meshlink-swift tag")
    args = parser.parse_args(argv)

    fingerprint = args.fingerprint
    if fingerprint is None:
        infrastructure = ROOT / "docs/reference/release-infrastructure.md"
        text = infrastructure.read_text() if infrastructure.is_file() else ""
        fingerprint = documented_fingerprint(text)
        if fingerprint is None:
            print("::error::docs/reference/release-infrastructure.md names no signing key fingerprint")
            return 1
    fingerprint = fingerprint.upper()

    with tempfile.TemporaryDirectory() as home:
        try:
            Path(home).chmod(0o700)
            key = args.key.read_bytes() if args.key else public_key(fingerprint, fetch)
            if key is None or gpg(Path(home), "--import", input_file(home, key)).returncode != 0:
                print(f"::error::cannot import the public key {fingerprint}")
                return 1
            verifier = Verifier(args.repo, fingerprint, Path(home), args.checksums)
            for artifact in args.artifact or ARTIFACTS:
                verifier.verify_module(f"{artifact}/{args.version}/{artifact}-{args.version}.module")
        finally:
            subprocess.run(["gpgconf", "--homedir", home, "--kill", "gpg-agent"], capture_output=True)
    errors = verifier.errors

    if args.package_swift is not None:
        url, checksum = swift_binary_target(args.package_swift.read_text())
        archive = fetch(url)
        if archive is None:
            errors.append(f"{url} is missing")
        elif hashlib.sha256(archive).hexdigest() != checksum:
            errors.append("MeshLinkKit ZIP sha256 does not match the Package.swift checksum")
        else:
            print("MeshLinkKit ZIP matches its SwiftPM checksum")

    if args.swift:
        swift_release(args.version, ROOT / "build/release" / args.version, errors)

    for error in errors:
        print(f"::error::{error}")
    if errors:
        return 1
    print(f"verified {verifier.files} files from {len(verifier.modules)} modules signed by {fingerprint}")
    return 0


def input_file(home: str, data: bytes) -> str:
    path = Path(home) / "import.asc"
    path.write_bytes(data)
    return str(path)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
