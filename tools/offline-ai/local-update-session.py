#!/usr/bin/env python3
"""Trusted-branch local APK signing; never executes downloaded code."""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

REPO = 'jcy565/DroidDeck'
BRANCH = 'ai-quality-apk-check'
PACKAGE = 'com.droiddeck.launcher.ai'
PIN = 'cd12fbd645159467eb73cac63fee66fcca082cd5c0d2134f6a551bf01888d52a'
CI_PIN = 'a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc'
WORKFLOWS = ('build.yml', 'unit-tests.yml', 'ai-native-check.yml', 'ai-model-smoke.yml')


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def run(*args, **kw):
    return subprocess.run(args, check=True, text=True, stdout=subprocess.PIPE, **kw).stdout


def api(path):
    return json.loads(run('gh', 'api', 'repos/' + REPO + '/' + path))


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def candidate():
    def latest(workflow, sha=None):
        query = f'branch={BRANCH}&event=push&per_page=1'
        if sha:
            query += '&head_sha=' + sha
        rows = api(f'actions/workflows/{workflow}/runs?{query}')['workflow_runs']
        return rows[0] if rows else None

    build = latest(WORKFLOWS[0])
    if not build:
        return None
    sha = build.get('head_sha', '')
    require(re.fullmatch('[a-f0-9]{40}', sha), 'Invalid commit')
    for workflow in WORKFLOWS:
        row = build if workflow == WORKFLOWS[0] else latest(workflow, sha)
        if not row or row.get('conclusion') != 'success':
            return None
        require(row.get('head_sha') == sha and row.get('head_branch') == BRANCH
                and row.get('event') == 'push' and row.get('head_repository', {}).get('full_name') == REPO,
                'Unexpected CI source')
    require(api(f'compare/{sha}...{BRANCH}')['status'] in ('ahead', 'identical'), 'Detached build')
    return sha, int(build['id'])


def package(apk, code):
    info = run('aapt', 'dump', 'badging', str(apk))
    match = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)'", info, re.M)
    require(match and match.group(1) == PACKAGE and int(match.group(2)) == code, 'Wrong APK package/version')
    tree = run('aapt', 'dump', 'xmltree', str(apk), 'AndroidManifest.xml')
    for line in tree.splitlines():
        if any(x in line for x in ('android:authorities', 'android:taskAffinity', 'DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')):
            require(not ('com.droiddeck.launcher.' in line and 'com.droiddeck.launcher.ai.' not in line), 'Official package collision')


def verify_report(report, pin):
    require(re.search(r'Verified using v2 scheme .*: true', report) and re.search(r'Verified using v3 scheme .*: true', report), 'V2/V3 required')
    seen = []
    for line in report.splitlines():
        if line.startswith('Number of signers:'):
            require(line.split()[-1] == '1', 'Multiple signers')
        if re.search(r'[Ss]igner #[0-9]+ certificate', line):
            require('Signer #1 ' in line, 'Multiple signers')
        if 'certificate SHA-256 digest:' in line:
            require(re.match(r'^(Signer #1|V[123](\.[0-9]+)? Signer):? certificate SHA-256 digest:', line), 'Unknown signer format')
            seen.append(re.sub(r'[:\s]', '', line.split('digest:', 1)[1]).lower())
    require(seen and all(x == pin for x in seen), 'Unexpected certificate')


def verify(apk, pin):
    verify_report(run('apksigner', 'verify', '--verbose', '--print-certs', str(apk)), pin)


def metadata(folder, sha, job, floor):
    info = json.loads((folder / 'build-info.json').read_text())
    code = info.get('versionCode')
    require(type(code) is int and 22 < code <= 2100000000, 'Invalid version')
    require(info.get('commit') == sha and str(info.get('run')) == str(job)
            and info.get('package') == PACKAGE and info.get('signer') == PIN
            and info.get('status') == 'awaiting-local-signature', 'Wrong build metadata')
    if code <= floor:
        return None
    apk = folder / 'app-release.apk'
    claimed = (folder / 'apk.sha256').read_text().split()
    require(len(claimed) == 2 and claimed[1] == apk.name and claimed[0] == info.get('sha256')
            and digest(apk) == claimed[0], 'APK checksum mismatch')
    return apk, code


def install_floor(explicit):
    try:
        raw = run('pm', 'list', 'packages', '--show-versioncode', PACKAGE)
        match = re.search(r'^package:' + re.escape(PACKAGE) + r'\s+versionCode:(\d+)\s*$', raw, re.M)
        detected = int(match.group(1)) if match else None
    except (OSError, subprocess.CalledProcessError):
        detected = None
    require(detected is not None or explicit is not None, 'Cannot read installed version; provide --installed-version from Android app info')
    return max(detected or 0, explicit or 0, 22)


def sign_and_offer(apk, code, key, password, folder):
    signed = folder / 'signed.apk'
    run('apksigner', 'sign', '--ks', str(key), '--ks-type', 'PKCS12', '--ks-key-alias', 'droiddeck-ai',
        '--ks-pass', 'stdin', '--key-pass', 'stdin', '--out', str(signed), str(apk), input=password+'\n'+password+'\n')
    package(signed, code)
    verify(signed, PIN)
    downloads = Path('/sdcard/Download')
    require(shutil.disk_usage(downloads).free > signed.stat().st_size + 16777216, 'Download storage full')
    dest = Path(tempfile.mkdtemp(prefix='DroidDeck-AI-', dir=downloads))
    part = dest / 'DroidDeck-AI.apk.part'
    target = dest / 'DroidDeck-AI.apk'
    shutil.copyfile(signed, part)
    require(digest(part) == digest(signed), 'Copy checksum mismatch')
    os.replace(part, target)
    print(f'Verified APK: {target}', flush=True)
    # Installation still needs Android's normal confirmation; never silently install.
    try:
        run('termux-open', '--view', str(target))
    except (OSError, subprocess.CalledProcessError):
        print('Open the verified APK above manually. Existing app unchanged.', flush=True)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--watch', action='store_true', help='Check every 15 minutes for at most eight hours; password stays in this process only')
    p.add_argument('--installed-version', type=int, help='Current installed versionCode, if Android hides it')
    args = p.parse_args()
    os.umask(0o077)
    key = Path.home() / 'DroidDeck-AI-release.p12'
    require(key.is_file(), 'Existing Termux key not found')
    floor = install_floor(args.installed_version)
    password = None
    deadline = time.monotonic() + 8 * 3600
    checked = None
    try:
        while True:
            current = candidate()
            if current and current != checked:
                sha, job = current
                with tempfile.TemporaryDirectory(prefix='.dd-session-', dir=Path.home()) as tmp:
                    folder = Path(tmp)
                    run('gh', 'run', 'download', str(job), '-R', REPO, '-n', 'droiddeck-apk', '-D', tmp)
                    item = metadata(folder, sha, job, floor)
                    if item:
                        apk, code = item
                        package(apk, code)
                        verify(apk, CI_PIN)
                        # Refuse noninteractive password acquisition; never persist or export it.
                        if password is None:
                            with open('/dev/tty', 'w') as tty:
                                password = getpass.getpass('Termux signing password: ', stream=tty)
                            require(password and '\n' not in password and '\r' not in password, 'Invalid password input')
                        sign_and_offer(apk, code, key, password, folder)
                        floor = code  # offered, not proof of installation
                    checked = current
            if not args.watch or time.monotonic() + 900 > deadline:
                break
            print('Waiting for a new verified build (Ctrl-C stops this session).', flush=True)
            time.sleep(900)
    finally:
        password = None


if __name__ == '__main__':
    try:
        main()
    except KeyboardInterrupt:
        print('Session stopped.')
    except (RuntimeError, OSError, subprocess.CalledProcessError, ValueError, KeyError) as exc:
        raise SystemExit(f'Update stopped: {exc}') from None
