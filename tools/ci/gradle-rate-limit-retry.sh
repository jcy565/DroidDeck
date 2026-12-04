#!/usr/bin/env bash
# Retry only the known dependency-server rate-limit failure. Never mask exit codes.
set -euo pipefail
if (( $# == 0 )); then
  echo 'Usage: gradle-rate-limit-retry.sh COMMAND [ARGS...]' >&2
  exit 2
fi
log=$(mktemp)
trap 'rm -f "$log"' EXIT
run_once() {
  local -a statuses
  "$@" 2>&1 | tee "$log" && return 0
  statuses=("${PIPESTATUS[@]}")
  if (( statuses[0] != 0 )); then return "${statuses[0]}"; fi
  return "${statuses[1]}"
}
if run_once "$@"; then
  exit 0
else
  status=$?
fi
# A failure must explicitly report a rate limit from the expected repository.
if grep -Eq 'Could not GET .*https://repo\.maven\.apache\.org/maven2/.*Received status code 429' "$log"; then
  echo 'Maven Central rate limit detected; retrying once after 60 seconds.' >&2
  sleep 60
  run_once "$@"
else
  exit "$status"
fi
