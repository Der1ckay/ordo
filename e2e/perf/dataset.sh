#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Fills a test device with real files for the list benchmarks. Give it folders of your own files:
#   PHOTOS=<dir of jpg> SHOTS=<dir of png> MUSIC=<dir of mp3/wav> VIDEOS=<dir of mp4> DOCS=<dir of documents> \
#     e2e/perf/dataset.sh
# Every folder is optional. Files are copied flat into DCIM/Camera, Pictures/Screenshots, Music/perf, Movies/perf and
# Documents/real on the device, then indexed. Only for a test device or emulator: it writes several gigabytes.
A=${ADB:-adb}; S=${SERIAL:-emulator-5590}
put() { # <source dir> <device dir> <find expression...>
  local src=$1 dst=$2; shift 2; [ -d "$src" ] || return 0
  local t; t=$(mktemp -d)
  find "$src" -type f \( "$@" \) -size -16M 2>/dev/null | head -${MAX_FILES:-12000} | nl -w5 -nrz |
    while read -r n f; do ln -s "$f" "$t/f$n.${f##*.}"; done
  $A -s $S shell mkdir -p "/sdcard/$dst"
  tar -C "$t" -chf - . | $A -s $S shell "tar -C /sdcard/$dst -xf -"
  rm -rf "$t"
}
put "$PHOTOS" DCIM/Camera -iname "*.jpg" -o -iname "*.jpeg" -o -iname "*.heic"
put "$SHOTS" Pictures/Screenshots -iname "*.png"
put "$MUSIC" Music/perf -iname "*.mp3" -o -iname "*.wav" -o -iname "*.flac"
put "$VIDEOS" Movies/perf -iname "*.mp4"
put "$DOCS" Documents/real -iname "*.md" -o -iname "*.pdf" -o -iname "*.txt" -o -iname "*.json" -o -iname "*.csv" -o -iname "*.html"
$A -s $S shell "content call --uri content://media --method scan_volume --arg external_primary" >/dev/null
for d in DCIM/Camera Pictures/Screenshots Music/perf Movies/perf Documents/real; do
  echo "$d $($A -s $S shell "ls /sdcard/$d 2>/dev/null | wc -l")"
done
echo "MediaStore files: $($A -s $S shell "content query --uri content://media/external/file --projection _id | wc -l")"
