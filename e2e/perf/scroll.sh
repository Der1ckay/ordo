#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: scroll.sh <package> <tile> : opens the category, flings 12 times, prints frame stats
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; TILE=$2
U="python3 $(dirname "$0")/ui.py $S"
$A -s $S shell am force-stop $P
$A -s $S shell am start -W -n $P/me.zhanghai.android.files.launcher.HomeAlias >/dev/null; sleep 4
$U tap "$TILE" >/dev/null 2>&1; sleep ${WAIT:-12}
read W H < <($A -s $S shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1 | tr x " ")
$A -s $S shell dumpsys gfxinfo $P reset >/dev/null
for i in $(seq 12); do $A -s $S shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/4)) 120; sleep 1.2; done
$A -s $S shell dumpsys gfxinfo $P | grep -E "Total frames|Janky frames|50th|90th|95th|99th|Slow UI|Slow bitmap|Slow issue draw"
$A -s $S shell dumpsys meminfo $P | grep -E "TOTAL PSS|Graphics|Java Heap|Native Heap" | head -5
