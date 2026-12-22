#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# usage: final.sh <package> <label> : the complete comparison run; logs and the summary final-<label>.txt go to
# $PERF_OUT (default /tmp/ordo-perf). Run it once per build (old, new) on the same device and data.
P=$1; L=$2; H=$(cd "$(dirname "$0")" && pwd); mkdir -p "${PERF_OUT:=/tmp/ordo-perf}"; cd "$PERF_OUT"; O=final-$L.txt; : > $O
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}
med() { sort -n | awk "{a[NR]=\$1} END{printf \"median=%s min=%s max=%s n=%d\", a[int((NR+1)/2)], a[1], a[NR], NR}"; }
for T in Images Documents Audio; do
  WAIT=9 $H/bench.sh $P $T 5 > f-$L-cat-$T.log 2>&1
  echo "category $T ($(grep drawn f-$L-cat-$T.log | grep -o " n=[0-9]*" | tail -1 | tr -d " ")) drawn_ms: $(grep drawn f-$L-cat-$T.log | grep -o "sinceOpen=[0-9]*" | cut -d= -f2 | med)" >> $O
done
for D in Pictures/Salut Pictures/Screenshots DCIM/Camera Documents/real; do
  R=$($H/folderwarm.sh $P /storage/emulated/0/$D 5)
  echo "folder $D ($(echo $R | grep -o "n=[0-9]*" | head -1)) drawn_ms: $(echo $R | grep -o "sinceOpen=[0-9]*" | cut -d= -f2 | med)" >> $O
done
(WAIT=8 $H/delete.sh $P Images "Move to trash" 5; WAIT=8 $H/delete.sh $P Images "Delete permanently" 3) > f-$L-delete.log 2>&1
echo "delete first_update_ms: $(grep -o "first_update_ms=[0-9]*" f-$L-delete.log | cut -d= -f2 | med)" >> $O
echo "delete settled_ms: $(grep -o "settled_ms=[0-9]*" f-$L-delete.log | cut -d= -f2 | med)" >> $O
echo "delete list_updates: $(grep -o "list_updates=[0-9]*" f-$L-delete.log | cut -d= -f2 | med)" >> $O
$H/thumbs.sh $P /storage/emulated/0/DCIM/Big > f-$L-thumbs1.log 2>&1
$H/thumbs.sh $P /storage/emulated/0/DCIM/Big > f-$L-thumbs2.log 2>&1
for i in 1 2; do echo "thumbs 12MP visit$i avg_total_ms: $(grep coil f-$L-thumbs$i.log | tail -n +2 | grep -o "avg_total=[0-9]*" | cut -d= -f2 | med)" >> $O; done
echo "bind avg_us: $(grep -h "bind count" f-$L-thumbs*.log | grep -o "avg_us=[0-9]*" | cut -d= -f2 | med)" >> $O
echo "memory after scrolling 12MP folder: $(tail -1 f-$L-thumbs2.log)" >> $O
cat $O
