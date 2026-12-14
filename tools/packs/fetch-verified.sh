#!/usr/bin/env bash
set -euo pipefail
url=${1:?URL required}
expected=${2:?SHA-256 required}
destination=${3:?destination required}
[[ "$expected" =~ ^[a-f0-9]{64}$ ]] || { echo 'Invalid download SHA-256' >&2; exit 1; }
cache=${DROIDDECK_PACK_CACHE:-"$HOME/.cache/droiddeck-pack-inputs"}
mkdir -p "$cache" "$(dirname "$destination")"
kept="$cache/$expected"
verify() {
    if command -v sha256sum >/dev/null; then
        echo "$expected  $1" | sha256sum -c - >/dev/null 2>&1
    else
        echo "$expected  $1" | shasum -a 256 -c - >/dev/null 2>&1
    fi
}
if [ -f "$kept" ] && verify "$kept"; then
    echo "Verified pack input cache hit: $expected"
else
    part=$(mktemp "$cache/$expected.part.XXXXXX")
    trap 'rm -f "$part"' EXIT
    urls=("$url")
    case "$url" in
        https://repo.maven.apache.org/maven2/*|https://repo1.maven.org/maven2/*)
            artifact=${url#*/maven2/}
            urls+=("https://maven-central.storage-download.googleapis.com/maven2/$artifact"
                   "https://repo1.maven.org/maven2/$artifact")
            ;;
    esac
    downloaded=false
    for candidate in "${urls[@]}"; do
        # All mirrors must return exactly the original SHA-pinned bytes.
        echo "Fetching pinned pack input: ${candidate%%\?*}" >&2
        if curl -fsSL --proto '=https' --proto-redir '=https' --retry 2 --retry-all-errors \
            --connect-timeout 15 --max-time 180 --retry-max-time 240 -o "$part" "$candidate"; then
            verify "$part" || { echo "Checksum mismatch for $candidate" >&2; exit 1; }
            downloaded=true
            break
        fi
    done
    [ "$downloaded" = true ] || { echo "All pinned download sources failed" >&2; exit 1; }
    if [ -d "$kept" ]; then
        rm -rf -- "$kept"
    fi
    mv -f "$part" "$kept"
    echo "Downloaded and verified pack input: $expected"
fi
cp "$kept" "$destination"
verify "$destination" || { echo 'Copied pack input checksum mismatch' >&2; exit 1; }
