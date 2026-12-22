#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=2400
# Night robustness (test plan level 8). Only with FARM_NIGHT=1, otherwise SKIP.
# Twenty minutes of adb monkey against $PKG with a seed (MONKEY_SEED, default 53). The run stops at the first
# crash (logcat -b crash) or ANR (logcat -b anr) of this package. Then a process-death loop (at most ten
# minutes): Ordo goes to the background, `am kill` is started there, the app is opened again, and home still shows its categories.
. "$(dirname "$0")/lib.sh" "$@"
[ "${FARM_NIGHT:-}" = 1 ] || { echo "SKIP monkey (night only: FARM_NIGHT=1)"; exit 0; }

SEED=${MONKEY_SEED:-53}
MINUTES=${MONKEY_MINUTES:-20}
LOOP_MINUTES=10 # 20 + 10 stays well under the farm timeout of 2400 s
EVENTS=1000000 # failed injections (e.g. keyboard flips) use no time, so 20000 ran out after ~14 min on the W90; the clock ends the run
KILLS=5
HOME_ACT=me.zhanghai.android.files.home.HomeActivity
tmp=$(mktemp -d)
mpid=""

quiet() { a shell 'for i in $(seq 25); do input keyevent KEYCODE_VOLUME_DOWN; done' >/dev/null 2>&1; }
# The buffer is read whole first: grep -q on a pipe can take SIGPIPE, and pipefail would hide a real hit.
# crash_report only counts blocks whose Process: line is this package.
no_crash() { [ "$(crashes || true)" = 0 ]; }
sys_state() {
    local k v out=""
    for k in "global wifi_on" "global airplane_mode_on" "global adb_wifi_enabled"; do
        v=$(a shell settings get $k 2>/dev/null | tr -d '\r'); out="$out ${k#global }=${v:-null}"
    done
    echo "${out# }"
}
pkg_in() { local b; b=$(a logcat -b "$1" -d 2>/dev/null | tr -d '\r' || true); grep -F -q "$PKG" <<<"$b"; }
stop_monkey() {
    [ -n "$mpid" ] && kill "$mpid" 2>/dev/null
    local pid; pid=$(a shell pidof com.android.commands.monkey 2>/dev/null | tr -d '\r')
    [ -n "$pid" ] && a shell kill $pid >/dev/null 2>&1
    [ -n "$mpid" ] && wait "$mpid" 2>/dev/null
    mpid=""
}
stop_playback() {
    a shell input keyevent KEYCODE_MEDIA_PAUSE >/dev/null 2>&1
    a shell am stopservice "$PKG/me.zhanghai.android.files.player.AudioPlaybackService" >/dev/null 2>&1
    a shell am stopservice "$PKG/me.zhanghai.android.files.viewer.video.background.VideoPlaybackService" >/dev/null 2>&1
}
# The status bar shade is outside -p: a monkey swipe from the top edge opened Quick Settings and tapped the
# launcher on the owner's Tab (08.12.). So the shade is disabled for the run, and a guard brings Ordo back.
shade_off() { a shell cmd statusbar send-disable-flag statusbar-expansion >/dev/null 2>&1; }
shade_on() { a shell cmd statusbar send-disable-flag none >/dev/null 2>&1; }
focus() { a shell "dumpsys window 2>/dev/null | grep -m1 mCurrentFocus" 2>/dev/null | tr -d '\r'; }
app_guard() {
    # Ordo's own popups and dialogs have no package in their window name, so the top activity decides;
    # system overlays (shade, Samsung's screenshot bar) keep Ordo's activity on top and are named here.
    while true; do
        local f t out=0; f=$(focus); t=$(top)
        case "$f" in *NotificationShade* | *StatusBar* | *SmartCapture*) out=1 ;; esac
        case "$t" in "$PKG"/* | "") ;; *) out=1 ;; esac
        if [ "$out" = 1 ]; then
            echo "INFO guard: left Ordo (top $t, focus ${f##* u0 }), back to Ordo" >>"$tmp/guard.log"
            a shell cmd statusbar collapse >/dev/null 2>&1
            a shell input keyevent KEYCODE_BACK >/dev/null 2>&1
            sleep 0.5
            case "$(top)" in "$PKG"/*) ;; *) launch >/dev/null 2>&1 ;; esac
        fi
        sleep 1
    done
}
# Screen pinning: with Ordo's task pinned, Home and the launcher are out of reach (a monkey double tap on the
# launcher turned the Tab's screen off and locked it on 08.12.). Shell may pin without the user's confirmation.
# Unpinning locks the device when "lock on unpin" is on (lockNow at `am task lock stop`, Tab 08.12.), so the
# setting is off while pinned and restored right after.
exit_locked=""
pin() {
    exit_locked=$(a shell settings get secure lock_to_app_exit_locked 2>/dev/null | tr -d '\r')
    # An unread value could not be restored, so the setting is only changed when it was read.
    [ -n "$exit_locked" ] && a shell settings put secure lock_to_app_exit_locked 0 >/dev/null 2>&1
    local t; t=$(a shell "dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity" | grep -oE " t[0-9]+" | tr -d ' t')
    [ -n "$t" ] && a shell am task lock "$t" >/dev/null 2>&1
}
unpin() {
    a shell am task lock stop >/dev/null 2>&1
    case "$exit_locked" in
    "") ;;
    null) a shell settings delete secure lock_to_app_exit_locked >/dev/null 2>&1 ;;
    *) a shell settings put secure lock_to_app_exit_locked "$exit_locked" >/dev/null 2>&1 ;;
    esac
    exit_locked=""
}
gpid=""
stop_guard() { [ -n "$gpid" ] && kill "$gpid" 2>/dev/null; gpid=""; }
open_home() {
    a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 \
        -n "$PKG/$HOME_ACT" >/dev/null 2>&1
}
# Monkey leaves a folder on top. CLEAR_TOP makes home the top again before the kill, so the relaunch after it
# (launcher intent, task restored) is expected to show home.
home_on_top() {
    a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x14000000 \
        -n "$PKG/$HOME_ACT" >/dev/null 2>&1
}
trap 'stop_guard; stop_monkey; unpin; shade_on; quiet; rm -rf "$tmp"' EXIT

launch
pin
quiet
before=$(sys_state)
echo "INFO system state before: $before"
a logcat -b crash -c >/dev/null 2>&1
a logcat -b anr -c >/dev/null 2>&1
echo "INFO monkey ${MINUTES} min, seed $SEED, package $PKG"
shade_off # before the first event: an early swipe from the top edge must not reach Quick Settings
# "Any event" keys include Meta shortcuts: Meta+L locked the Tab mid-run (08.12., goToSleep external_keyboard_meta_l).
# Only $PKG, no system keys, no app switches, no navigation events, no arbitrary keys: monkey cannot reach Settings or the
# status bar toggles. Crashes and ANRs are not ignored. Output goes to the log line by line.
{ "$ADB" -s "$SERIAL" shell monkey -p "$PKG" -s "$SEED" --throttle 200 --ignore-security-exceptions \
    --pct-syskeys 0 --pct-appswitch 0 --pct-nav 0 --pct-anyevent 0 --pct-flip 0 "$EVENTS" 2>&1 < /dev/null \
    | while IFS= read -r line; do echo "monkey: ${line%$'\r'}" | tee -a "$tmp/monkey.log"; done; } &
mpid=$!
app_guard &
gpid=$!
next_beat=$((SECONDS + 60))
began=$(date +%s)
deadline=$((SECONDS + MINUTES * 60))
reason=""
while [ "$SECONDS" -lt "$deadline" ]; do
    if ! no_crash; then reason="crash in logcat -b crash"; break; fi
    if pkg_in anr; then reason="ANR in logcat -b anr"; break; fi
    if [ "$SECONDS" -ge "$next_beat" ]; then
        echo "INFO monkey running $(($(date +%s) - began)) s of $((MINUTES * 60)) s"
        # Monkey can start playback in Ordo; keep media silent at night (DND does not mute it).
        a shell cmd media_session volume --stream 3 --set 0 >/dev/null 2>&1
        next_beat=$((SECONDS + 60))
    fi
    kill -0 "$mpid" 2>/dev/null || { reason=early; break; }
    sleep 5
done
took=$(($(date +%s) - began))
stop_guard
stop_monkey
unpin
shade_on
escapes=$(grep -c . "$tmp/guard.log" 2>/dev/null || true)
echo "INFO guard brought Ordo back ${escapes:-0} times"
head -5 "$tmp/guard.log" 2>/dev/null
quiet
wake
if [ "$reason" = early ] && [ "$took" -ge $((MINUTES * 60 - 15)) ]; then reason=""; fi
if [ -z "$reason" ]; then
    if ! no_crash; then reason="crash in logcat -b crash"
    elif pkg_in anr; then reason="ANR in logcat -b anr"; fi
fi
[ "$reason" = early ] && reason="monkey ended before ${MINUTES} min"
if [ -n "$reason" ]; then
    fail "monkey stopped after ${took}s: $reason (seed $SEED)"
    echo "INFO last monkey output:"
    tail -20 "$tmp/monkey.log" 2>/dev/null
    finish
fi
pass "monkey ${MINUTES} min, seed $SEED, no crash and no ANR"
after=$(sys_state)
echo "INFO system state after: $after"
if [ "$before" = "$after" ]; then pass "system state unchanged ($after)"
else fail "monkey changed the system: before [$before], after [$after]"; fi

# am kill drops a background process only. Home first, then the kill in the background; a playback service
# started by monkey would hold the process, so it is stopped before a second kill.
pid_of() { a shell pidof "$PKG" | awk '{ print $1 }' | tr -d '\r'; }
loop_end=$((SECONDS + LOOP_MINUTES * 60))
for i in $(seq 1 "$KILLS"); do
    if [ "$SECONDS" -ge "$loop_end" ]; then echo "INFO process-death loop budget used, stopped before round $i"; break; fi
    echo "INFO process death $i of $KILLS"
    home_on_top
    wait_on home.HomeActivity 8 || true
    stop_playback
    a shell input keyevent KEYCODE_HOME
    sleep 1 # deliberate: Ordo is in the background, which is when am kill can drop it
    old=$(pid_of)
    a shell am kill "$PKG" &
    now=$old
    end=$((SECONDS + 5))
    while [ "$SECONDS" -lt "$end" ]; do
        now=$(pid_of)
        { [ -z "$now" ] || [ "$now" != "$old" ]; } && break
        sleep 0.5
    done
    if [ -n "$old" ] && [ "$now" = "$old" ]; then
        stop_playback
        a shell am kill "$PKG" &
        end=$((SECONDS + 5))
        while [ "$SECONDS" -lt "$end" ]; do
            now=$(pid_of)
            { [ -z "$now" ] || [ "$now" != "$old" ]; } && break
            sleep 0.5
        done
    fi
    if [ -n "$old" ] && [ "$now" = "$old" ]; then fail "process death $i: am kill left pid $old"
    else pass "process death $i: the process was killed"; fi
    open_home
    # Monkey taps through the settings and may turn "show home on start" off; Ordo then opens the file list,
    # which is right. Ordo Dev is debuggable, so run-as reads the setting.
    if a shell run-as "$PKG" cat "shared_prefs/${PKG}_preferences.xml" 2>/dev/null \
        | grep -q 'name="key_show_home_on_start" value="false"'; then
        check "process death $i: the file list is back (home on start is off)" wait_on filelist.FileListActivity 8
    else
        check "process death $i: home is back" wait_on home.HomeActivity 8
        check "process death $i: home shows categories" ui has "Audio"
    fi
done
no_anr() { ! pkg_in anr; }
check "no Ordo crash in logcat -b crash" no_crash
check "no ANR for $PKG in logcat -b anr" no_anr
final=$(sys_state)
if [ "$before" = "$final" ]; then pass "system state unchanged at the end ($final)"
else fail "system state changed: before [$before], end [$final]"; fi
finish
