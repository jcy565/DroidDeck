#!/usr/bin/env bash
set -euo pipefail
# Cache only the pinned archive, never a previously extracted source tree.
archive=pa-source-cache/pa.tar.gz
mkdir -p "${archive%/*}"
if [[ -L "$archive" || -L "${archive%/*}" ]]; then
    echo 'Refusing symbolic-link PulseAudio source cache' >&2
    exit 1
fi
work=$(mktemp -d .pa-source.XXXXXXXX)
trap 'rm -rf -- "$work"' EXIT
if [[ ! -f "$archive" ]]; then
    curl -fsSL --retry 5 --retry-all-errors --connect-timeout 20 -o "$work/pa.tar.gz" "$COMPONENT_SOURCE_URL"
    echo "$COMPONENT_SOURCE_SHA256  $work/pa.tar.gz" | sha256sum -c -
    mv -- "$work/pa.tar.gz" "$archive"
fi
# A cache hit is not proof of source authenticity.
echo "$COMPONENT_SOURCE_SHA256  $archive" | sha256sum -c -
if [[ -e pa13 || -L pa13 ]]; then
    echo 'Refusing to merge PulseAudio sources into an existing pa13 directory' >&2
    exit 1
fi
mkdir "$work/pa13"
tar -xzf "$archive" -C "$work/pa13" --strip-components=1
test -f "$work/pa13/src/pulsecore/module.h"
mv -- "$work/pa13" pa13
