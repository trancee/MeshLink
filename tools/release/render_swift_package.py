#!/usr/bin/env python3
"""Renders meshlink-swift's Package.swift from swift/Package.swift (ADR 0019 decision 7, step 6; ticket 60a).

swift/Package.swift builds against the local XCFramework. The release manifest swaps that binaryTarget's
path for the GitHub Release ZIP's URL and SwiftPM checksum (--url, --checksum); a dry run swaps it for a
local ZIP (--zip) so a consumer can build against the exact archive the release would upload. The
development comment becomes a one-line release note. Standard library only.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

TARGET = re.compile(
    r'(\.binaryTarget\(\n(\s+)name: "MeshLinkKit",\n)\s+path: "[^"]+"\n',
)
COMMENT = re.compile(r"^// Development-only package.*?(?=^let package)", re.MULTILINE | re.DOTALL)
CHECKSUM = re.compile(r"[0-9a-f]{64}")


def render(source: str, version: str, location: str) -> str:
    target, count = TARGET.subn(lambda match: match.group(1) + location.replace("{indent}", match.group(2)), source)
    if count != 1:
        raise ValueError("no local MeshLinkKit binaryTarget(path:) in the source")
    note = f"// MeshLink {version}, rendered from trancee/MeshLink swift/ by its release workflow (ADR 0019).\n"
    return COMMENT.sub(note, target, count=1)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source", type=Path, default=Path(__file__).resolve().parents[2] / "swift/Package.swift")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--url")
    parser.add_argument("--checksum")
    parser.add_argument("--zip", help="a local ZIP path, relative to the rendered manifest (dry run)")
    args = parser.parse_args(argv)

    try:
        if args.zip is not None:
            location = f'{{indent}}path: "{args.zip}"\n'
        else:
            if args.url is None or not args.url.startswith("https://"):
                raise ValueError("url must be https")
            if args.checksum is None or not CHECKSUM.fullmatch(args.checksum):
                raise ValueError("checksum must be 64 lowercase hex digits")
            location = f'{{indent}}url: "{args.url}",\n{{indent}}checksum: "{args.checksum}"\n'
        text = render(args.source.read_text(), args.version, location)
    except ValueError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    args.out.write_text(text)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
