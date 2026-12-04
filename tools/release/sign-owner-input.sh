#!/usr/bin/env bash
# Owner-local signing only. Never upload credentials or install an APK here.
set -euo pipefail
fail() { echo "$*" >&2; exit 1; }
[[ $# == 7 ]] || fail "usage: sign-owner-input.sh UNSIGNED.apk OUTPUT.apk KEYSTORE KEY_ALIAS APPROVED_UNSIGNED_SHA256 APPROVED_SOURCE_APK_SHA256 EXPECTED_CERT_SHA256"
input=$1
output=$2
keystore=$3
alias_name=$4
expected=${5,,}
source_sha=${6,,}
cert=${7,,}
for tool in aapt apksigner zipalign sha256sum python3; do
    command -v "$tool" >/dev/null || fail "Required local tool unavailable: $tool"
done
[[ -f "$input" && -f "$keystore" && ! -e "$output" && ! -L "$output" ]] || fail "Use existing reviewed input, owner key and a new output path."
for digest in "$expected" "$source_sha" "$cert"; do
    [[ "$digest" =~ ^[a-f0-9]{64}$ ]] || fail "Explicit reviewed SHA-256 values are required."
done
for digest in "$expected" "$source_sha"; do
    case "$digest" in
        8c10d68b3a9e9e48b1caab45299ffda436f2cb18a03577f82ff6e959b10889b6|a810b62659f34abb90eb5756c3f18e1ace550c1c45f9314f2e0f613a3d31577d)
            fail "Quarantined APK input is not eligible for owner signing." ;;
    esac
done
case "$cert" in
    a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc|b241ea7d77822d39b89d3227e06f3ecf62adec6cbfd38ad06196787991b5d3f0)
        fail "Independent owner certificate required." ;;
esac
root=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
umask 077
work=$(mktemp -d "$(dirname "$output")/.dd-ai-owner.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
cp -- "$input" "$work/input.apk"
actual=$(sha256sum "$work/input.apk")
[[ "${actual%% *}" == "$expected" ]] || fail "Unsigned input differs from reviewed digest."
if apksigner verify "$work/input.apk" > "$work/input-signature.txt" 2>&1; then
    fail "Expected an unsigned input, not a signed APK."
fi
zipalign -c -p 4 "$work/input.apk"
check_package() {
    aapt dump permissions "$1" > "$2"
    grep -Fxq 'package: com.droiddeck.launcher.ai' "$2" || fail "Unexpected package."
    if grep -Eq 'android[.]permission[.]REQUEST_(INSTALL|DELETE)_PACKAGES' "$2"; then
        fail "Package management permissions prohibited."
    fi
}
check_package "$work/input.apk" "$work/input-permissions.txt"
PYTHONPATH="$root/tools/ci" python3 - "$work/input.apk" <<'PY'
import sys
from prepare_owner_signing_input import inventory, payload
if inventory(sys.argv[1]) != payload(sys.argv[1]):
    raise SystemExit("Input contains JAR signature metadata")
PY
# Android SDK prompts locally for the owner's password. Do not pass it on the command line.
apksigner sign --ks "$keystore" --ks-key-alias "$alias_name" \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --v4-signing-enabled false --out "$work/signed.apk" "$work/input.apk"
apksigner verify --verbose --print-certs "$work/signed.apk" > "$work/output-signature.txt"
python3 "$root/tools/ci/apk_signer_report.py" "$work/output-signature.txt" "$cert"
grep -Fxq 'Verified using v3 scheme (APK Signature Scheme v3): true' "$work/output-signature.txt" || fail "v3 verification required."
check_package "$work/signed.apk" "$work/output-permissions.txt"
cmp "$work/input-permissions.txt" "$work/output-permissions.txt"
zipalign -c -p 4 "$work/signed.apk"
PYTHONPATH="$root/tools/ci" python3 - "$work/input.apk" "$work/signed.apk" <<'PY'
import sys
from prepare_owner_signing_input import inventory, payload
if inventory(sys.argv[1]) != payload(sys.argv[2]):
    raise SystemExit("APK payload changed during signing")
PY
ln -T -- "$work/signed.apk" "$output"
cat "$work/output-signature.txt"
sha256sum "$output"
echo "Signature verified; installation and distribution remain separate approvals."
