"""Probe the same public endpoints as PreviewSource without credentials."""
import base64
import hashlib
import json
import os
from pathlib import Path
import urllib.request
import urllib.parse
import zipfile

repo = 'jcy565/DroidDeck'
branch = 'ai-quality-apk-check'
sha = '78ab6464f2f198e4635b1629901d863654af3fa3'
dest = Path(os.environ['RUNNER_TEMP']) / 'deviceqa'

def api(path):
    with urllib.request.urlopen(f'https://api.github.com/repos/{repo}/{path}', timeout=35) as r:
        data = r.read(524289)
        assert len(data) < 524289
        return json.loads(data)

def run(workflow):
    query = f'branch={branch}&event=push&per_page=1&head_sha={sha}'
    r = api(f'actions/workflows/{workflow}/runs?{query}')['workflow_runs'][0]
    assert r['head_repository']['full_name'] == repo and r['head_branch'] == branch
    assert r['path'] == f'.github/workflows/{workflow}' and r['event'] == 'push'
    assert r['status'] == 'completed' and r['conclusion'] == 'success' and r['head_sha'] == sha
    return r

build = run('build.yml')
for workflow in ('unit-tests.yml','ai-native-check.yml','ai-model-smoke.yml'):
    run(workflow)
assert int(base64.b64decode(api(f'contents/tools/offline-ai/version-code?ref={sha}')['content'])) == 25
assert api(f'compare/{sha}...{branch}?per_page=1')['status'] in ['ahead','identical']
a, = [a for a in api(f"actions/runs/{build['id']}/artifacts")['artifacts']
      if a['name']=='droiddeck-apk' and not a['expired']]
assert a['digest'] == 'sha256:c57a64d46694086b07fb0c27aadee66eae14ab7bc5daac420c466ef0d038b0aa'
print('CI_BINDINGS_OK', a['id'], flush=True)
url = f"https://nightly.link/{repo}/suites/{build['check_suite_id']}/artifacts/{a['id']}"
class Follow(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        u = urllib.parse.urlparse(newurl)
        print('Redirect host',u.hostname,flush=True)
        assert u.scheme=='https' and u.port in [None,443] and not u.username
        assert u.hostname in ['nightly.link','objects.githubusercontent.com','release-assets.githubusercontent.com'] or u.hostname.endswith(('.blob.core.windows.net','.actions.githubusercontent.com'))
        return super().redirect_request(req, fp, code, msg, headers, newurl)
with urllib.request.build_opener(Follow).open(url,timeout=45) as stream:
    payload = stream.read(a['size_in_bytes']+1)
assert len(payload)==a['size_in_bytes'],(len(payload),a['size_in_bytes'])
assert 'sha256:'+hashlib.sha256(payload).hexdigest()==a['digest']
(dest/'preview.zip').write_bytes(payload)
with zipfile.ZipFile(dest/'preview.zip') as z:
    info = json.loads(z.read('build-info.json'))
    data = z.read('app-release.apk')
    assert info['commit']==sha and info['versionCode']==25 and info['run']==str(build['id'])
    assert hashlib.sha256(data).hexdigest()==info['sha256']
    (dest/'real.apk').write_bytes(data)
print('REAL_DOWNLOAD_OK')
