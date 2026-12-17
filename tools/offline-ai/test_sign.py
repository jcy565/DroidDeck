from pathlib import Path
import subprocess
import unittest

here = Path(__file__).parent
pin = (here/'ai-build-signer.txt').read_text().strip()

class Signature(unittest.TestCase):
    def accepts(self, lines):
        report = 'Verified using v2 scheme (x): true\nVerified using v3 scheme (x): true\n'+lines
        return subprocess.run(['bash',here/'sign-termux.sh','--report',pin],input=report,text=True).returncode == 0

    def test_invalid_signature_report(self):
        self.assertFalse(self.accepts("Signer #1 certificate SHA-256 digest: "+pin+"\nNumber of signers: 3"))

    def test_variants(self):
        classic = 'Signer #1 certificate SHA-256 digest: '+pin
        modern = 'V3.0 Signer: certificate SHA-256 digest: '+pin.upper()
        for r in [classic, modern, classic+'\n'+modern]:
            self.assertTrue(self.accepts(r))
        for r in ['',classic[:-1],classic.replace(pin,'0'*64),classic+'\nNumber of signers: 2',
                  classic+'\n'+modern.replace(pin.upper(),'B'*64),classic+'\nSigner #2 certificate SHA-256 digest: '+pin]:
            self.assertFalse(self.accepts(r))

class FailClosed(unittest.TestCase):
    def test_tampered_archive_never_reaches_signer(self):
        import hashlib, json, os, shutil, tempfile
        with tempfile.TemporaryDirectory() as tmp:
            work = Path(tmp)
            for f in ['sign-termux.sh','ai-build-signer.txt']:
                shutil.copy(here/f,work/f)
            for f in ['apksigner','aapt']:
                (work/f).write_text('#!/bin/sh\ntouch "$HOME/called"; exit 1\n')
                (work/f).chmod(0o700)
            (work/'DroidDeck-AI-release.p12').write_bytes(b'not a key')
            digest=hashlib.sha256(b'clean').hexdigest()
            (work/'app-release.apk').write_bytes(b'modified')
            (work/'apk.sha256').write_text(digest+'  app-release.apk\n')
            for code in [22,23,2100000001]:
                (work/'build-info.json').write_text(json.dumps(dict(
                    versionCode=code,sha256=digest,package='com.droiddeck.launcher.ai',
                    status='awaiting-local-signature',signer=pin)))
                result=subprocess.run(['bash',work/'sign-termux.sh'],capture_output=True,
                    env=dict(os.environ,HOME=tmp,PATH=tmp+':'+os.environ['PATH']))
                self.assertNotEqual(0,result.returncode)
                self.assertFalse((work/'called').exists())
                if code==23: self.assertIn(b'input.apk',result.stdout)
            (work/'ai-build-signer.txt').write_text('\n')
            self.assertNotEqual(0,subprocess.run(['bash',work/'sign-termux.sh'],capture_output=True).returncode)

    def test_official_package(self):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            aapt=Path(tmp)/'aapt'
            aapt.write_text("""#!/bin/sh
echo "package: name='com.droiddeck.launcher' versionCode='23'"
""")
            aapt.chmod(0o700)
            self.assertNotEqual(subprocess.run(['bash',here/'sign-termux.sh','--check','fake',aapt],
                                               capture_output=True).returncode,0)
