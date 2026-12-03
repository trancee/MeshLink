import importlib.util
import io
import os
import shutil
import subprocess
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

MODULE = Path(__file__).resolve().parents[1] / "check_signing_key.py"
spec = importlib.util.spec_from_file_location("check_signing_key", MODULE)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


class SigningKeyTest(unittest.TestCase):
    """Against a throwaway passphrase-protected key, exported the way the SIGNING_KEY secret holds it."""

    @classmethod
    def setUpClass(cls):
        cls.home = Path(tempfile.mkdtemp())
        cls.home.chmod(0o700)
        cls.environment = {**os.environ, "GNUPGHOME": str(cls.home)}
        cls.gpg("--passphrase", "fixture", "--quick-gen-key", "Fixture <fixture@invalid>", "ed25519", "sign", "1d")
        listing = cls.gpg("--with-colons", "--list-secret-keys").stdout
        cls.fingerprint = next(line.split(":")[9] for line in listing.splitlines() if line.startswith("fpr:"))
        cls.key = cls.gpg("--passphrase", "fixture", "--armor", "--export-secret-keys", cls.fingerprint).stdout

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.home, ignore_errors=True)

    @classmethod
    def gpg(cls, *args):
        return subprocess.run(
            ["gpg", "--batch", "--quiet", "--pinentry-mode", "loopback", *args],
            env=cls.environment, capture_output=True, text=True, check=True,
        )

    def run_main(self, key, passphrase, fingerprint):
        out = io.StringIO()
        environment = {"SIGNING_KEY": key, "SIGNING_KEY_PASSWORD": passphrase}
        with redirect_stdout(out):
            code = check.main(["--fingerprint", fingerprint], environment)
        return code, out.getvalue()

    def test_theKeyAndPassphraseSignAsTheRecordedFingerprint(self):
        code, out = self.run_main(self.key, "fixture", self.fingerprint)

        self.assertEqual(0, code, out)
        self.assertIn(self.fingerprint, out)

    def test_aKeyWithAnotherFingerprintFails(self):
        code, out = self.run_main(self.key, "fixture", "0" * 40)

        self.assertEqual(1, code)
        self.assertIn("::error::", out)

    def test_aWrongPassphraseFails(self):
        code, out = self.run_main(self.key, "wrong", self.fingerprint)

        self.assertEqual(1, code)
        self.assertIn("::error::", out)

    def test_aMissingKeyFails(self):
        code, out = self.run_main("", "fixture", self.fingerprint)

        self.assertEqual(1, code)
        self.assertIn("::error::", out)

    def test_theOutputNeverContainsTheKeyOrPassphrase(self):
        _, out = self.run_main(self.key, "fixture", "0" * 40)

        self.assertNotIn("fixture", out.replace("Fixture", ""))
        self.assertNotIn("PRIVATE KEY", out)


if __name__ == "__main__":
    unittest.main()
