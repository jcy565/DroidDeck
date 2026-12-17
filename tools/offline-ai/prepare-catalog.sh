#!/usr/bin/env bash
set -euo pipefail
umask 077
tools=$(cd "$(dirname "$0")" && pwd)
cd "$1"
apk=DroidDeck-AI.apk
sha256sum -c signed.sha256
pin=$(cat "$tools/ai-build-signer.txt")
bash "$tools/sign-termux.sh" --check "$apk" aapt
apksigner verify --verbose --print-certs "$apk" | bash "$tools/sign-termux.sh" --report "$pin"
code=$(aapt dump badging "$apk" | sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p")
name=$(aapt dump badging "$apk" | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p")
sha=$(jq -er '.commit' build-info.json)
[[ $sha =~ ^[0-9a-f]{40}$ && $code =~ ^[0-9]+$ && $code -gt 22 && $code -le 2100000000 ]]
repo=jcy565/DroidDeck
run=$(jq -er .run build-info.json)
[[ $run =~ ^[0-9]+$ ]]
gh api "repos/$repo/actions/runs/$run" | jq -e --arg sha "$sha" '.head_sha==$sha and .head_branch=="ai-quality-apk-check" and .event=="push" and .conclusion=="success" and .path==".github/workflows/build.yml"' >/dev/null
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
gh run download "$run" -R "$repo" -n droiddeck-apk -D "$tmp"
cmp build-info.json "$tmp/build-info.json"
# Pin the actual APK contents to CI, excluding only the JAR signature entries.
python3 - "$tmp/app-release.apk" "$apk" <<'PY'
import sys,zipfile,re,hashlib
def entries(path):
    result={}
    with zipfile.ZipFile(path) as z:
        for e in z.infolist():
            if re.fullmatch(r'META-INF/(MANIFEST\.MF|[^/]+\.(RSA|EC|DSA|SF))',e.filename): continue
            if e.filename in result: raise ValueError('duplicate')
            result[e.filename]=hashlib.sha256(z.read(e)).digest()
    return result
if entries(sys.argv[1])!=entries(sys.argv[2]): raise ValueError('APK content differs from CI')
PY
out=$(mktemp -d "$HOME/dd-catalog.XXXXXXXX")
asset="DroidDeck-AI-$sha.apk"
cp "$apk" "$out/$asset"
jq -ce --arg name "$name" --arg pin "$pin" --argjson code "$code" --arg file "$asset" \
  --arg hash "$(sha256sum "$out/$asset" | cut -d' ' -f1)" --argjson size "$(stat -c %s "$out/$asset")" \
  --arg repo "$repo" --arg notes "${2:?release notes required}" '
  select(.versionCode==$code and .versionName==$name and .signer==$pin and .package=="com.droiddeck.launcher.ai") |
  ("https://github.com/"+$repo+"/releases/") as $base | ("ai-"+.commit) as $tag |
  {schema:1,channel:"preview",sourceRepo:$repo,ciRepo:$repo,sequence:$code,minVersionCode:22,
   preview:{version:$name,versionCode:$code,commit,upstream,officialTag,tag:$tag,title:"DroidDeck AI Preview",summary:$notes,
    url:($base+"tag/"+$tag),publishedAt:(now*1000|floor),apks:{(.package):{packageName:.package,name:$file,
    versionCode:$code,size:$size,sha256:$hash,signerSha256:$pin,url:($base+"download/"+$tag+"/"+$file)}}}}' build-info.json > "$tmp/payload"
java "$tools/SignCatalog.java" "$HOME/DroidDeck-AI-release.p12" "$tmp/payload" "$pin" > "$out/catalog.json"
echo "검토용 Preview · $out"
