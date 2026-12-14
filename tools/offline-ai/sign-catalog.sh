#!/usr/bin/env bash
# Run locally with the existing AI release keystore. Never commit a private key.
set -euo pipefail
payload="$1"
cert="$2"
key="$3"
out="$4"
python3 - "$payload" <<'PY'
import json, pathlib, re, sys
m=json.loads(pathlib.Path(sys.argv[1]).read_text())
assert m["schema"]==1 and m["revision"]>1 and m["minVersionCode"]>0
assert re.fullmatch(r"[0-9a-f]{64}",m["sha256"])
assert re.fullmatch(r"https://huggingface\.co/[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+/resolve/[0-9a-f]{40}/[A-Za-z0-9_.-]+\.gguf",m["url"])
assert 100_000_000 <= m["size"] <= 4_000_000_000
assert max(m["size"],1024**3) <= m["minRam"] <= 7*1024**3
assert m["template"] in {"chatml","qwen35"}
PY
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
openssl x509 -in "$cert" -outform DER -out "$tmp/cert.der"
openssl dgst -sha256 -sign "$key" -out "$tmp/signature" "$payload"
openssl x509 -in "$cert" -pubkey -noout > "$tmp/pub.pem"
openssl dgst -sha256 -verify "$tmp/pub.pem" -signature "$tmp/signature" "$payload"
python3 - "$payload" "$tmp/cert.der" "$tmp/signature" "$out" <<'PY'
import base64,json,pathlib,sys
p,c,s,o=map(pathlib.Path,sys.argv[1:])
enc=lambda f:base64.b64encode(f.read_bytes()).decode()
o.write_text(json.dumps({"payload":enc(p),"certificate":enc(c),"signature":enc(s)},separators=(",",":"))+"\n")
PY
echo 'Publish only this signed envelope to ai-model-catalog/catalog.json after model review.'
