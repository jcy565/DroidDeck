import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile

here = Path(__file__).resolve().parent

def build(apk, aapt):
    pin = (here/'ai-build-signer.txt').read_text().strip()
    code = int((here/'version-code').read_text())
    if not re.fullmatch('[0-9a-f]{64}', pin) or not 22 < code <= 2100000000:
        raise ValueError("invalid reservation")
    line = subprocess.check_output([aapt, 'dump', 'badging', apk], text=True).splitlines()[0]
    match = re.match(r"package: name='com\.droiddeck\.launcher\.ai' versionCode='(\d+)' versionName='([^']+)'", line)
    if not match or int(match[1]) != code:
        raise ValueError(line)
    with zipfile.ZipFile(apk) as z:
        if not any(pin.encode() in z.read(n) for n in z.namelist() if re.fullmatch(r'classes\d*\.dex', n)):
            raise ValueError("release pin missing from dex")
    configs = list(Path('app/build/generated').rglob('com/droiddeck/launcher/BuildConfig.java'))
    if not any('release' in p.parts and f'RELEASE_SIGNER = "{pin}"' in p.read_text() for p in configs):
        raise ValueError("release BuildConfig pin mismatch")
    for name in ["sign-termux.sh","ai-build-signer.txt","update-termux.sh"]:
        shutil.copyfile(here/name, apk.parent/name)
    upstream = (here/'upstream-base').read_text().strip()
    if os.getenv('GITHUB_REF_NAME', '').startswith('ai-upstream-'):
        upstream = subprocess.check_output(['git','rev-parse','HEAD^2'],text=True).strip()
    if not re.fullmatch('[a-f0-9]{40}',upstream):
        raise ValueError("invalid upstream SHA")
    info = dict(package='com.droiddeck.launcher.ai', versionCode=code, versionName=match[2],
                commit=subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),
                officialTag=match[2], upstream=upstream, run=os.getenv('GITHUB_RUN_ID'),
                signer=pin, status='awaiting-local-signature', sha256=hashlib.sha256(apk.read_bytes()).hexdigest())
    (apk.parent/'build-info.json').write_text(json.dumps(info,indent=2)+'\n')

if __name__ == '__main__':
    build(Path(sys.argv[1]),sys.argv[2])
