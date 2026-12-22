#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# #359: "Paste settings" with "Also export as copies" on N pictures (default 500, mixed 12, 8 and 2 MP, ffmpeg's test
# pattern), started from the file list (select all), as a user would. Records the app's total PSS every 10 s, the
# duration, the recipes and copies written and whether every copy is a whole JPEG. WRITES: /sdcard/Pictures/ordo-batch359
# (removed at the end). usage: N=500 utils/batch-paste-measure.sh <serial>   (debug or dev build; PKG as for e2e)
. "$(dirname "$0")/../e2e/lib.sh" "$@"
N=${N:-500}
DIR=/sdcard/Pictures/ordo-batch359
tmp=$(mktemp -d); trap 'a shell "rm -rf $DIR"; rm -rf "$tmp"; kill $SAMPLER 2>/dev/null' EXIT
# The selection bar's own "More options": each file row has a button of that name too (id menuButton), and the menu key
# opens the activity's menu, not the selection's.
menu() {
    ui texts >/dev/null
    local xy; xy=$(python3 -c '
import re, sys
for n in re.findall(r"<node [^>]*>", open(sys.argv[1]).read()):
    if re.search(r"content-desc=\"(Weitere Optionen|More options)\"", n) and "menuButton" not in n:
        b = list(map(int, re.findall(r"\d+", re.search(r"bounds=\"([^\"]*)\"", n).group(1))))
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2); break' "$DUMP")
    [ -n "$xy" ] && a shell input tap $xy; sleep 0.8
}
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
ff -f lavfi -i "testsrc2=size=4000x3000:rate=1:duration=1" -frames:v 1 -q:v 3 "$tmp/12mp.jpg"
ff -f lavfi -i "testsrc2=size=3264x2448:rate=1:duration=1" -frames:v 1 -q:v 3 "$tmp/8mp.jpg"
ff -f lavfi -i "testsrc2=size=1920x1080:rate=1:duration=1" -frames:v 1 -q:v 3 "$tmp/2mp.jpg"
mkdir "$tmp/set"
for i in $(seq 1 "$N"); do
    case $((i % 5)) in 0) s=12mp ;; 1|2) s=8mp ;; *) s=2mp ;; esac
    cp "$tmp/$s.jpg" "$tmp/set/$(printf 'b%03d' "$i").jpg"
done
printf '{"version":1,"operations":[{"type":"exposure","ev":0.5}]}' > "$tmp/set/b001.jpg.ordo-edit.json"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/set/." "$DIR/" >/dev/null
check_or_abort "the $N pictures are on the device" test "$(a shell "ls $DIR/*.jpg | wc -l" | tr -d '\r ')" = "$N"

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
open_dir "$DIR"
check_or_abort "the folder opens" ui wait b001.jpg 15
# The recipe of b001 onto the clipboard, from the viewer.
ui tap b001.jpg >/dev/null
check_or_abort "the picture opens in the viewer" wait_on viewer.image.ImageViewerActivity 10
sleep 2
# The viewer may hide its bars: one tap on the picture brings them back.
ui has "Weitere Optionen|More options" || { read -r W H < <(screen_size); a shell input tap $((W / 2)) $((H / 2)); sleep 1; }
ui tap "Weitere Optionen|More options" >/dev/null; sleep 0.8
ui tap "Einstellungen kopieren|Copy settings" >/dev/null; sleep 1
check_or_abort "the recipe is on Ordo's clipboard" eventually 6 eval \
    'a shell "run-as $PKG grep -c image_edit_recipe_clipboard shared_prefs/${PKG}_preferences.xml" | grep -q "^[1-9]"'
back 1.5
check_or_abort "back in the folder" ui wait b001.jpg 10
# Paste settings is offered for pictures only: the source recipe leaves the folder before select all (it is on the
# clipboard now).
a shell "rm $DIR/b001.jpg.ordo-edit.json"; sleep 2
# Select all, then paste with copies.
ui longtap b001.jpg >/dev/null; sleep 1
menu; ui tap "Alles auswählen|Select all" >/dev/null; sleep 1
check "all $N pictures are selected" ui has "$N ausgewählt|$N selected"
menu; ui tap "Einstellungen einfügen|Paste settings" >/dev/null
check_or_abort "the paste dialog opens" ui wait "Auch als Kopien exportieren|Also export as copies" 5
ui tap "Auch als Kopien exportieren|Also export as copies" >/dev/null; ui tap button1 >/dev/null
sleep 1; echo "INFO export dialog: $(ui texts | head -12 | tr '\n' ' ')"
ui tap button1 >/dev/null
start=$SECONDS

(while :; do echo "$((SECONDS - start)) $(a shell dumpsys meminfo "$PKG" | awk '/TOTAL PSS:/ {print $3; exit}')"; sleep 10; done) \
    > "$tmp/pss.log" &
SAMPLER=$!
recipes() { a shell "ls $DIR/*.ordo-edit.json 2>/dev/null | wc -l" | tr -d '\r '; }
copies() { a shell "ls $DIR | grep -v -E '^b[0-9]{3}\\.jpg' | grep -v ordo-edit | wc -l" | tr -d '\r '; }
last=-1; same=0
while [ $((SECONDS - start)) -lt 3600 ]; do
    now="$(recipes)/$(copies)"
    [ "$now" = "$last" ] && same=$((same + 1)) || same=0
    last=$now; [ "$(copies)" -ge "$N" ] && break; [ $same -ge 12 ] && break
    sleep 5
done
duration=$((SECONDS - start)); kill $SAMPLER 2>/dev/null
echo "INFO duration ${duration} s; recipes/copies $last"
echo "INFO peak PSS $(sort -k2 -n "$tmp/pss.log" | tail -1 | awk '{print $2}') kB; samples: $(awk '{printf "%s:%s ", $1, $2}' "$tmp/pss.log")"
check "every picture got the recipe" test "$(recipes)" -ge "$N"
check "every picture got an exported copy" test "$(copies)" -ge "$N"
bad=$(a shell "cd $DIR && for f in \$(ls | grep -v -E '^b[0-9]{3}\\.jpg' | grep -v ordo-edit); do h=\$(head -c 2 \"\$f\" | od -An -tx1 | tr -d ' '); t=\$(tail -c 2 \"\$f\" | od -An -tx1 | tr -d ' '); [ \"\$h\$t\" = ffd8ffd9 ] || echo \$f; done" | tr -d '\r' | wc -l)
check "every copy is a whole JPEG (FFD8 … FFD9)" test "$bad" = 0
check "no crash" test "$(crashes)" = 0
finish
