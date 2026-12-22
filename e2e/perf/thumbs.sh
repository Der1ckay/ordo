#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: thumbs.sh <package> <folder> : opens the folder, scrolls 8 screens, prints thumbnail and bind timings
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; D=$2
$A -s $S shell am force-stop $P
$A -s $S shell am start -W -n $P/me.zhanghai.android.files.launcher.HomeAlias >/dev/null; sleep 5
$A -s $S logcat -c
$A -s $S shell am start -W -a android.intent.action.VIEW -d "file://$D" -t inode/directory -n $P/me.zhanghai.android.files.filelist.FileListActivity >/dev/null
sleep 6
for i in $(seq 8); do $A -s $S shell input swipe 880 1700 880 500 200; sleep 2.5; done
$A -s $S logcat -d -s OrdoPerf | grep -E "coil|bind" | sed "s/.*OrdoPerf: //"
$A -s $S shell dumpsys meminfo $P | grep -E "TOTAL PSS|Java Heap|Native Heap:|Graphics" | tr -s " " | tr "\n" ";"; echo
