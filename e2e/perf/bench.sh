#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: bench.sh <package> <category tile text> [runs]  -> prints OrdoPerf lines for cold opens of a category list
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; TILE=$2; RUNS=${3:-5}
U="python3 $(dirname "$0")/ui.py $S"
for i in $(seq $RUNS); do
  $A -s $S shell am force-stop $P
  $A -s $S logcat -c
  $A -s $S shell am start -W -n $P/me.zhanghai.android.files.launcher.HomeAlias >/dev/null
  sleep 4
  $U tap "$TILE" >/dev/null 2>&1
  sleep ${WAIT:-12}
  $A -s $S logcat -d -s OrdoPerf | grep -E "load |list state=Success|drawn" | sed "s/.*OrdoPerf: /run$i /"
done
