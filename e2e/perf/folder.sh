#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: folder.sh <package> <absolute folder> [runs] : cold-opens the folder, prints ms until the list is drawn
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}; P=$1; D=$2; RUNS=${3:-5}
for i in $(seq $RUNS); do
  $A -s $S shell am force-stop $P; $A -s $S logcat -c
  $A -s $S shell am start -W -a android.intent.action.VIEW -d "file://$D" -t inode/directory -n $P/me.zhanghai.android.files.filelist.FileListActivity >/dev/null
  sleep ${WAIT:-8}
  $A -s $S logcat -d -s OrdoPerf | grep drawn | tail -1 | sed "s/.*OrdoPerf: /run$i /"
done
