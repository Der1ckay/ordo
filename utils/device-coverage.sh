#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# device-coverage.sh <serial> [flow.yaml|dir] [-- command...]: line coverage of what runs on the device, merged with the
# JVM unit tests. Run from the repo root on the machine that built and installed the APK, because the report needs
# that build's class files. Prerequisite: Ordo Dev (com.beko2210.ordo.dev) built with
#   ./gradlew :app:assembleDebug -PdeviceCoverage
# and installed. Without a flow, the Maestro flows in e2e/maestro run; after "--" any command runs instead (an e2e
# script, a monkey run, ...), with $S set to the serial. ORDO_TEST_SERIALS gates the device as in e2e/maestro/run.sh.
# GRADLE overrides the Gradle command (default ./gradlew).
set -uo pipefail
S=$1; shift; F=e2e/maestro; [ $# -gt 0 ] && [ "$1" != -- ] && { F=$1; shift; }
PKG=com.beko2210.ordo.dev; OUT=app/build/outputs/device-coverage
ok=""; for p in ${ORDO_TEST_SERIALS:-}; do case "$S" in "$p"*) ok=1 ;; esac; done
[ -n "$ok" ] || { echo "REFUSED: $S is not in ORDO_TEST_SERIALS"; exit 2; }
[ -d app/build ] || { echo "run from the repo root of the build that installed the APK"; exit 2; }

# Reset: a fresh process and no data from earlier runs.
adb -s "$S" shell am force-stop $PKG
adb -s "$S" shell run-as $PKG rm -rf files/coverage || exit 2
if [ "${1:-}" = -- ]; then shift; S=$S "$@"; else e2e/maestro/run.sh "$S" "$F"; fi; rc=$?
sleep 2 # CoverageDumpProvider writes every second

rm -rf "$OUT"; mkdir -p "$OUT"
for f in $(adb -s "$S" shell run-as $PKG ls files/coverage | grep '\.ec$'); do
  adb -s "$S" exec-out run-as $PKG cat "files/coverage/$f" > "$OUT/$f"
done
ls "$OUT"/*.ec >/dev/null 2>&1 || { echo "no coverage data: is the installed APK a -PdeviceCoverage build?"; exit 3; }
echo "device data: $(ls "$OUT" | wc -l) process run(s)"
${GRADLE:-./gradlew} -q :app:koverXmlReportDebug :app:deviceCoverageReport -PdeviceCoverage || exit 4
python3 utils/coverage-merge.py app/build/reports/kover/debug/report.xml app/build/reports/device-coverage/report.xml \
  app/build/reports/merged-coverage/report.xml
echo "flows exit code: $rc"
exit $rc
