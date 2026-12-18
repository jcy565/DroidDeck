"""Run the exact pinned upstream-watch shell with temporary Git remotes and a fake dispatch service."""
import hashlib, os, subprocess as sp, sys, tempfile, textwrap
from pathlib import Path

workflow=Path(sys.argv[1]).read_text().rstrip()
assert hashlib.sha256(workflow.encode()).hexdigest() == '64c83259e62b8ec51676ac27d4a8761230787721b1805b05abf10aa2a55befbb'
body=textwrap.dedent(workflow.split('        run: |\n',1)[1])
for mode in ['current','clean','conflict','automation','wrongsha','diverged']:
    with tempfile.TemporaryDirectory() as tmp:
        base=Path(tmp)
        env=dict(PATH=tmp+os.pathsep+os.environ['PATH'],HOME=tmp,GIT_CONFIG_NOSYSTEM='1',
                 GIT_ALLOW_PROTOCOL='file',GITHUB_STEP_SUMMARY=tmp+'/summary',
                 GITHUB_REPOSITORY='fixture/repo',FIXTURE=tmp)
        def git(*args):
            return sp.check_output(['git',*args],cwd=base,env=env,stderr=sp.PIPE,text=True).strip()
        git('config','--global','user.name','Fixture')
        git('config','--global','user.email','fixture@localhost')
        git('init','-b','main','upstream')
        git('init','--bare','origin')
        official=base/'upstream'
        def commit(label):
            git('-C','upstream','add','.')
            git('-C','upstream','commit','-m',label)
            return git('-C','upstream','rev-parse','HEAD')
        (official/'source').write_text('base')
        old=commit('base')
        git('clone','upstream','ai')
        ai=base/'ai'
        git('-C','ai','remote','set-url','origin',str(base/'origin'))
        git('-C','ai','switch','-c','ai-quality-apk-check')
        (ai/'tools/offline-ai').mkdir(parents=True)
        (ai/'tools/offline-ai/upstream-base').write_text(old)
        (ai/'source').write_text('ai')
        git('-C','ai','add','.')
        git('-C','ai','commit','-m','ai')
        original=git('-C','ai','rev-parse','HEAD')
        git('-C','ai','push','origin','HEAD')
        git('config','--global','url.'+str(official)+'.insteadOf','https://github.com/Droid-Deck/DroidDeck.git')
        revision=old
        if mode!='current':
            if mode=='diverged': git('-C','upstream','switch','-c','other')
            target=official/({'conflict':'source','automation':'.github/workflows/test.yml'}.get(mode,'engine'))
            target.parent.mkdir(exist_ok=True,parents=True)
            target.write_text('new')
            revision=commit('next')
        git('-C','upstream','tag','1.2.3')
        env['FIX_SHA']=old if mode=='wrongsha' else revision
        (base/'gh').write_text("""#!/bin/bash
set -eu
case "$1 $2" in
    "api repos/Droid-Deck/DroidDeck/releases/latest") echo 1.2.3 ;;
    "api repos/Droid-Deck/DroidDeck/commits/1.2.3") echo "$FIX_SHA" ;;
    "auth setup-git") : ;;
    "api repos/fixture/repo/actions/workflows/"*) echo 0 ;;
    "workflow run") echo "$3 $5" >>"$FIXTURE/calls" ;;
    *) exit 20 ;;
esac
""")
        (base/'gh').chmod(0o755)
        run=sp.run(['bash','-c',body],cwd=ai,env=env,capture_output=True,text=True)
        assert (run.returncode==0)==(mode in ('current','clean')),(mode,run.stdout,run.stderr)
        branches=git('-C','origin','for-each-ref','--format=%(refname:short)','refs/heads').splitlines()
        assert git('-C','origin','rev-parse','ai-quality-apk-check')==original
        if mode=='clean':
            branch='ai-upstream-'+revision[:12]+'-'+original[:12]
            assert sorted(branches)==sorted(['ai-quality-apk-check',branch])
            assert git('-C','origin','show',branch+':engine')=='new'
            assert git('-C','origin','show',branch+':source')=='ai'
            assert git('-C','origin','show','-s','--format=%P',branch)==original+' '+revision
            assert (base/'calls').read_text().splitlines()==[name+' '+branch for name in
                ('unit-tests.yml','ai-native-check.yml','ai-model-smoke.yml','build.yml')]
        else:
            assert branches==['ai-quality-apk-check'] and not (base/'calls').exists()
        print('WATCH_FIXTURE_OK',mode)
