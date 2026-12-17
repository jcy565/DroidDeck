#!/usr/bin/env bash
set -euo pipefail
umask 077
die() { echo "$*" >&2; exit 1; }
check_package() {
    local id tree
    id=$("$2" dump badging "$1" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
    [[ "$id" == com.droiddeck.launcher.ai ]] || die "AI 독립판이 아닙니다 ($id). 서명을 중단합니다."
    if [[ -n ${code:-} ]]; then
        "$2" dump badging "$1" | grep -F "versionCode='$code'" >/dev/null || die "버전 불일치"
    fi
    tree=$("$2" dump xmltree "$1" AndroidManifest.xml)
    if grep -E 'android:(authorities|taskAffinity)|DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' <<< "$tree" |
        grep -F 'com.droiddeck.launcher.' | grep -vF 'com.droiddeck.launcher.ai.' >/dev/null; then
        die "공식판과 충돌할 수 있는 매니페스트입니다."
    fi
}
verify_report() {
    awk -v pin="$1" '
    /Verified using v2 scheme .*: true/ {v2=1}
    /Verified using v3 scheme .*: true/ {v3=1}
    /^Number of signers:/ && $NF != 1 {bad=1}
    /[Ss]igner #[0-9]+ certificate/ && !/Signer #1 / {bad=1}
    /certificate SHA-256 digest:/ {
        if (!/^(Signer #1|V[123](\.[0-9]+)? Signer):? certificate SHA-256 digest:/) bad=1
        sub(/^.*digest:[[:space:]]*/, "")
        gsub(/[:[:space:]]/, "")
        if (length != 64 || tolower($0) != pin || /[^a-fA-F0-9]/) bad=1
        seen=1
    }
    END {exit !(v2 && v3 && seen && !bad)}'
}
if [[ ${1:-} == --report ]]; then verify_report "$2"; exit; fi
if [[ ${1:-} == --check ]]; then
    check_package "$2" "${3:-aapt}"
    exit 0
fi
cd "$(dirname "$0")"
expected=$(cat ai-build-signer.txt)
[[ $(sha256sum ai-build-signer.txt | cut -d' ' -f1) == 7ff71df3afc9bd2d0d28f3ddba6bfadb57d40cc7104e17e9dd467aad0d06ad96 ]] || die "인증서 핀 오류"
command -v jq >/dev/null || die "pkg install jq"
code=$(jq -er '.versionCode | select(. > 22 and . <= 2100000000)' build-info.json)
[[ $code =~ ^[0-9]+$ ]] || die "버전 오류"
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
jq -e --arg pin "$expected" --arg hash "$hash" '.signer==$pin and .sha256==$hash and .package=="com.droiddeck.launcher.ai" and .status=="awaiting-local-signature"' build-info.json >/dev/null
cp build-info.json "$work/"
cp "$name" "$work/input.apk"
cd "$work"
printf '%s  input.apk\n' "$hash" | sha256sum -c -
check_package input.apk aapt
input_report=$(apksigner verify --verbose --print-certs input.apk) || die "CI 서명 검증 실패"
verify_report a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc <<<"$input_report" || die "신뢰한 CI 인증서와 다릅니다."
[[ -d /sdcard/Download && -w /sdcard/Download ]] || die "termux-setup-storage로 다운로드 폴더 쓰기를 허용하세요."
available=$(df -Pk /sdcard/Download | awk 'END { print $4 }')
size=$(stat -c %s input.apk)
[[ $available =~ ^[0-9]+$ && $((available * 1024)) -gt $((2 * size + 16777216)) ]] || die "서명 및 복사 공간 부족"
echo "개인 키 비밀번호는 Termux에만 입력하세요."
apksigner sign --ks "$key" --ks-type PKCS12 --ks-key-alias droiddeck-ai \
    --out signed.apk input.apk
check_package signed.apk aapt
report=$(apksigner verify --verbose --print-certs signed.apk) || die "APK 검증 실패"
verify_report "$expected" <<<"$report" || die "개인 인증서 또는 서명 방식 불일치"
dest=$(mktemp -d /sdcard/Download/DroidDeck-AI.XXXXXXXX)
cp signed.apk "$dest/DroidDeck-AI.apk.part"
digest=$(sha256sum signed.apk)
printf '%s  %s\n' "${digest%% *}" "$dest/DroidDeck-AI.apk.part" | sha256sum -c -
mv "$dest/DroidDeck-AI.apk.part" "$dest/DroidDeck-AI.apk"
(cd "$dest" && printf '%s  DroidDeck-AI.apk\n' "${digest%% *}" | sha256sum -c -)
echo "개인 서명 검증 완료 · $dest/DroidDeck-AI.apk"
printf '%s  DroidDeck-AI.apk\n' "${digest%% *}" > "$dest/signed.sha256"
cp build-info.json "$dest/"
echo "설치 화면에서 업데이트를 승인하세요. 취소하거나 권한이 없으면 기존 앱이 유지됩니다."
termux-open --view "$dest/DroidDeck-AI.apk" || die "설치 화면을 열 수 없습니다. 위 폴더에서 APK를 열어 주세요."
