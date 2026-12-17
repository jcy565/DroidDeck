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
