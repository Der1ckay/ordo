#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: delete.sh <package> <tile> <button: "Move to trash"|"Delete permanently"> [runs]
# Opens the category once, then deletes the first visible file each run and prints ms from confirm to the shorter list.
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; TILE=$2; BTN=$3; RUNS=${4:-5}
U="python3 $(dirname "$0")/ui.py $S"
$A -s $S shell am force-stop $P
$A -s $S shell am start -W -n $P/me.zhanghai.android.files.launcher.HomeAlias >/dev/null; sleep 4
$U tap "$TILE" >/dev/null 2>&1; sleep ${WAIT:-14}
for i in $(seq $RUNS); do
  $A -s $S shell input swipe 270 280 270 280 900; sleep 1.5
  $U tap Delete >/dev/null 2>&1
  $A -s $S logcat -c
  $U tap "$BTN" >/dev/null 2>&1
  sleep 7
  $A -s $S logcat -d -s OrdoPerf | sed "s/.*OrdoPerf: //" | awk -v r=$i '
    /^delete/ { for(k=1;k<=NF;k++) if($k ~ /^at=/) t0=substr($k,4) }
    /^list/ && t0 != "" { for(k=1;k<=NF;k++){ if($k ~ /^n=/) n=substr($k,3); if($k ~ /^at=/) at=substr($k,4) }
              ev++; if (first=="") first=at-t0; last=at-t0 }
    END { printf "run%s first_update_ms=%s list_updates=%d settled_ms=%s\n", r, first, ev, last }'
done
