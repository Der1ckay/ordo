#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Video player, WRITES (issue #270): creates /storage/emulated/0/ordo-e2e-video-backwin with a 60-s clip made by ffmpeg
# and removes it again; turns Ordo Video's "Keep playing in a small window on Back" on and back off (the default).
# Switch off: Back ends playback and shows the folder. Switch on: Back while the video plays leaves it in
# picture-in-picture (windowingMode=pinned, still playing) and the screen below is the folder the user came from;
# expanding returns to the player at the same place; closing the window ends playback and the player. A paused video
# is closed by Back even with the switch on. A device without picture-in-picture shows the switch disabled and only
# checks that Back still ends playback. Needs ffmpeg on the host.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-video-backwin
SWITCH="Bei Zurück im kleinen Fenster weiterspielen|Keep playing in a small window on Back"
PLAYER=viewer.video.VideoPlayerActivity
tmp=$(mktemp -d)
HAS_PIP=0
open_settings() {
    a shell am start -W -n "$PKG/me.zhanghai.android.files.viewer.video.VideoLauncherActivity" >/dev/null; sleep 2
    guard; ui tap actionSettings >/dev/null; sleep 2
    scroll_to "$SWITCH" || return 1
    ui has "$SWITCH"
}
set_switch() { # on|off
    open_settings || return 1
    if ui checked "$SWITCH"; then [ "$1" = on ] || ui tap "$SWITCH" >/dev/null
    else [ "$1" = off ] || ui tap "$SWITCH" >/dev/null; fi
    sleep 1
    if [ "$1" = on ]; then ui checked "$SWITCH"; else ! ui checked "$SWITCH"; fi
}
leave_settings() { back 1; back 1; }
cleanup() {
    local status=$?
    a shell "rm -rf $DIR"
    rm -rf "$tmp"
    [ "$HAS_PIP" = 0 ] || (set_switch off >/dev/null 2>&1)
    exit "$status"
}
trap cleanup EXIT
command -v ffmpeg >/dev/null || { echo "SKIP video back window (no ffmpeg on the host)"; trap - EXIT; exit 0; }
ffmpeg -v error -f lavfi -i "testsrc=size=1280x720:rate=30:duration=60" -f lavfi -i "sine=frequency=440:duration=60" \
    -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -b:a 128k -shortest "$tmp/clip.mp4" ||
    { fail "ffmpeg could not make clip.mp4"; finish; }
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/." "$DIR/" >/dev/null

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
session() {
    local d; d=$(a shell dumpsys media_session)
    { grep -A25 "id\.video\.[-0-9a-f]* $PKG" <<<"$d" || grep -A25 "package=$PKG" <<<"$d"; } | grep -m1 'state=PlaybackState'
}
pos() { session | grep -oE '[{ ]position=[0-9]+' | head -1 | cut -d= -f2; }
playing() { session | grep -q 'state=PLAYING'; }
wait_playing() { local i; for i in $(seq 1 16); do playing && return 0; sleep 0.5; done; return 1; }
not_playing() { ! playing; }
open_clip() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    guard; ui wait clip.mp4 10 >/dev/null
    ui tap clip.mp4 >/dev/null
    wait_on $PLAYER 8
}
pinned() {
    local d; d=$(a shell dumpsys activity activities)
    grep -B3 -A20 'Hist.*VideoPlayerActivity' <<<"$d" | grep -c 'mode=pinned\|windowingMode=pinned' >/dev/null ||
        grep -cE "Task\{.*A=[0-9]+:$PKG .*mode=pinned" <<<"$d" >/dev/null
}
wait_pinned() { local i; for i in $(seq 1 12); do pinned && return 0; sleep 0.5; done; return 1; }
player_alive() { a shell dumpsys activity activities | grep -q 'Hist.*VideoPlayerActivity'; }
player_gone() { ! player_alive; }
folder_below() { on filelist.FileListActivity; }
a shell pm has-feature android.software.picture_in_picture | grep -q true && HAS_PIP=1
# Switched off for Ordo in the system settings: the app-op says ignore/deny, then the "not available" branch runs.
a shell appops get "$PKG" PICTURE_IN_PICTURE | grep -qE ': (ignore|deny|errored)' && HAS_PIP=0

# 1. Switch off (the default), or unavailable: Back ends playback.
if [ "$HAS_PIP" = 0 ]; then
    check_or_abort "video settings open at the unavailable switch" open_settings
    check "no picture-in-picture: the switch is disabled" ui disabled "$SWITCH"
    check "no picture-in-picture: the summary says why the switch is off" ui has "Nicht verfügbar|Not available"
else
    check_or_abort "the switch turns off" set_switch off
fi
leave_settings
check_or_abort "the clip opens with the switch off" open_clip; guard
check "off: the video plays" wait_playing
a shell input keyevent KEYCODE_BACK; sleep 1
check "off: Back closes the player at once" player_gone
check "off: playback has ended" not_playing

if [ "$HAS_PIP" = 0 ]; then
    a shell am force-stop "$PKG"
    finish
fi

# 2. Switch on: Back while playing goes to picture-in-picture, the folder is below.
check_or_abort "the switch turns on" set_switch on; leave_settings
check_or_abort "the clip opens with the switch on" open_clip; guard
check "on: the video plays" wait_playing
a shell input keyevent KEYCODE_BACK; sleep 3
check "on: Back opens picture-in-picture (windowingMode=pinned)" wait_pinned
check "on: the video keeps playing in the small window" wait_playing
check "on: the screen below is the folder the user came from" folder_below
before=$(pos)

# 3. Expand: the player is back at the same place.
pip_bounds() { a shell dumpsys activity activities | grep -A40 '\* Hist.*VideoPlayerActivity' |
    grep -m1 -oE 'mBounds=Rect\([0-9]+, [0-9]+ - [0-9]+, [0-9]+\)' | grep -oE '[0-9]+' | tr '\n' ' '; }
read -r l t r b < <(pip_bounds)
echo "INFO bounds from activities: $l $t $r $b"
check_or_abort "the window's bounds are readable" test -n "${l:-}"
x=$(((l + r) / 2)); y=$(((t + b) / 2))
# The first tap opens the small window's menu (system UI, invisible to uiautomator). Its expand button lies in the
# middle on AOSP and on the Galaxy A15; One UI on the Galaxy Tab S9 Ultra draws it top right, next to the close
# button, and puts play/pause in the middle (screenshot 06.12.2026). So: middle first, then top right if needed.
a shell input tap $x $y; sleep 1.2
a shell input tap $x $y; sleep 2
if ! on $PLAYER && pinned; then
    # The second tap paused the video and closed the menu: open it again, then its top-right expand button.
    a shell input tap $x $y; sleep 1.2
    [ -n "${E2E_FAILDUMP:-}" ] && a exec-out screencap -p > "$E2E_FAILDUMP/pip-menu.png"
    a shell input tap $((r - (r - l) * 113 / 1000)) $((t + (b - t) * 70 / 1000)); sleep 2
fi
check "expand: the full player is in front" wait_on $PLAYER 6
after=$(pos)
case "$before:$after" in
    *[!0-9:]*|:|*:|*:) fail "same position: both positions must be read as numbers (${before:-?} / ${after:-?})" ;;
    *) check "expand: same position (${before} -> ${after} ms, never back at 0)" \
        test "$after" -ge "$before" -a "$((after - before))" -lt 8000 ;;
esac

# 4. Closing the window the way a user does: drag it to the bottom centre of the screen.
a shell input keyevent KEYCODE_BACK; sleep 3
check "again: Back opens picture-in-picture" wait_pinned
read -r l t r b < <(pip_bounds)
check_or_abort "the window's bounds are readable" test -n "${l:-}"
if [ "$(a shell getprop ro.product.manufacturer | tr -d '\r' | tr '[:upper:]' '[:lower:]')" = samsung ]; then
    # One UI: the window's menu has its close button at the top right (right of expand); a drag to the bottom
    # did not dismiss the window on the Galaxy Tab S9 Ultra.
    a shell input tap $(((l + r) / 2)) $(((t + b) / 2)); sleep 1.2
    a shell input tap $((r - (r - l) * 46 / 1000)) $((t + (b - t) * 70 / 1000)); sleep 2
    player_alive && a shell input swipe $(((l + r) / 2)) $(((t + b) / 2)) $(((l + r) / 2)) $((b + 2000)) 800
else
    read -r W H < <(screen_size)
    a shell input swipe $(((l + r) / 2)) $(((t + b) / 2)) $((W / 2)) $((H - 5)) 800
fi
sleep 2
check "close: the player is gone" eventually 5 player_gone
check "close: playback has ended" not_playing

# 5. A paused video: Back closes as without the switch.
check_or_abort "the clip opens for the paused check" open_clip; guard
wait_playing; media_key PAUSE 1.5
back 2
check "paused: Back closes the player, no window" eventually 5 player_gone
check "paused: nothing is playing" not_playing

finish
