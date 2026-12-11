import hashlib
import importlib.util
import io
import json
import os
import shutil
import subprocess
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from urllib.parse import urlsplit

MODULE = Path(__file__).resolve().parents[1] / "verify_release.py"
spec = importlib.util.spec_from_file_location("verify_release", MODULE)
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)

FINGERPRINT = "26FA11DD4729323B4343824A1234567890123456"


class ParserTest(unittest.TestCase):
    def test_moduleFilesListDigestsAndAvailableAtModules(self):
        module = {
            "variants": [
                {"name": "api", "files": [{"url": "a-1.jar", "sha256": "x", "sha1": "y"}]},
                {"name": "sources", "files": [{"url": "a-1-sources.jar", "sha256": "z"}]},
                {"name": "android", "available-at": {"url": "../../a-android/1/a-android-1.module"}},
                {"name": "androidRuntime", "available-at": {"url": "../../a-android/1/a-android-1.module"}},
            ]
        }

        files, linked = verify.module_files(module)

        self.assertEqual({"a-1.jar": {"sha256": "x", "sha1": "y"}, "a-1-sources.jar": {"sha256": "z"}}, files)
        self.assertEqual(["../../a-android/1/a-android-1.module"], linked)

    def test_validSignaturesNameTheSigningAndPrimaryKeys(self):
        status = (
            "[GNUPG:] NEWSIG\n"
            "[GNUPG:] GOODSIG 1234567890123456 MeshLink\n"
            "[GNUPG:] VALIDSIG AAAA 2026-11-29 1 0 4 0 22 10 00 " + FINGERPRINT + "\n"
        )

        self.assertEqual({"AAAA", FINGERPRINT}, verify.valid_signers(status))

    def test_aBadSignatureNamesNoSigner(self):
        self.assertEqual(set(), verify.valid_signers("[GNUPG:] BADSIG 1234567890123456 MeshLink\n"))

    def test_theFingerprintComesFromTheReleaseInfrastructureTable(self):
        text = (
            "| Item | Value |\n|---|---|\n"
            "| Maven Central namespace | `ch.trancee` |\n"
            f"| PGP signing key fingerprint | `{FINGERPRINT}` |\n"
        )

        self.assertEqual(FINGERPRINT, verify.documented_fingerprint(text))

    def test_aTableWithoutAFingerprintRowNamesNone(self):
        self.assertIsNone(verify.documented_fingerprint("| PGP signing key fingerprint | to be created |\n"))

    def test_theCommittedReleaseInfrastructureNamesTheFingerprint(self):
        text = (MODULE.parents[2] / "docs/reference/release-infrastructure.md").read_text()

        self.assertRegex(verify.documented_fingerprint(text) or "", r"^[0-9A-F]{40}$")

    def test_thePublicKeyComesFromTheFirstKeyserverThatHasIt(self):
        asked = []

        def fetch(url):
            asked.append(url)
            return b"KEY" if urlsplit(url).hostname == "keyserver.ubuntu.com" else None

        key = verify.public_key(FINGERPRINT, fetch)

        self.assertEqual(b"KEY", key)
        self.assertEqual([f"https://keyserver.ubuntu.com/pks/lookup?op=get&options=mr&search=0x{FINGERPRINT}"], asked)

    def test_keysOpenpgpOrgIsTheFallback(self):
        asked = []

        def fetch(url):
            asked.append(url)
            return b"KEY" if urlsplit(url).hostname == "keys.openpgp.org" else None

        self.assertEqual(b"KEY", verify.public_key(FINGERPRINT, fetch))
        self.assertEqual(f"https://keys.openpgp.org/vks/v1/by-fingerprint/{FINGERPRINT}", asked[-1])

    def test_noKeyserverHavingTheKeyGivesNone(self):
        self.assertIsNone(verify.public_key(FINGERPRINT, lambda url: None))

    def test_theSwiftBinaryTargetGivesUrlAndChecksum(self):
        text = (
            '        .binaryTarget(\n            name: "MeshLinkKit",\n'
            '            url: "https://example.com/K.zip",\n            checksum: "' + "b" * 64 + '"\n        ),\n'
        )

        self.assertEqual(("https://example.com/K.zip", "b" * 64), verify.swift_binary_target(text))

    def test_theReleaseDigestIsTheNamedAssetsSha256(self):
        release = {"assets": [
            {"name": "other.zip", "digest": "sha256:" + "a" * 64},
            {"name": "MeshLinkKit.xcframework.zip", "digest": "sha256:" + "b" * 64},
        ]}

        self.assertEqual("b" * 64, verify.release_asset_digest(release, "MeshLinkKit.xcframework.zip"))

    def test_aReleaseWithoutTheAssetHasNoDigest(self):
        self.assertIsNone(verify.release_asset_digest({"assets": []}, "MeshLinkKit.xcframework.zip"))

    def test_theConsumerDependsOnTheExactSwiftTag(self):
        manifest = verify.consumer_manifest("https://github.com/trancee/meshlink-swift", "0.1.0")

        self.assertIn('.package(url: "https://github.com/trancee/meshlink-swift", exact: "0.1.0")', manifest)
        self.assertIn('.product(name: "MeshLink", package: "meshlink-swift")', manifest)


class SwiftReleaseTest(unittest.TestCase):
    """--swift with the network and the gh and swift commands replaced."""

    ZIP = b"xcframework"
    URL = "https://github.com/trancee/MeshLink/releases/download/v1.0/MeshLinkKit.xcframework.zip"

    def setUp(self):
        self.checksum = hashlib.sha256(self.ZIP).hexdigest()
        self.manifest_url = self.URL
        self.release_digest = self.checksum
        self.commands = []
        self.failing = set()

    def manifest(self):
        return (f'.binaryTarget(\n    name: "MeshLinkKit",\n    url: "{self.manifest_url}",\n'
                f'    checksum: "{self.checksum}"\n)\n').encode()

    def fetch(self, location):
        files = {
            "https://raw.githubusercontent.com/trancee/meshlink-swift/1.0/Package.swift": self.manifest(),
            self.URL: self.ZIP,
        }
        return files.get(location)

    def command(self, args, cwd=None):
        self.commands.append((args, cwd))
        if args[:2] == ["gh", "api"]:
            body = json.dumps({"assets": [
                {"name": "MeshLinkKit.xcframework.zip", "digest": "sha256:" + self.release_digest}]})
            return subprocess.CompletedProcess(args, 0, body, "")
        return subprocess.CompletedProcess(args, 1 if args[0] in self.failing else 0, "", "failed")

    def run_swift(self):
        out = io.StringIO()
        original = verify.fetch, verify.command
        verify.fetch, verify.command = self.fetch, self.command
        try:
            with tempfile.TemporaryDirectory() as work, redirect_stdout(out):
                errors = verify.swift_release("1.0", Path(work), [])
        finally:
            verify.fetch, verify.command = original
        return errors, out.getvalue()

    def test_aConsistentSwiftReleaseVerifies(self):
        errors, out = self.run_swift()

        self.assertEqual([], errors, out)
        attestations = [args for args, _ in self.commands if args[:3] == ["gh", "attestation", "verify"]]
        self.assertEqual(["--repo", "trancee/MeshLink", "--signer-workflow",
                          "trancee/MeshLink/.github/workflows/release.yml", "--source-ref", "refs/tags/v1.0"],
                         attestations[0][4:])
        self.assertIn(["swift", "package", "resolve"], [args for args, _ in self.commands])

    def test_aManifestPointingElsewhereFails(self):
        self.manifest_url = "https://example.com/MeshLinkKit.xcframework.zip"

        errors, _ = self.run_swift()

        self.assertIn(f"meshlink-swift 1.0 Package.swift names {self.manifest_url}, not {self.URL}", errors)

    def test_aReleaseDigestThatDiffersFails(self):
        self.release_digest = "0" * 64

        errors, _ = self.run_swift()

        self.assertIn("GitHub Release v1.0 MeshLinkKit.xcframework.zip digest does not match Package.swift", errors)

    def test_aMissingAttestationFails(self):
        self.failing = {"gh"}

        errors, _ = self.run_swift()

        self.assertIn("gh attestation verify failed for MeshLinkKit.xcframework.zip: failed", errors)

    def test_aConsumerThatCannotResolveFails(self):
        self.failing = {"swift"}

        errors, _ = self.run_swift()

        self.assertIn("swift package resolve of meshlink-swift 1.0 failed: failed", errors)


@unittest.skipUnless(shutil.which("gpg"), "needs gpg")
class LocalRepositoryTest(unittest.TestCase):
    """End to end against a two-module repository signed with a throwaway key."""

    @classmethod
    def setUpClass(cls):
        cls.home = Path(tempfile.mkdtemp())
        cls.home.chmod(0o700)
        cls.environment = {**os.environ, "GNUPGHOME": str(cls.home)}
        cls.gpg("--quick-gen-key", "Fixture <fixture@invalid>", "ed25519", "sign", "1d")
        listing = cls.gpg("--with-colons", "--list-secret-keys").stdout
        cls.fingerprint = next(line.split(":")[9] for line in listing.splitlines() if line.startswith("fpr:"))
        cls.key = cls.home / "public.asc"
        cls.key.write_text(cls.gpg("--armor", "--export", cls.fingerprint).stdout)

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.home, ignore_errors=True)

    @classmethod
    def gpg(cls, *args):
        return subprocess.run(
            ["gpg", "--batch", "--quiet", "--passphrase", "", "--pinentry-mode", "loopback", *args],
            env=cls.environment, capture_output=True, text=True, check=True,
        )

    def setUp(self):
        self.repository = Path(tempfile.mkdtemp())
        base = self.repository / "ch/trancee/meshlink"
        self.publish(base / "lib/1.0", "lib-1.0", {"lib-1.0.jar": b"common"}, "../../lib-android/1.0/lib-android-1.0.module")
        self.publish(base / "lib-android/1.0", "lib-android-1.0", {"lib-android-1.0.aar": b"android"}, None)

    def publish(self, directory, base, artifacts, available_at):
        directory.mkdir(parents=True)
        files = []
        for name, data in artifacts.items():
            (directory / name).write_bytes(data)
            files.append({"url": name, "sha256": hashlib.sha256(data).hexdigest(), "sha1": hashlib.sha1(data).hexdigest()})
        variants = [{"name": "api", "files": files}]
        if available_at:
            variants.append({"name": "android", "available-at": {"url": available_at}})
        (directory / f"{base}.module").write_text(json.dumps({"formatVersion": "1.1", "variants": variants}))
        (directory / f"{base}.pom").write_text("<project/>")
        for path in list(directory.iterdir()):
            self.gpg("--local-user", self.fingerprint, "--armor", "--detach-sign", "--output", f"{path}.asc", str(path))

    def run_main(self, *extra):
        out = io.StringIO()
        with redirect_stdout(out):
            code = verify.main(
                ["--repo", str(self.repository), "--version", "1.0", "--artifact", "lib",
                 "--fingerprint", self.fingerprint, "--key", str(self.key), *extra]
            )
        return code, out.getvalue()

    def test_aSignedRepositoryVerifies(self):
        code, out = self.run_main()

        self.assertEqual(0, code, out)
        self.assertIn(f"verified 6 files from 2 modules signed by {self.fingerprint}", out)

    def test_aTamperedArtifactFailsItsDigestAndSignature(self):
        (self.repository / "ch/trancee/meshlink/lib-android/1.0/lib-android-1.0.aar").write_bytes(b"evil")

        code, out = self.run_main()

        self.assertEqual(1, code)
        self.assertIn("::error::lib-android/1.0/lib-android-1.0.aar sha256 does not match its .module", out)
        self.assertIn("::error::lib-android/1.0/lib-android-1.0.aar has no valid signature by", out)

    def test_aMissingSignatureFails(self):
        (self.repository / "ch/trancee/meshlink/lib/1.0/lib-1.0.pom.asc").unlink()

        code, out = self.run_main()

        self.assertEqual(1, code)
        self.assertIn("::error::lib/1.0/lib-1.0.pom.asc is missing", out)

    def test_aSignatureByAnotherKeyFails(self):
        code, out = self.run_main("--fingerprint", "0" * 40)

        self.assertEqual(1, code)
        self.assertIn("has no valid signature by " + "0" * 40, out)

    def test_checksumsRequireMatchingSha1Sidecars(self):
        for path in (self.repository / "ch/trancee/meshlink").rglob("*"):
            if path.is_file() and path.suffix != ".asc":
                Path(f"{path}.sha1").write_text(hashlib.sha1(path.read_bytes()).hexdigest() + "\n")
        Path(self.repository / "ch/trancee/meshlink/lib/1.0/lib-1.0.jar.sha1").write_text("0" * 40)

        code, out = self.run_main("--checksums")

        self.assertEqual(1, code)
        self.assertIn("::error::lib/1.0/lib-1.0.jar.sha1 does not match", out)
        self.assertNotIn("lib-1.0.pom.sha1", out)

    def test_aSwiftPackageWhoseZipMatchesItsChecksumVerifies(self):
        archive = self.repository / "K.zip"
        archive.write_bytes(b"zip")
        manifest = self.repository / "Package.swift"
        manifest.write_text(
            f'.binaryTarget(\n    name: "MeshLinkKit",\n    url: "{archive.as_uri()}",\n'
            f'    checksum: "{hashlib.sha256(b"zip").hexdigest()}"\n)\n'
        )

        code, out = self.run_main("--package-swift", str(manifest))

        self.assertEqual(0, code, out)
        self.assertIn("MeshLinkKit ZIP matches its SwiftPM checksum", out)

    def test_aSwiftPackageWhoseZipDiffersFails(self):
        archive = self.repository / "K.zip"
        archive.write_bytes(b"other")
        manifest = self.repository / "Package.swift"
        manifest.write_text(
            f'.binaryTarget(\n    name: "MeshLinkKit",\n    url: "{archive.as_uri()}",\n    checksum: "{"c" * 64}"\n)\n'
        )

        code, out = self.run_main("--package-swift", str(manifest))

        self.assertEqual(1, code)
        self.assertIn("::error::MeshLinkKit ZIP sha256 does not match the Package.swift checksum", out)


if __name__ == "__main__":
    unittest.main()
