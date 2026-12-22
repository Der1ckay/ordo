#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: folderwarm.sh <package> <folder> [runs] : opens the folder in the already running app, ms until drawn
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; D=$2; RUNS=${3:-5}
$A -s $S shell am start -W -n $P/me.zhanghai.android.files.launcher.HomeAlias >/dev/null; sleep 5
for i in $(seq $RUNS); do
  $A -s $S logcat -c
  $A -s $S shell am start -W -a android.intent.action.VIEW -d "file://$D" -t inode/directory -n $P/me.zhanghai.android.files.filelist.FileListActivity >/dev/null
  sleep 5
  $A -s $S logcat -d -s OrdoPerf | grep drawn | tail -1 | grep -o "n=[0-9]* sinceOpen=[0-9]*" | tr "\n" ";"
  $A -s $S shell input keyevent BACK; sleep 1
done; echo
