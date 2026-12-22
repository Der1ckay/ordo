#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: needs=shots timeout=1200
# Video player buttons, WRITES: creates /storage/emulated/0/ordo-e2e-vcontrols with two 40-s clips made by ffmpeg on the
# host (01-a.mp4, 02-b.mp4; counter and tone in them) and removes it again. From the speed sheet each of the six speeds is
# chosen and the media session must report exactly that speed while the clip plays (0.5, 0.75, 1, 1.25, 1.5, 2); the
# sheet is left at 1x. The picture-format button changes what the paused frame looks like (Fit, Fill, Stretch differ from each
# other) and its third press is Fit again. The repeat button walks Stop -> Repeat this video -> Play next automatically ->
# Stop (read from the app's preferences on a debug build); the setting is put back. The jump buttons move the paused
# position forward and back by the configured seconds; Next opens the second clip and Previous the first. Media volume stays 0.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-vcontrols
PREFS="shared_prefs/${PKG}_preferences.xml"
tmp=$(mktemp -d)
command -v ffmpeg >/dev/null || { echo "SKIP video controls (no ffmpeg on the host)"; rm -rf "$tmp"; exit 0; }
END_BEFORE=$(a shell "run-as $PKG grep -o 'key_video_end\">[A-Z]*' $PREFS 2>/dev/null" | tr -d '\r' | sed 's/.*>//')
cleanup() {
    a shell am force-stop "$PKG"
    if is_debuggable && [ -n "${END_BEFORE:-}" ]; then
        a shell "run-as $PKG sed -i 's|key_video_end\">[A-Z]*|key_video_end\">$END_BEFORE|' $PREFS" >/dev/null 2>&1
    fi
    a shell "rm -rf $DIR"; rm -rf "$tmp"
}
trap cleanup EXIT

# Horizontal white lines over the test pattern: its bars are vertical, so on a landscape phone (A15, 19.5:9) Fill and
# Stretch, which scale the width alike and differ only in height, looked the same in the middle (difference 0.8 < 1.5).
for n in 01-a 02-b; do
    ffmpeg -v error -f lavfi -i "testsrc=size=1280x720:rate=30:duration=40" -f lavfi -i "sine=frequency=440:duration=40" \
        -vf "drawgrid=w=iw:h=ih/8:t=6:c=white" -c:v libx264 -preset veryfast -g 30 -pix_fmt yuv420p -c:a aac -shortest "$tmp/$n.mp4" || echo "FAIL ffmpeg could not make $n.mp4"
done
a shell "rm -rf $DIR; mkdir -p $DIR"
for n in 01-a 02-b; do push_checked "$tmp/$n.mp4" "$DIR/$n.mp4" || { echo "ABORT: push failed"; exit 3; }; done

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
session() { a shell dumpsys media_session | grep -A25 "package=$PKG"; }
pos() { session | grep -oE '[{ ]position=[0-9]+' | head -1 | cut -d= -f2; }
speed() { session | grep -m1 -oE 'speed=[0-9.]+' | cut -d= -f2; }
playing() { session | grep -q 'state=PLAYING'; }
near() { awk -v a="${1:-x}" -v b="$2" 'BEGIN { exit !(a != "x" && a - b < 0.01 && b - a < 0.01) }'; }
controls() { ui has playPause || { read -r W H < <(screen_size); a shell input tap $((W / 2)) $((H / 2)); sleep 1; }; }

a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
guard
check_or_abort "the folder lists the first clip" ui wait 01-a.mp4 10
ui tap 01-a.mp4 >/dev/null
check_or_abort "a tap opens the player" wait_on viewer.video.VideoPlayerActivity 8
guard
for i in $(seq 1 16); do playing && break; sleep 0.5; done
check_or_abort "the clip plays" playing
media_key PAUSE 1.5
controls

# Speeds, from the sheet. A pick closes the sheet, so it is opened once per speed; the clip plays only to read the speed
# (a paused session reports 0), then is paused again so the controls stay up. 1x comes last: while the sheet's picture
# shows the current speed, a label that equals it is found there first.
for pair in "1,5×|1.5×=1.5" "2×=2" "0,5×|0.5×=0.5" "0,75×|0.75×=0.75" "1,25×|1.25×=1.25" "1×=1"; do
    label=${pair%=*}; want=${pair##*=}
    controls; ui tap speed >/dev/null
    check_or_abort "the speed button opens the speed sheet" ui wait "Wiedergabetempo|Playback speed" 5
    ui tap "$label" >/dev/null
    media_key PLAY 3; sleep 1
    check "the speed ${label%%|*} reaches the session as $want" eventually 4 eval "near \"\$(speed)\" $want"
    media_key PAUSE 1.5
done
controls

# Picture format: three presses, three looks, the third is the first again.
# A shot that could not be taken says so (SKIP shot), instead of passing for an unchanged picture.
shot() { rm -f "$tmp/$1.png"; screenshot "$tmp/$1.png"; }
# differs A B: 0 when the two shots differ in the picture's middle, 1 when they look the same, 2 when one is missing.
differs() {
    [ -s "$tmp/$1.png" ] && [ -s "$tmp/$2.png" ] || return 2
    python3 -I - "$tmp/$1.png" "$tmp/$2.png" <<'PY'
import sys
from PIL import Image, ImageChops, ImageStat
a, b = (Image.open(p).convert("L") for p in sys.argv[1:3])
w, h = a.size
box = (w // 6, h // 4, w * 5 // 6, h * 3 // 4)
sys.exit(0 if sum(ImageStat.Stat(ImageChops.difference(a.crop(box), b.crop(box))).mean) > 1.5 else 1)
PY
}
# The paused frame is drawn again after the layout change (through the picture pass a moment later): up to 6 s.
# Unchanged after 6 s: the shots stay in the failure folder, to tell an unchanged picture from a missing shot.
keep_shots() { [ -n "${E2E_FAILDUMP:-}" ] && mkdir -p "$E2E_FAILDUMP" && for f in "$tmp"/*.png; do cp "$f" "$E2E_FAILDUMP/video-controls-format-$(basename "$f")"; done; }
shot_changed() {
    local i; for i in 1 2 3 4 5 6; do sleep 1; shot "$2" >/dev/null; differs "$1" "$2" && return 0; done
    keep_shots; return 1
}
shot fit
ui tap resize >/dev/null; check "Fill looks different from Fit" shot_changed fit fill
ui tap resize >/dev/null; check "Stretch looks different from Fill" shot_changed fill stretch
ui tap resize >/dev/null; sleep 1.5; shot fit2
check "the third press is Fit again" eval 'differs fit fit2; [ $? = 1 ]'

# Repeat: Stop -> Repeat this video -> Play next automatically -> Stop. The setting is saved by name.
end_now() { a shell "run-as $PKG grep -o 'key_video_end\">[A-Z]*' $PREFS 2>/dev/null" | tr -d '\r' | sed 's/.*>//'; }
if is_debuggable; then
    start=$(end_now); start=${start:-STOP}
    next_of() { case $1 in STOP) echo ONE ;; ONE) echo NEXT ;; *) echo STOP ;; esac; }
    want=$start
    for i in 1 2 3; do
        want=$(next_of "$want"); ui tap repeat >/dev/null; sleep 1.2
        check "Repeat press $i saves $want" eventually 4 eval "[ \"\$(end_now)\" = $want ]"
    done
else
    ui tap repeat >/dev/null; sleep 1; ui tap repeat >/dev/null; sleep 1; ui tap repeat >/dev/null; sleep 1
    echo "SKIP repeat's saved value (release build: preferences are not readable); the button was pressed three times"
fi

# Jump buttons on the paused clip.
controls
p0=$(pos)
ui tap forward >/dev/null; sleep 1.2; p1=$(pos)
check "Forward moves the paused position ahead ($p0 -> $p1 ms)" eval '[ "${p1:-0}" -gt $((${p0:-0} + 3000)) ] && [ "${p1:-0}" -lt $((${p0:-0} + 32000)) ]'
ui tap rewind >/dev/null; sleep 1.2; p2=$(pos)
check "Rewind goes back to where it was ($p1 -> $p2 ms)" eval '[ "${p2:-0}" -lt "${p1:-0}" ] && [ "${p2:-0}" -le $((${p0:-0} + 1500)) ]'

# Next and Previous.
check "Next is enabled with a second clip" eval '! ui disabled next'
ui tap next >/dev/null
check "Next opens the second clip" ui wait "02-b|02-b.mp4" 6
media_key PAUSE 1.5; controls
ui tap previous >/dev/null
check "Previous opens the first clip" ui wait "01-a|01-a.mp4" 6
back 1.5
check "Back returns to the folder list" on filelist.FileListActivity
finish
