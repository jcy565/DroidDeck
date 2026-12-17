"""Run from repo root on Linux with jq. No Android, GitHub or key access.
Only the temporary storage path and its dependent script hash are substituted.
"""
import tempfile, subprocess, pathlib, json, hashlib, shutil
P = pathlib.Path
def digest(data):
    return hashlib.sha256(data).hexdigest()

src = P('tools/offline-ai')

def main():
    assert digest((src / 'sign-termux.sh').read_bytes()) in (src / 'update-termux.sh').read_text()
    for case in ('ok', 'bad_commit', 'bad_hash', 'bad_signer', 'bad_output', 'bad_tool', 'ci_failure', 'low_space', 'missing_key', 'bad_code'):
        with tempfile.TemporaryDirectory() as td:
            home = P(td)
            parts = home / 'parts'
            parts.mkdir()
            download = home / 'Download'
            download.mkdir()
            pin = (src / 'ai-build-signer.txt').read_text().strip()
            origin = 'a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc'
            sha = '6201a0919fb123273a078615daeaa6e93c82503a'

            def hook(name, body):
                target = home / name
                target.write_text('#!/bin/bash\nset -eu\n' + body)
                target.chmod(0o700)
            hook('gh', """
                case "$*" in
                auth*) exit 0;;
                *compare*) echo ahead;;
                *contents*) base64 "$HOME/source";;
                *head_sha=*) if [[ "$CASE" == ci_failure && "$*" == *unit-tests* ]]; then exit 0; fi; echo 50030772432;;
                api*) echo "$SHA";;
                run*) cp "$HOME"/parts/* .;;
                *) exit 2;;
                esac
            """)
            hook('aapt', 'if [[ "$2" == badging ]]; then echo "package: name=\'com.droiddeck.launcher.ai\' versionCode=\'24\'"; else echo manifest; fi')
            hook('apksigner', """
                if [[ "$1" == sign ]]; then cp input.apk signed.apk; echo signed >> signed.apk; exit; fi
                echo 'Verified using v2 scheme (APK Signature Scheme v2): true'
                echo 'Verified using v3 scheme (APK Signature Scheme v3): true'
                echo 'Number of signers: 1'
                cert="$ORIGIN"
                if [[ "$4" == signed.apk ]]; then cert="$PIN"; [[ "$CASE" != bad_output ]] || cert=wrong; elif [[ "$CASE" == bad_signer ]]; then cert=wrong; fi
                echo "Signer #1 certificate SHA-256 digest: $cert"
            """)
            hook('termux-open', 'test -s "$2" && touch "$HOME/opened"')
            if case == 'low_space':
                hook('df', 'echo "0 0 0 1"')
            if case != 'missing_key':
                (home / 'DroidDeck-AI-release.p12').write_text('fixture')
            original = (src / 'sign-termux.sh').read_text()
            assert '/sdcard/Download' in original
            local = original.replace('/sdcard/Download', str(download))
            (home / 'source').write_text(local)
            (parts / 'sign-termux.sh').write_text(local + ('#' if case == 'bad_tool' else ''))
            (home / 'update').write_text((src / 'update-termux.sh').read_text().replace(digest(original.encode()), digest(local.encode())))
            shutil.copy(src / 'ai-build-signer.txt', parts)
            apk = b'fixture'
            (parts / 'app-release.apk').write_bytes(apk)
            h = digest(apk if case != 'bad_hash' else b'other')
            (parts / 'apk.sha256').write_text(h + '  app-release.apk\n')
            (parts / 'build-info.json').write_text(json.dumps(dict(commit=sha if case != 'bad_commit' else 'x', run='50030772432', versionCode=22 if case == 'bad_code' else 24, signer=pin, sha256=h, package='com.droiddeck.launcher.ai', status='awaiting-local-signature')))
            r = subprocess.run(['bash', home / 'update'], env=dict(HOME=td, PATH=td + ':/usr/bin:/bin', ORIGIN=origin, PIN=pin, SHA=sha, CASE=case), capture_output=True, text=True)
            assert (r.returncode == 0) == (case == 'ok') == (home / 'opened').exists(), (case, r.stdout, r.stderr)
            assert not list(home.glob('.dd-*'))
            if case == 'ok':
                folder = next(download.iterdir())
                assert (folder / 'signed.sha256').read_text().split()[0] == digest((folder / 'DroidDeck-AI.apk').read_bytes())
            else:
                assert not list(download.iterdir())
            print(case, 'PASS')

if __name__ == "__main__":
    main()
