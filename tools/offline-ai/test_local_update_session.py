import importlib.util, pathlib, tempfile, unittest, json, hashlib
from unittest.mock import patch
p=pathlib.Path(__file__).with_name('local-update-session.py')
spec=importlib.util.spec_from_file_location('session',p); m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
class Tests(unittest.TestCase):
    def test_report(self):
        base='Verified using v2 scheme (APK Signature Scheme v2): true\nVerified using v3 scheme (APK Signature Scheme v3): true\nNumber of signers: 1\n'
        for label in ['Signer #1','V3.0 Signer']:
            m.verify_report(base+label+' certificate SHA-256 digest: '+m.PIN,m.PIN)
        for bad in [base+'Signer #1 certificate SHA-256 digest: '+m.CI_PIN,base.replace('signers: 1','signers: 2')+'Signer #1 certificate SHA-256 digest: '+m.PIN,base+'Signer #2 certificate SHA-256 digest: '+m.PIN]:
            with self.assertRaises(RuntimeError):m.verify_report(bad,m.PIN)
    def test_meta(self):
        with tempfile.TemporaryDirectory() as tmp:
            f=pathlib.Path(tmp);a=f/'app-release.apk';a.write_bytes(b'apk');h=hashlib.sha256(b'apk').hexdigest();sha='a'*40
            info=dict(versionCode=24,commit=sha,run='123',package=m.PACKAGE,signer=m.PIN,status='awaiting-local-signature',sha256=h)
            (f/'build-info.json').write_text(json.dumps(info));(f/'apk.sha256').write_text(h+'  app-release.apk\n')
            self.assertEqual(m.metadata(f,sha,123,22),(a,24));self.assertIsNone(m.metadata(f,sha,123,24))
            a.write_bytes(b'wrong');
            with self.assertRaises(RuntimeError):m.metadata(f,sha,123,22)
    def test_candidate(self):
        row=dict(head_sha='a'*40,head_branch=m.BRANCH,event='push',head_repository={'full_name':m.REPO},conclusion='success',id=123)
        with patch.object(m,'api',side_effect=lambda p: {'status':'ahead'} if p.startswith('compare/') else {'workflow_runs':[row]}):self.assertEqual(m.candidate(),('a'*40,123))
        with patch.object(m,'api',return_value={'workflow_runs':[dict(row,conclusion='failure')]}):self.assertIsNone(m.candidate())
        with patch.object(m,'api',return_value={'workflow_runs':[dict(row,head_branch='main')]}):
            with self.assertRaises(RuntimeError):m.candidate()
    def test_install_floor(self):
        with patch.object(m,'run',return_value='package:com.droiddeck.launcher.ai versionCode:24\n'):
            self.assertEqual(m.install_floor(None),24)
        with patch.object(m,'run',return_value=''):
            with self.assertRaises(RuntimeError):m.install_floor(None)
            self.assertEqual(m.install_floor(24),24)
if __name__=='__main__':unittest.main()
