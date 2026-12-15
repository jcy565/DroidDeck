#!/usr/bin/env bash
set -euo pipefail
umask 077
die() { echo "$*" >&2; exit 1; }
check_package() {
    local id tree
    id=$("$2" dump badging "$1" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
    [[ "$id" == com.droiddeck.launcher.ai ]] || die "AI 독립판이 아닙니다 ($id). 서명을 중단합니다."
    tree=$("$2" dump xmltree "$1" AndroidManifest.xml)
    if grep -E 'android:(authorities|taskAffinity)|DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' <<< "$tree" |
        grep -F 'com.droiddeck.launcher.' | grep -vF 'com.droiddeck.launcher.ai.' >/dev/null; then
        die "공식판과 충돌할 수 있는 매니페스트입니다."
    fi
}
if [[ ${1:-} == --check ]]; then
    check_package "$2" "${3:-aapt}"
    exit 0
fi
cd "$(dirname "$0")"
expected=${1:-}
[[ $expected =~ ^[0-9a-f]{64}$ ]] || die "인증서 SHA-256을 소문자 64자리로 지정하세요."
key="$HOME/DroidDeck-AI-release.p12"
[[ -s "$key" ]] || die "개인 키 저장소를 찾지 못했습니다."
for tool in aapt apksigner sha256sum; do
    command -v "$tool" >/dev/null || die "필요한 도구를 설치하세요. pkg install aapt apksigner coreutils"
done
work=$(mktemp -d "$HOME/.dd-sign.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
read -r hash name < apk.sha256
[[ "$name" == app-release.apk && $hash =~ ^[0-9a-f]{64}$ ]] || die "빌드 정보가 잘못됐습니다."
cp "$name" "$work/input.apk"
cd "$work"
printf '%s  input.apk\n' "$hash" | sha256sum -c -
check_package input.apk aapt
apksigner verify input.apk
echo "개인 키 비밀번호는 Termux에만 입력하세요."
apksigner sign --ks "$key" --ks-type PKCS12 --ks-key-alias droiddeck-ai \
    --out signed.apk input.apk
check_package signed.apk aapt
actual=$(apksigner verify --print-certs signed.apk | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
[[ "$actual" == "$expected" ]] || die "개인 인증서가 일치하지 않습니다."
dest=$(mktemp -d /sdcard/Download/DroidDeck-AI.XXXXXXXX)
cp signed.apk "$dest/DroidDeck-AI.apk.part"
digest=$(sha256sum signed.apk)
printf '%s  %s\n' "${digest%% *}" "$dest/DroidDeck-AI.apk.part" | sha256sum -c -
mv "$dest/DroidDeck-AI.apk.part" "$dest/DroidDeck-AI.apk"
echo "개인 서명 검증 완료 · $dest/DroidDeck-AI.apk"
