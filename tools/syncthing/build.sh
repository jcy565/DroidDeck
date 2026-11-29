#!/usr/bin/env bash
set -euo pipefail
[[ $# == 1 ]] || { echo "Usage: $0 OUTPUT_DIRECTORY" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
bash "$here/build-reviewed-candidate.sh" "$here/patches" "$work/reviewed"
mkdir -p -- "$1"
install -m755 "$work/reviewed/libsyncthingnative.so" "$1/libsyncthingnative.so"
