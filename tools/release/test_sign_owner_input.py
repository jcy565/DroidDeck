"""Mocked host checks for owner signing; no real keys or SDK required."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile

SCRIPT = Path(__file__).with_name("sign-owner-input.sh")
CERT = "1" * 64
SOURCE = "2" * 64

class OwnerSigningTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.src = self.root / "input.apk"
        self.out = self.root / "output.apk"
        self.key = self.root / "placeholder"
        self.key.write_text("not a private key")
        with zipfile.ZipFile(self.src, "w") as z:
            z.writestr("AndroidManifest.xml", b"manifest")
            z.writestr("classes.dex", b"code")
        self.sha = hashlib.sha256(self.src.read_bytes()).hexdigest()
        self.tool("zipalign", "#!/bin/sh\nexit 0\n")
        self.tool("aapt", """#!/bin/sh
echo 'package: com.droiddeck.launcher.ai'
if [ "$MODE" = permission ]; then echo 'android.permission.REQUEST_INSTALL_PACKAGES'; fi
""")
        self.tool("apksigner", """#!/usr/bin/env python3
import os, sys, shutil, zipfile
from pathlib import Path
a=sys.argv[1:]
mode=os.environ["MODE"]
if a[0]=="verify":
    if Path(a[-1]).name=="input.apk":
        sys.exit(0 if mode=="signed_input" else 1)
    print("Verified using v2 scheme (APK Signature Scheme v2): true")
    print("Verified using v3 scheme (APK Signature Scheme v3): "+str(mode!="bad_v3").lower())
    print("Signer #1 certificate SHA-256 digest: "+("3"*64 if mode=="wrong_cert" else "1"*64))
else:
    target=a[a.index("--out")+1]
    shutil.copyfile(a[-1],target)
    if mode=="modified":
        with zipfile.ZipFile(target,"a") as z: z.writestr("extra.dex",b"new code")
    if mode=="sign_failure": sys.exit(1)
""")

    def tool(self,name,contents):
        path=self.root/name
        path.write_text(contents)
        path.chmod(0o700)

    def invoke(self,mode="ok",digest=None,source=SOURCE,cert=CERT):
        return subprocess.run(["bash",str(SCRIPT),str(self.src),str(self.out),str(self.key),
                               "ai",self.sha if digest is None else digest,source,cert],
                              env=dict(os.environ,PATH=str(self.root)+":"+os.environ["PATH"],MODE=mode),
                              capture_output=True,text=True)

    def test_success(self):
        result=self.invoke()
        self.assertEqual(result.returncode,0,result.stderr)
        self.assertEqual(self.src.read_bytes(),self.out.read_bytes())

    def test_fail_closed(self):
        for mode in ["signed_input","permission","wrong_cert","bad_v3","modified","sign_failure"]:
            with self.subTest(mode=mode):
                self.assertNotEqual(self.invoke(mode).returncode,0)
                self.assertFalse(self.out.exists())
                self.assertFalse(list(self.root.glob(".dd-ai-owner.*")))

    def test_digests_and_quarantine(self):
        for kwargs in [
            {"digest":"0"*64},
            {"source":"8c10d68b3a9e9e48b1caab45299ffda436f2cb18a03577f82ff6e959b10889b6"},
            {"cert":"a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc"},
        ]:
            with self.subTest(kwargs=kwargs):
                self.assertNotEqual(self.invoke(**kwargs).returncode,0)
                self.assertFalse(self.out.exists())

    def test_existing_output(self):
        self.out.write_bytes(b"existing")
        self.assertNotEqual(self.invoke().returncode,0)
        self.assertEqual(self.out.read_bytes(),b"existing")

if __name__=="__main__":
    unittest.main()
