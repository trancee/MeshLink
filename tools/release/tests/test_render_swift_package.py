import importlib.util
import io
import tempfile
import unittest
from contextlib import redirect_stderr
from pathlib import Path

MODULE = Path(__file__).resolve().parents[1] / "render_swift_package.py"
spec = importlib.util.spec_from_file_location("render_swift_package", MODULE)
render = importlib.util.module_from_spec(spec)
spec.loader.exec_module(render)

SOURCE = """\
// swift-tools-version: 6.0
import PackageDescription

// Development-only package (ADR 0011 decisions 4 and 5): it builds against the MeshLinkKit XCFramework
// that `./gradlew :meshlink:assembleMeshLinkKitReleaseXCFramework` writes. The release manifest comes
// from the meshlink-swift repository (ADR 0019). Run its tests with swift/test.sh.
let package = Package(
    name: "MeshLink",
    targets: [
        .binaryTarget(
            name: "MeshLinkKit",
            path: "../meshlink/build/XCFrameworks/release/MeshLinkKit.xcframework"
        ),
        .target(name: "MeshLink", dependencies: ["MeshLinkKit"]),
    ]
)
"""

CHECKSUM = "a" * 64
URL = "https://github.com/trancee/MeshLink/releases/download/v0.1.0/MeshLinkKit.xcframework.zip"


class RenderSwiftPackageTest(unittest.TestCase):
    def render(self, *args, source=SOURCE):
        work = Path(tempfile.mkdtemp())
        (work / "Package.swift").write_text(source)
        out = work / "out.swift"
        errors = io.StringIO()
        with redirect_stderr(errors):
            code = render.main(["--source", str(work / "Package.swift"), "--out", str(out), *args])
        return code, (out.read_text() if out.exists() else None), errors.getvalue()

    def test_aReleaseManifestNamesTheZipUrlAndChecksum(self):
        code, text, _ = self.render("--version", "0.1.0", "--url", URL, "--checksum", CHECKSUM)

        self.assertEqual(0, code)
        self.assertIn(
            '        .binaryTarget(\n'
            '            name: "MeshLinkKit",\n'
            f'            url: "{URL}",\n'
            f'            checksum: "{CHECKSUM}"\n'
            '        ),\n',
            text,
        )
        self.assertNotIn("path:", text)

    def test_aReleaseManifestReplacesTheDevelopmentComment(self):
        _, text, _ = self.render("--version", "0.1.0", "--url", URL, "--checksum", CHECKSUM)

        self.assertNotIn("Development-only", text)
        self.assertIn("// MeshLink 0.1.0, rendered from trancee/MeshLink swift/ by its release workflow (ADR 0019).\n", text)
        self.assertTrue(text.startswith("// swift-tools-version: 6.0\n"))

    def test_aDryRunManifestNamesTheLocalZip(self):
        code, text, _ = self.render("--version", "0.1.0", "--zip", "../MeshLinkKit.xcframework.zip")

        self.assertEqual(0, code)
        self.assertIn('            path: "../MeshLinkKit.xcframework.zip"\n', text)

    def test_aChecksumThatIsNotSha256HexFails(self):
        code, text, errors = self.render("--version", "0.1.0", "--url", URL, "--checksum", "abc")

        self.assertEqual(1, code)
        self.assertIsNone(text)
        self.assertIn("checksum must be 64 lowercase hex digits", errors)

    def test_aUrlThatIsNotHttpsFails(self):
        code, _, errors = self.render("--version", "0.1.0", "--url", "http://x/a.zip", "--checksum", CHECKSUM)

        self.assertEqual(1, code)
        self.assertIn("url must be https", errors)

    def test_aSourceWithoutTheLocalBinaryTargetFails(self):
        code, _, errors = self.render(
            "--version", "0.1.0", "--url", URL, "--checksum", CHECKSUM, source=SOURCE.replace("path:", "url:")
        )

        self.assertEqual(1, code)
        self.assertIn("no local MeshLinkKit binaryTarget", errors)


if __name__ == "__main__":
    unittest.main()
