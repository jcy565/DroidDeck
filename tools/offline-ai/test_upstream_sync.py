import yaml, tempfile, os, pathlib, subprocess, shutil
from pathlib import Path
workflow=yaml.safe_load(Path('.github/workflows/ai-upstream-watch.yml').read_text())
script=workflow['jobs']['candidate']['steps'][1]['run']
def run(*args):
 return subprocess.check_output(args,text=True,stderr=subprocess.STDOUT).strip()
def git(*args):return run('git',*args)
orig=Path.cwd()
for case in ['current','clean','conflict','automation']:
 with tempfile.TemporaryDirectory() as t:
  os.chdir(t)
  t=Path(t)
  git('init','-q','-b','main')
  git('config','user.name','Fixture');git('config','user.email','test@example.invalid')
  Path('file').write_text('one\n')
  git('add','file');git('commit','-qm','init')
  base=git('rev-parse','HEAD')
  git('branch','ai-quality-apk-check')
  if case=='automation':
   Path('.github/workflows').mkdir(parents=True)
   Path('.github/workflows/build.yml').write_text('new')
  if case!='current':
   Path('file').write_text('two\n')
   git('add','.');git('commit','-qm','new')
  git('tag','0.9.0001')
  sha=git('rev-parse','HEAD')
  git('clone','-q','--bare','.',str(t/'upstream.git'))
  git('checkout','-q','ai-quality-apk-check')
  Path('tools/offline-ai').mkdir(parents=True)
  Path('tools/offline-ai/upstream-base').write_text(base)
  if case=='conflict':Path('file').write_text('customized\n')
  git('add','tools','file'); git('commit','-qm','ai')
  ai=git('rev-parse','HEAD')
  git('init','-q','--bare',str(t/'origin.git'))
  git('remote','add','origin',str(t/'origin.git'))
  git('push','-q','origin','ai-quality-apk-check')
  git('config','url.'+str(t/'upstream.git')+'.insteadOf','https://github.com/Droid-Deck/DroidDeck.git')
  Path('gh').write_text("""#!/bin/bash
case "$*" in
 *releases/latest*) echo 0.9.0001;;
 *commits/*) echo "$SHA";;
 *runs*) echo 0;;
 *'workflow run'*) echo "$*" >>dispatch;;
 *'auth setup-git'*) exit 0;;
 *) exit 3;;
esac
""")
  Path('gh').chmod(0o700)
  r=subprocess.run(['bash','-c',script],env=dict(os.environ,GITHUB_STEP_SUMMARY=str(t/'summary'),GITHUB_REPOSITORY='jcy565/DroidDeck',SHA=sha,PATH=str(t)+':'+os.environ['PATH']),capture_output=True,text=True)
  assert (r.returncode==0)==(case in ['current','clean']),(case,r.stderr)
  assert git('ls-remote','origin','refs/heads/ai-quality-apk-check').split()[0]==ai
  if case=='clean':
   assert len(Path('dispatch').read_text().splitlines())==4
   assert 'ai-upstream-' in git('ls-remote','origin')
  else:assert not Path('dispatch').exists()
  if case=='conflict':assert 'file' in Path('summary').read_text()
  print(case,'ok')
  os.chdir(orig)
