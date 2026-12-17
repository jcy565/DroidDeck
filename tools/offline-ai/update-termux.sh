#!/usr/bin/env bash
set -euo pipefail
umask 077
repo=jcy565/DroidDeck
branch=ai-quality-apk-check
for tool in gh jq cmp aapt apksigner sha256sum awk; do
  command -v "$tool" >/dev/null || { echo 'pkg install gh jq diffutils gawk aapt apksigner coreutils'; exit 1; }
done
gh auth status -h github.com >/dev/null 2>&1 || { echo '먼저 gh auth login을 실행하세요.'; exit 1; }
work=$(mktemp -d "$HOME/.dd-preview.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
cd "$work"
sha=$(gh api "repos/$repo/actions/workflows/build.yml/runs?branch=$branch&event=push&per_page=1" --jq ".workflow_runs[0].head_sha")
[[ $sha =~ ^[a-f0-9]{40}$ ]]
gh api "repos/$repo/compare/$sha...$branch" --jq .status | grep -Ex "ahead|identical" >/dev/null
for workflow in unit-tests.yml ai-native-check.yml ai-model-smoke.yml build.yml; do
  run=$(gh api "repos/$repo/actions/workflows/$workflow/runs?branch=$branch&event=push&head_sha=$sha&per_page=1" --jq '.workflow_runs[0] | select(.conclusion=="success") | .id')
  [[ $run =~ ^[0-9]+$ ]] || { echo "$workflow · 이 커밋의 검증이 끝나지 않았습니다."; exit 1; }
done
gh run download "$run" -R "$repo" -n droiddeck-apk -D .
jq -e --arg sha "$sha" --arg run "$run" '.commit==$sha and .run==$run' build-info.json >/dev/null
gh api "repos/$repo/contents/tools/offline-ai/sign-termux.sh?ref=$sha" --jq .content | base64 -d > verified.sh
cmp verified.sh sign-termux.sh
[[ $(sha256sum verified.sh | cut -d" " -f1) == c1cf2ad66a2c5aa664995528f25bc96d66d4c0b2d64ce3deccc0f842eba2036c ]] || { echo "서명 도구가 변경됐습니다. 검토한 최신 업데이트 도구를 사용하세요."; exit 1; }
bash verified.sh
