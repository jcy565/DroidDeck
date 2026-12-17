#!/usr/bin/env bash
set -euo pipefail
umask 077
# Explicit local release step. No credentials or keystores are uploaded.
[[ ${1:-} == --publish-preview && -n ${2:-} ]] || { echo 'Usage: publish-preview.sh --publish-preview <prepared directory>'; exit 2; }
tools=$(cd "$(dirname "$0")" && pwd)
pin=$(cat "$tools/ai-build-signer.txt")
repo=jcy565/DroidDeck
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$2"
cp catalog.json "$tmp/"
cd "$tmp" || exit 1
verify() {
    for field in payload certificate signature; do jq -er ".$field" "$1" | base64 -d > "$field"; done
    [[ $(sha256sum certificate | cut -d' ' -f1) == "$pin" ]]
    openssl x509 -inform DER -in certificate -noout -pubkey > pub
    openssl dgst -sha256 -verify pub -signature signature payload
}
verify catalog.json
jq -e '.schema==1 and .channel=="preview" and .sequence==.preview.versionCode and .stable==null' payload >/dev/null
code=$(jq -er .sequence payload)
sha=$(jq -er .preview.commit payload)
[[ $sha =~ ^[0-9a-f]{40}$ && $code =~ ^[0-9]+$ ]]
asset=DroidDeck-AI-$sha.apk
cp "$OLDPWD/$asset" "$asset"
hash=$(sha256sum "$asset" | cut -d' ' -f1)
jq -e --arg hash "$hash" --arg pin "$pin" --arg asset "$asset" --argjson size "$(stat -c %s "$asset")" '
  .preview.apks["com.droiddeck.launcher.ai"] | .sha256==$hash and .signerSha256==$pin and .size==$size and .name==$asset' payload >/dev/null
bash "$tools/sign-termux.sh" --check "$asset" aapt
apksigner verify --verbose --print-certs "$asset" | bash "$tools/sign-termux.sh" --report "$pin"
for workflow in build.yml unit-tests.yml ai-native-check.yml ai-model-smoke.yml; do
    gh api "repos/$repo/actions/workflows/$workflow/runs?branch=ai-quality-apk-check&event=push&head_sha=$sha&per_page=1" --jq '.workflow_runs[0].conclusion' | grep -x success
done
gh api --paginate "repos/$repo/releases?per_page=100" --jq '.[].tag_name' > releases
if grep -qx ai-update-catalog releases; then
    gh release download ai-update-catalog -R "$repo" -p catalog.json -O previous.json
    verify previous.json
    jq -e --argjson code "$code" '.sequence < $code and .channel=="preview"' payload >/dev/null
fi
if ! grep -qx "ai-$sha" releases; then
    gh release create "ai-$sha" "$asset" -R "$repo" --target "$sha" --prerelease --title "DroidDeck AI Preview $code" --notes "Local signature verified. Device acceptance pending."
fi
gh release download "ai-$sha" -R "$repo" -p "$asset" -O remote.apk
cmp "$asset" remote.apk
if grep -qx ai-update-catalog releases; then
    gh release upload ai-update-catalog catalog.json --clobber -R "$repo"
else
    gh release create ai-update-catalog catalog.json -R "$repo" --target "$sha" --prerelease --title "AI update catalog" --notes "Signed preview metadata"
fi
