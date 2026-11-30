#!/usr/bin/env python3
"""Proves the release signing secrets sign as the recorded key (ADR 0019 decision 8; ticket 60b).

The publish job runs this before anything is uploaded. It imports SIGNING_KEY into a throwaway GnuPG
home, signs a fixed message with SIGNING_KEY_PASSWORD and requires a valid signature whose signing or
primary key is the fingerprint in docs/reference/release-infrastructure.md (or --fingerprint). It
prints fingerprints only, never the key or the passphrase. Needs gpg; standard library otherwise.
"""

from __future__ import annotations

import argparse
import importlib.util
import os
import subprocess
import sys
import tempfile
from collections.abc import Mapping
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("verify_release", HERE / "verify_release.py")
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)

MESSAGE = b"MeshLink release signing key check\n"


def signers(key: str, passphrase: str) -> set[str]:
    """Fingerprints of the valid signature that the key and passphrase make, or none."""
    with tempfile.TemporaryDirectory() as scratch:
        home = Path(scratch) / "gnupg"
        home.mkdir(mode=0o700)
        base = ["gpg", "--batch", "--no-tty", "--homedir", str(home), "--pinentry-mode", "loopback"]
        secret = Path(scratch) / "key.asc"
        secret.write_text(key)
        message = Path(scratch) / "message"
        message.write_bytes(MESSAGE)
        try:
            if subprocess.run([*base, "--import", str(secret)], capture_output=True).returncode != 0:
                return set()
            signed = subprocess.run(
                [*base, "--passphrase-fd", "0", "--detach-sign", "--output", f"{message}.sig", str(message)],
                input=passphrase.encode(), capture_output=True,
            )
            if signed.returncode != 0:
                return set()
            result = subprocess.run(
                [*base, "--status-fd", "1", "--verify", f"{message}.sig", str(message)], capture_output=True, text=True
            )
        finally:
            subprocess.run(["gpgconf", "--homedir", str(home), "--kill", "gpg-agent"], capture_output=True)
    return verify.valid_signers(result.stdout)


def main(argv: list[str], environment: Mapping[str, str] = os.environ) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--fingerprint", help="release key fingerprint (default: release-infrastructure.md)")
    args = parser.parse_args(argv)

    fingerprint = args.fingerprint
    if fingerprint is None:
        infrastructure = verify.ROOT / "docs/reference/release-infrastructure.md"
        fingerprint = verify.documented_fingerprint(infrastructure.read_text() if infrastructure.is_file() else "")
        if fingerprint is None:
            print("::error::docs/reference/release-infrastructure.md names no signing key fingerprint")
            return 1
    fingerprint = fingerprint.upper()

    key = environment.get("SIGNING_KEY", "")
    if not key.strip():
        print("::error::SIGNING_KEY is empty")
        return 1
    found = signers(key, environment.get("SIGNING_KEY_PASSWORD", ""))
    if not found:
        print("::error::SIGNING_KEY and SIGNING_KEY_PASSWORD make no valid signature")
        return 1
    if fingerprint not in found:
        print(f"::error::SIGNING_KEY signs as {', '.join(sorted(found))}, not as the recorded {fingerprint}")
        return 1
    print(f"SIGNING_KEY signs as the recorded key {fingerprint}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
