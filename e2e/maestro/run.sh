#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# run.sh <serial> [flow.yaml|dir]: Maestro flows against Ordo Dev on a whitelisted test device only.
# ORDO_TEST_SERIALS: space-separated serial prefixes that may be driven (no default: nothing runs without it).
# Maestro installs its driver apps (dev.mobile.maestro*) on the device; they are removed afterwards.
set -uo pipefail
S=$1; F=${2:-$(dirname "$0")}
ok=""; for p in ${ORDO_TEST_SERIALS:-}; do case "$S" in "$p"*) ok=1 ;; esac; done
[ -n "$ok" ] || { echo "REFUSED: $S is not in ORDO_TEST_SERIALS"; exit 2; }
if grep -rhE '^appId:' "$F" | grep -qv 'com.beko2210.ordo.dev$'; then echo "REFUSED: a flow targets another app"; exit 2; fi
MAESTRO=${MAESTRO:-$HOME/.maestro-cli/maestro/bin/maestro}
export MAESTRO_CLI_NO_ANALYTICS=1 MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true
# Write flows only touch this folder; it is rebuilt from fixtures/ before and removed after every run.
E2E=/sdcard/Download/OrdoE2E; FIX=$(dirname "$0")/fixtures
scan() { adb -s "$S" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$E2E/$1" >/dev/null; }
adb -s "$S" shell rm -rf "$E2E"; adb -s "$S" shell mkdir -p "$E2E"
for f in "$FIX"/*; do
  n=$(basename "$f"); adb -s "$S" push -q "$f" "$E2E/$n" >/dev/null
  [ "$(adb -s "$S" shell stat -c %s "$E2E/$n")" = "$(stat -c %s "$f")" ] || { echo "push failed: $n"; exit 3; }
  scan "$n"
done
# The gallery swipe flow needs two pictures in a known timeline; reuse the tiny fixture under another name.
adb -s "$S" push -q "$FIX/e2e-image.png" "$E2E/e2e-image-next.png" >/dev/null
[ "$(adb -s "$S" shell stat -c %s "$E2E/e2e-image-next.png")" = "$(stat -c %s "$FIX/e2e-image.png")" ] || { echo "push failed: e2e-image-next.png"; exit 3; }
scan "e2e-image-next.png"
adb -s "$S" shell cmd statusbar send-disable-flag statusbar-expansion
# takeScreenshot PNGs and debug output of one run land in shots/<YYYYmmdd-HHMM>/.
SHOTS=$(cd "$(dirname "$0")" && pwd)/shots/$(date +%Y%m%d-%H%M); mkdir -p "$SHOTS"
"$MAESTRO" --device "$S" test --test-output-dir="$SHOTS" --debug-output="$SHOTS/debug" --flatten-debug-output "$F"; rc=$?
find "$SHOTS/debug" -path '*/takeScreenshot/*.png' -exec cp {} "$SHOTS/" \; 2>/dev/null
echo "shots: $SHOTS"
if [ "$rc" -ne 0 ] && [ -n "${E2E_ISSUE:-}" ]; then
  last=$(find "$SHOTS" -type f -name '*.png' -printf '%T@ %p\n' | sort -n | tail -1 | cut -d' ' -f2-)
  if [ -n "$last" ]; then
    model=$(adb -s "$S" shell getprop ro.product.model | tr -d '\r'); body=$SHOTS/issue-comment.md
    printf 'Maestro flow failed: `%s`\nDevice: `%s`\nScreenshot on the test machine: `%s`\n' \
      "$(basename "$F")" "$model" "$last" > "$body"
    gh issue comment "$E2E_ISSUE" -R BEKO2210/ordo --body-file "$body"
  fi
fi
adb -s "$S" shell cmd statusbar send-disable-flag none
names=$(adb -s "$S" shell ls "$E2E" 2>/dev/null); adb -s "$S" shell rm -rf "$E2E"
for n in $names; do scan "$n"; done
for p in dev.mobile.maestro dev.mobile.maestro.test; do adb -s "$S" uninstall "$p" >/dev/null 2>&1; done
exit $rc
