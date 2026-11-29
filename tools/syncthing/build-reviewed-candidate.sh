#!/usr/bin/env bash
set -euo pipefail
[[ $# == 2 ]] || { echo "Usage: $0 PATCH_DIRECTORY_OR_REPORT_ZIP NEW_OUTPUT_DIRECTORY" >&2; exit 2; }
HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$HERE/../.." && pwd)
: "${NDK:?set NDK to the reviewed Android NDK root}"
REPORT="$1"
OUT="$2"
[[ ! -e "$OUT" && ! -L "$OUT" ]] || { echo "Output must not exist" >&2; exit 1; }
FORK="$HERE/syncthing-android"
SRC="$FORK/syncthing/src/github.com/syncthing/syncthing"
LOCK="$ROOT/docs/AI_SYNCTHING_REVIEWED_CANDIDATE.json"
test "$(git -C "$FORK" rev-parse HEAD)" = f8819078e7dec1e8a954eec839febd9f7385294e
grep -E '^Pkg.Revision[[:space:]]*=[[:space:]]*30[.]0[.]16248370$' "$NDK/source.properties"
case "$(uname -s):$(uname -m)" in
  Linux:x86_64) host=linux-x86_64 ;;
  Linux:aarch64|Linux:arm64) host=linux-aarch64 ;;
  Darwin:*) host=darwin-x86_64 ;;
  *) echo "Unsupported Android NDK host" >&2; exit 1 ;;
esac
toolchain="$NDK/toolchains/llvm/prebuilt/$host"
if [[ "$host" == linux-aarch64 && ! -d "$toolchain" ]]; then
  toolchain="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
fi
CC="$toolchain/bin/aarch64-linux-android26-clang"
test -x "$CC"
checksum=(sha256sum)
if ! command -v sha256sum >/dev/null; then checksum=(shasum -a 256); fi
grep -E '^version-name *= *"2[.]1[.]7[.]0"$' "$FORK/gradle/libs.versions.toml"
WORK=$(mktemp -d)
cleanup() {
  local status=$?
  trap - EXIT
  # Go extracts modules into read-only directories. Only make directories in
  # this invocation's private cache writable; do not follow symbolic links.
  if [[ -d "$WORK/go/pkg/mod" ]]; then
    if ! find "$WORK/go/pkg/mod" -type d -exec chmod u+w {} +; then
      echo "Could not prepare private module cache for cleanup" >&2
      if [[ "$status" == 0 ]]; then status=1; fi
    fi
  fi
  if ! rm -rf -- "$WORK"; then
    echo "Could not remove private build directory" >&2
    if [[ "$status" == 0 ]]; then status=1; fi
  fi
  exit "$status"
}
trap cleanup EXIT
python3 "$ROOT/tools/ci/replay_reviewed_syncthing.py" "$SRC" "$REPORT" "$LOCK" "$WORK/source"
export GOTOOLCHAIN=go1.27.4 GOENV=off GOWORK=off GOFLAGS='-buildvcs=false -mod=readonly'
export GOPATH="$WORK/go" GOMODCACHE="$WORK/go/pkg/mod" GOCACHE="$WORK/compile"
export GOSUMDB=sum.golang.org GOPROXY=https://proxy.golang.org GOPRIVATE= GONOSUMDB= GONOPROXY= GOINSECURE=
export CGO_ENABLED=1 EXTRA_LDFLAGS=-checklinkname=0 BUILD_HOST=droiddeck BUILD_USER=reproducible-build
SOURCE_DATE_EPOCH=$(git -C "$SRC" show -s --format=%ct HEAD)
export SOURCE_DATE_EPOCH
(
  cd "$WORK/source"
  test "$(go env GOVERSION)" = "$GOTOOLCHAIN"
  go mod download
  go mod verify
  GOOS=android GOARCH=arm64 go mod graph > "$WORK/graph"
  echo "b7ecfbe7e75dc023973fa82849c7668ea4d09dec0fae185bce74e280c89b2303  $WORK/graph" | "${checksum[@]}" -c -
  GOOS=android GOARCH=arm64 go list -m -json all > "$WORK/modules.jsonstream"
  go run build.go -goos android -goarch arm64 -cc "$CC" -version v2.1.7 -no-upgrade build
  go mod verify
  GOOS=android GOARCH=arm64 go mod graph > "$WORK/graph-after"
  cmp "$WORK/graph" "$WORK/graph-after"
)
python3 - "$WORK/source" "$LOCK" <<'PY'
import hashlib, json, pathlib, sys
root, lock = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
for name, expected in json.loads(lock.read_text())['candidate_sha256'].items():
    with (root / name).open('rb') as stream:
        if hashlib.file_digest(stream, 'sha256').hexdigest() != expected:
            raise SystemExit('Source changed during build: ' + name)
PY
test -s "$WORK/source/syncthing"
echo "371b5ada4ce87d161a306fc147bcaa1bacbc48f8f63b28e42fc364f2228e52f9  $WORK/source/syncthing" | "${checksum[@]}" -c -
go version -m "$WORK/source/syncthing" > "$WORK/metadata.txt"
python3 "$ROOT/tools/ci/verify_syncthing_native_metadata.py" "$WORK/modules.jsonstream" "$WORK/metadata.txt"
mkdir "$OUT"
install -m 644 "$WORK/modules.jsonstream" "$OUT/modules.jsonstream"
install -m 755 "$WORK/source/syncthing" "$OUT/libsyncthingnative.so"
echo "Reviewed Syncthing native digest and linked dependency metadata verified."
