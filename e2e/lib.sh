# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Shared helpers for Ordo's device tests. Source it: `. "$(dirname "$0")/lib.sh" "$@"`; first argument is the adb serial.
# Every test only acts while Ordo is in front, and only touches files it created itself.
set -uo pipefail
SERIAL=${1:?usage: $0 <adb serial>}
export ADB=${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}
export PKG=${PKG:-com.beko2210.ordo} # ui.py reads it for its screenshot guard
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
FAILS=0
# Debug builds report StrictMode violations and LeakCanary leaks to logcat only; finish() reads what came after this point.
LOG_START=$("$ADB" -s "$SERIAL" shell date +'%m-%d\ %H:%M:%S.000' < /dev/null 2>/dev/null | tr -d '\r')
# With E2E_STATS=<file> every sleep of the test script is noted there (farm.sh adds them up: time spent only waiting).
[ -z "${E2E_STATS:-}" ] || sleep() { echo "$1" >> "$E2E_STATS"; command sleep "$@"; }

# Anything that acts on the screen drops ui.py's remembered screen read, so the next check reads it fresh.
DUMP=~/.cache/ordo-e2e/${SERIAL//[^A-Za-z0-9]/_}.xml
a() { case " $* " in *" input "*|*" am "*|*" monkey "*) rm -f "$DUMP" ;; esac; "$ADB" -s "$SERIAL" "$@" < /dev/null; }
# push_checked FILE DEVICE_PATH: adb push, then the size on the device must equal the local one (and not be 0).
push_checked() {
    local want got; want=$(wc -c < "$1" | tr -d ' ')
    a push "$1" "$2" >/dev/null || return 1
    got=$(a shell "wc -c < '$2'" | tr -d '\r ')
    [ "$want" -gt 0 ] && [ "$got" = "$want" ] || { echo "ABORT: $2 arrived with ${got:-?} bytes, expected $want" >&2; return 1; }
}
# push_to_app FILE PATH: FILE into the app's data directory (debug builds, run-as) via /data/local/tmp, size checked.
push_to_app() {
    local tmpdev=/data/local/tmp/ordo-e2e-$$.push got want; want=$(wc -c < "$1" | tr -d ' ')
    push_checked "$1" "$tmpdev" && a shell "chmod 644 $tmpdev; run-as $PKG sh -c 'cat $tmpdev > $2'"
    local rc=$?
    # The redirect inside run-as's own shell: a "<" outside it is opened by adb's shell user, who cannot read app data.
    got=$(a shell "run-as $PKG sh -c 'wc -c < $2'" | tr -d '\r ')
    a shell "rm -f $tmpdev"
    [ $rc = 0 ] && [ "$got" = "$want" ] || { echo "ABORT: $2 in the app's data has ${got:-?} bytes, expected $want" >&2; return 1; }
}
# Package flags work for beta/release too, without starting a missing debug activity or trying run-as.
is_debuggable() { a shell dumpsys package "$PKG" | grep -E 'pkgFlags=\[.*[[:space:]]DEBUGGABLE[[:space:]]' >/dev/null; }
# ui.py never taps while another app is in front (exit code 3): the test then stops as with guard().
ui() { python3 "$HERE/ui.py" "$SERIAL" "$@" < /dev/null; local c=$?; [ $c = 3 ] && guard >&2; return $c; }
top() { a shell "dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity" | grep -o 'com[^ }]*'; }
crash_report() {
    a logcat -b crash -d | awk -v marker="Process: $PKG," '
        function flush() { if (index(block, marker)) printf "%s", block; block = "" }
        /FATAL EXCEPTION/ { flush() }
        { if (block != "" || /FATAL EXCEPTION/) block = block $0 "\n" }
        END { flush() }
    '
}
crashes() { crash_report | grep -Fc "Process: $PKG,"; }
# focus_window: the focused window (an activity, or a dialog, menu or sheet in a window of its own).
focus_window() { a shell "dumpsys window 2>/dev/null | grep -m1 mCurrentFocus" 2>/dev/null; }
# back [S]: Back, then up to S seconds (default 1.5) for what it closes. It returns early only once the focused window
# has changed (a screen, dialog or menu went away); a layer inside the same window still gets the whole time.
back() {
    local before now end; before=$(focus_window)
    end=$(($(date +%s%3N) + $(awk "BEGIN { print int(${1:-1.5} * 1000) }")))
    a shell input keyevent BACK
    while [ "$(date +%s%3N)" -lt "$end" ]; do
        now=$(focus_window)
        # A new window has the focus (not the "null" in between): that is the screen behind, already resumed.
        [ "$now" != "$before" ] && [[ $now != *mCurrentFocus=null* ]] && [ -n "$now" ] && { sleep 0.3; return 0; }
        sleep 0.2
    done
}

# Privacy (20.11.2026, a phone's home screen went into a screenshot): a screenshot or recording is only taken while
# Ordo is the resumed activity and no keyguard shows. ordo_front checks that; screenshot FILE and raw_screenshot FILE
# are the only ways the tests take one ("SKIP shot (not Ordo)" otherwise, and the file is not written).
ordo_front() {
    local s; s=$(a shell "dumpsys activity activities 2>/dev/null | grep -m1 topResumedActivity; dumpsys window 2>/dev/null | grep -m1 isKeyguardShowing; dumpsys window 2>/dev/null | grep -m1 mCurrentFocus")
    # The focused window too: Samsung's app drawer (opened from the taskbar) covers Ordo while Ordo stays the resumed
    # activity (Tab A8, 20.11.2026: a drawer screenshot passed the check). A popup menu or sheet of Ordo itself holds the
    # focus as "PopupWindow:<hash>" while Ordo is still the resumed activity (Tab S9 Ultra, 06.12.2026).
    grep -q "topResumedActivity=.* $PKG/" <<<"$s" && ! grep -q "isKeyguardShowing=true" <<<"$s" &&
        grep -qE "mCurrentFocus=.* ($PKG/|PopupWindow:)" <<<"$s"
}
screenshot() { if ordo_front; then a exec-out screencap -p > "$1"; else echo "SKIP shot (not Ordo): $1"; return 1; fi; }
raw_screenshot() { if ordo_front; then a exec-out screencap > "$1"; else echo "SKIP shot (not Ordo): $1"; return 1; fi; }
pass() { echo "PASS $1"; }
# With E2E_FAILDUMP=<dir>, every failure also leaves the screen it saw there (texts and a screenshot).
fail() {
    echo "FAIL $1"; FAILS=$((FAILS + 1))
    [ -n "${E2E_FAILDUMP:-}" ] || return 0
    mkdir -p "$E2E_FAILDUMP"; local f; f="$E2E_FAILDUMP/$(basename "$0" .sh)-$FAILS"
    ui texts > "$f.txt" 2>/dev/null; ui shot "$f.png" 2>/dev/null; echo "INFO screen at this failure: $f.txt"
}
# check NAME COMMAND...: PASS when the command succeeds.
check() { local name=$1; shift; if "$@" >/dev/null 2>&1; then pass "$name"; else fail "$name"; fi; }
# A failed navigation makes every later UI assertion describe the wrong screen. Record that first failure and end the
# suite immediately; use this for taps that must open an activity, dialog or sheet.
check_or_abort() {
    local name=$1; shift
    if "$@" >/dev/null 2>&1; then pass "$name"; else fail "$name"; echo "ABORT: $name"; finish; fi
}

# Stops the test the moment another app is in front: nothing outside Ordo is ever tapped.
# A permission question in front names what is missing and the command the owner can run himself.
guard() {
    local t; t=$(top)
    case "$t" in
        "$PKG"/*) return ;;
        *permissioncontroller*) echo "ABORT: $t is in front (Ordo asks for notifications). If you agree, run:" \
            "adb -s $SERIAL shell pm grant $PKG android.permission.POST_NOTIFICATIONS" ;;
        com.android.settings/*) echo "ABORT: $t is in front (all-files access). If you agree, run:" \
            "adb -s $SERIAL shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow" ;;
        *) echo "ABORT: $t is in front, not Ordo" ;;
    esac
    exit 2
}
# Samsung names the launcher alias that started home (launcher.HomeAlias, HomeGreen, …) instead of HomeActivity.
on() {
    local t; t=$(top)
    [ "$t" = "$PKG/me.zhanghai.android.files.$1" ] ||
        { [ "$1" = home.HomeActivity ] && [[ $t == "$PKG/me.zhanghai.android.files.launcher.Home"* ]]; }
}
# eventually S COMMAND...: runs the command until it succeeds, for up to S seconds (a log line, a file, a state):
# `check "…" eventually 8 eval 'log | grep …'`. Never for a check that something does NOT happen.
eventually() { local end=$((SECONDS + $1)); shift; until "$@"; do [ $SECONDS -ge "$end" ] && return 1; sleep 0.5; done; }
# wait_on SCREEN [S]: polls until that screen is in front (up to S seconds, default 4) instead of a fixed sleep.
wait_on() { local end=$((SECONDS + ${2:-4})); until on "$1"; do [ $SECONDS -ge "$end" ] && return 1; sleep 0.3; done; }

# The second for the screen to come on is only spent when it was off.
wake() {
    a shell 'dumpsys power 2>/dev/null | grep -q mWakefulness=Awake; r=$?; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; exit $r' ||
        sleep 1
}
# Only the platform's own property counts: adb also names a real phone forwarded to a local port "emulator-<port>".
is_emulator() {
    [ "$(a shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || [ "$(a shell getprop ro.boot.qemu | tr -d '\r')" = 1 ]
}
# On an emulator only, what adb may grant, so no system dialog comes to the front: notifications (Android 13+) and
# all-files access (an app op since Android 11). A real device keeps its owner's choices; guard() then names what is
# missing. Older platforms refuse quietly; a system dialog itself is never tapped.
# Real phones are left alone unless E2E_GRANT=1 marks them as test devices that may be granted access for the run.
grant() {
    is_emulator || [ "${E2E_GRANT:-}" = 1 ] || return 0
    a shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
    a shell appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow >/dev/null 2>&1
}
# Cold start with an empty crash log, without touching the first-run welcome pages.
open_app() {
    wake
    grant
    a logcat -b crash -c
    a shell am force-stop "$PKG"
    # The home screen by name: with the "Ordo Musik" icon switched on, a launcher pick (monkey) may open the music app.
    # CLEAR_TASK too: an installer an aborted test left in Ordo's task would come back to the front with it.
    a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10208000 -n "$PKG/me.zhanghai.android.files.home.HomeActivity" >/dev/null 2>&1
    # Up to the old fixed time (default 6 s) for a screen of Ordo, or the system question guard() names, to be in
    # front; the first screen read after it waits for an idle UI by itself.
    local end=$((SECONDS + ${1:-6}))
    until case "$(top)" in "$PKG"/*|*permissioncontroller*|com.android.settings/*) true ;; *) false ;; esac; do
        [ $SECONDS -ge "$end" ] && break; sleep 0.3
    done
    sleep 1 # deliberate: the first frame, and a permission question that follows the start comes within it
}
# After a fresh install or cleared data Ordo first shows its welcome pages; they are skipped through their own button.
skip_onboarding() {
    on home.OnboardingActivity || return 0
    ui tap "Überspringen|Skip" >/dev/null; wait_on home.HomeActivity 3
    on home.OnboardingActivity && { echo "first run: onboarding did not close"; return 1; }
    echo "first run: onboarding skipped"
}
# Fresh start on the home screen with an empty crash log.
launch() {
    open_app "${1:-6}"
    skip_onboarding
    guard
}
# The current, rotated size: `wm size` gives the natural (portrait) size, so a swipe in landscape went off screen.
screen_size() {
    local cur; cur=$(a shell dumpsys window displays | grep -o 'cur=[0-9]*x[0-9]*' | head -1 | sed 's/cur=//; s/x/ /')
    if [ -n "$cur" ]; then echo "$cur"; else a shell wm size | tail -1 | sed 's/.*: //; s/x/ /'; fi
}
# record S FILE: screen recording of S seconds on the device. A tablet's encoder may refuse its full 2560x1600, and
# screenrecord then falls back to 1280x720, another aspect: above 1920 px it records at half size. Start ffmpeg's
# filter with scale=W:H (screen_size), so crops use the screen's own coordinates on every device.
record() {
    local w h size=""; read -r w h < <(screen_size)
    [ $((w > h ? w : h)) -gt 1920 ] && size="--size $((w / 2))x$((h / 2))"
    ordo_front || { echo "SKIP recording (not Ordo): $2"; return 1; }
    a shell "screenrecord $size --time-limit $1 $2"
}
# The 0.5 s after a swipe is deliberate (the fling runs out); the screen read that follows waits for an idle UI.
swipe_up() { read -r W H < <(screen_size); a shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 3)) 500; sleep 0.5; still_muted; }
swipe_down() { read -r W H < <(screen_size); a shell input swipe $((W / 2)) $((H / 3)) $((W / 2)) $((H * 3 / 4)) 500; sleep 0.5; still_muted; }
# A vertical swipe that misses a sheet lands on the video player's volume gesture (Tab went 0 -> 15 at 09:12,
# 20.11.2026): unless volume steps are allowed, mute again at once and fail the run.
still_muted() {
    [ "${E2E_ALLOW_VOLUME:-}" = 1 ] && return 0
    local v; v=$(media_volume); [ "${v:-0}" = 0 ] && return 0
    a shell 'for i in $(seq 25); do input keyevent KEYCODE_VOLUME_DOWN; done'
    fail "a swipe raised the media volume to $v (muted again)"
}

# The setup page is one NestedScrollView. On a landscape phone (~410 dp) the download button starts below the
# window; the sheet has opened once setupLayout is there, and the button still has to be on screen.
setup_button() {
    local i x1 y1 x2 y2 H top bot x
    ui has setupButton && return 0
    for i in 1 2 3 4 5 6; do
        read -r x1 y1 x2 y2 < <(ui bounds setupLayout | head -1) || return 1
        [ -n "${y2:-}" ] || return 1
        read -r _ H < <(screen_size)
        top=$y1; [ "$top" -lt 0 ] && top=0
        bot=$y2; [ "$bot" -gt "$H" ] && bot=$H
        [ $((bot - top)) -ge 80 ] || return 1
        x=$(((x1 + x2) / 2))
        a shell input swipe "$x" $((top + (bot - top) * 3 / 4)) "$x" $((top + (bot - top) / 4)) 400
        sleep 0.5; still_muted
        ui has setupButton && return 0
    done
    return 1
}

# The wand opens the command sheet. Below the model's RAM floor (CommandModel.MIN_RAM, 10 GB, compared with the
# device's own MemTotal) it opens the setup page that says the AI can't run here: SKIP. Above it, without a model, the setup
# page offers the download: PASS (the sheet opened, as it should). Anything else is FAIL.
check_wand() {
    local name="the wand opens the command sheet" kb
    kb=$(a shell cat /proc/meminfo | awk '/^MemTotal/ { print $2 }')
    if ui has headerOrb; then pass "$name"
    # Enough RAM but no model yet: the sheet opens on its setup page and offers the download. That is right.
    elif [ -n "$kb" ] && [ "$kb" -ge 9765625 ] && ui has setupLayout && setup_button; then
        pass "$name (setup page with the download: no model on this device yet)"
    elif [ -n "$kb" ] && [ "$kb" -lt 9765625 ] && ui has "Auf diesem Gerät läuft die Ordo-KI nicht|This phone can’t run Ordo AI"; then
        echo "SKIP $name (not enough RAM for the model on this device)"
    else fail "$name"; fi
}

# Ordo's trash entries of a test's own files, by the folder they came from (relative to internal storage, e.g.
# Music/ordo-e2e-stress). Ordo records /storage/emulated/0/…; the shell's /sdcard/… never matched, so stress-delete
# left 3000 entries per run behind (15,000 on the Tab S9 Ultra, 14 s per home reload).
trash_pattern() { echo "^path=(/storage/emulated/0|/sdcard)/$1/"; }
trash_count() {
    a shell "grep -lE '$(trash_pattern "$1")' /storage/emulated/0/.OrdoTrash/info/*.info 2>/dev/null | wc -l" | tr -d '\r'
}
trash_drop() {
    # One rm for all of them: a loop with one rm per entry took 97 s for stress-delete's 3000 (Tab S9, 21.11.2026).
    a shell "cd /storage/emulated/0/.OrdoTrash/info 2>/dev/null && grep -lE '$(trash_pattern "$1")' *.info |
        sed 's|\\(.*\\)\\.info\$|../files/\\1\\n&|' | tr '\\n' '\\0' | xargs -0 rm -rf"
}

# debug_findings: StrictMode violations in Ordo code and LeakCanary application leaks since the test started
# (short disk reads come as "INFO ..." lines, see logcheck.py).
# A logcat that cannot be read is a failure, never a pass: it prints a finding and returns 1.
debug_findings() {
    local log
    if ! log=$(a logcat -d -v threadtime ${LOG_START:+-T "$LOG_START"} -s StrictMode:D LeakCanary:D 2>&1); then
        echo "logcat could not be read: $log"; return 1
    fi
    python3 "$HERE/logcheck.py" <<<"$log" || { echo "logcheck.py failed"; return 1; }
}

# LeakCanary checks for retained objects 5 s after the app leaves the screen and only then starts its heap analysis.
# Send the app to the background first, give the check LEAK_GRACE s (default 10) to begin, then wait (LEAK_WAIT s,
# default 60) for a started analysis to finish. One that never finishes is a failure (logcheck.py reports it).
wait_leak_analysis() {
    local end log dumping=0; a shell input keyevent KEYCODE_HOME >/dev/null 2>&1
    end=$(($(date +%s) + ${LEAK_GRACE:-10}))
    while [ "$(date +%s)" -lt "$end" ]; do
        log=$(a logcat -d -v threadtime ${LOG_START:+-T "$LOG_START"} -s LeakCanary:D 2>/dev/null) || return 0
        if grep -q "Dumping the heap" <<<"$log"; then
            python3 "$HERE/logcheck.py" --pending <<<"$log" || return 0
            [ "$dumping" = 1 ] || { dumping=1; end=$(($(date +%s) + ${LEAK_WAIT:-60})); }
        fi
        sleep 2
    done
}

finish() {
    local crash crash_count crash_file
    crash=$(crash_report); crash_count=$(grep -Fc "Process: $PKG," <<<"$crash")
    if [ "$crash_count" = 0 ]; then
        pass "no crash"
    else
        fail "no crash ($crash_count Ordo crash(es))"
        sed 's/^/    /' <<<"$crash"
        if [ -n "${E2E_FAILDUMP:-}" ]; then
            mkdir -p "$E2E_FAILDUMP"
            crash_file="$E2E_FAILDUMP/$(basename "$0" .sh)-crash.txt"
            printf '%s\n' "$crash" > "$crash_file"
            echo "INFO Ordo crash stack: $crash_file"
        fi
    fi
    wait_leak_analysis
    local found rc=0; found=$(debug_findings) || rc=1
    grep '^INFO ' <<<"$found"; found=$(grep -v '^INFO ' <<<"$found")   # short disk reads: logged, not failed
    if [ "$rc" = 0 ] && [ -z "$found" ]; then pass "no StrictMode violation or leak"; else fail "StrictMode violation or leak"; sed 's/^/    /' <<<"$found"; fi
    [ "$FAILS" = 0 ] && exit 0
    exit 1
}

# open_backup: the backup screen through the side menu of the home page. The home page has no backup tile any more
# (#245: a cloud tile took its place); only titles of the menu count, and the menu's last entries need scrolling.
# True only when the backup screen is in front: a tap that led nowhere must not look like success.
open_backup() {
    local W H _
    read -r W H < <(screen_size)
    ui tap menuButton >/dev/null 2>&1; sleep 1
    for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
        if ui tap "Sicherung|Backup" titleText >/dev/null 2>&1; then
            wait_on backup.BackupActivity 5 || { guard; return 1; }
            guard; return 0
        fi
        a shell input swipe $((W / 6)) $((H * 65 / 100)) $((W / 6)) $((H * 50 / 100)) 400; sleep 1
    done
    return 1
}

# Swipe only inside the accessibility hierarchy's real scrollable container. This keeps a low landscape sheet from
# leaking a gesture into the player behind it, and also works when a pane is not centred on a tablet.
scroll_in() {
    local dir=$1 anchor=${2:-} x1 y1 x2 y2 x top bot
    if [ -n "$anchor" ]; then
        read -r x1 y1 x2 y2 < <(ui scrollbounds "$anchor")
    else
        read -r x1 y1 x2 y2 < <(ui scrollbounds)
    fi
    [ -n "${y2:-}" ] || return 1
    read -r _ H < <(screen_size)
    top=$y1; [ "$top" -lt 0 ] && top=0
    bot=$y2; [ "$bot" -gt "$H" ] && bot=$H
    [ $((bot - top)) -ge 80 ] || return 1
    x=$(((x1 + x2) / 2))
    if [ "$dir" = up ]; then
        a shell input swipe "$x" $((top + (bot - top) * 3 / 4)) "$x" $((top + (bot - top) / 4)) 400
    else
        a shell input swipe "$x" $((top + (bot - top) / 4)) "$x" $((top + (bot - top) * 3 / 4)) 400
    fi
    sleep 0.5; still_muted
}

# scroll_to TARGET [SWIPES]: find TARGET in the current scrollable page, list or sheet. Fails when the screen has no
# vertical scroller or the target never appears.
# scroll_to TEXT [SWIPES] [ANCHOR]: ANCHOR names the container to swipe (as in scroll_in). Home needs scrollView: else
# the deepest container is the sideways recent-files row, which slides under the glass bar (A15 landscape, 25.11.2026).
scroll_to() {
    local i
    ui has "$1" && return 0
    for i in $(seq 1 "${2:-8}"); do scroll_in up "${3:-}" || return 1; ui has "$1" && return 0; done
    return 1
}

# A row of the open visual choice dialog, which is a NestedScrollView. On a landscape phone the last rows start
# below the window. The summary of the preference behind the dialog repeats the selected words, so only a row of
# the dialog counts. Swipes stay on the rows that are already on screen and turn around when the list no longer moves.
choice_row() { ui has "$1" choice_root || ui has "$1" choice_label; }
scroll_choice() {
    local i dir=down seen now
    choice_row "$1" && return 0
    for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
        seen=$(ui texts)
        scroll_in "$([ "$dir" = down ] && echo up || echo down)" choice_root || return 1
        choice_row "$1" && return 0
        now=$(ui texts)
        [ "$now" = "$seen" ] || continue
        [ "$dir" = up ] && return 1
        dir=up
    done
    return 1
}

# video_menu ENTRY: the player's ⋮ › ENTRY. While a film plays its controls hide after 4 s, and a screen read during
# playback comes too late to see them (S21, 20.11.2026): paused they stay, so it pauses for the menu and plays on after.
# video_menu_diag WHERE: the screen as texts, a uiautomator dump and the media session, in $E2E_FAILDUMP (default
# ~/.cache/ordo-e2e) as video-menu-<suite>-<n>-WHERE.*; check hides stdout, so the files are the record.
VIDEO_MENU_DIAG=0
video_menu_diag() {
    local d=${E2E_FAILDUMP:-$HOME/.cache/ordo-e2e} f; mkdir -p "$d"
    f="$d/video-menu-$(basename "$0" .sh)-$((++VIDEO_MENU_DIAG))-$1"
    ui texts > "$f.txt" 2>/dev/null
    a shell "uiautomator dump /data/local/tmp/ordo-diag.xml >/dev/null 2>&1; cat /data/local/tmp/ordo-diag.xml; rm -f /data/local/tmp/ordo-diag.xml" > "$f.xml" 2>/dev/null
    a shell dumpsys media_session | grep -m3 description > "$f.session" 2>/dev/null
    echo "INFO video menu ($1) screen not as expected: $f.{txt,xml,session}" >&2
}
video_menu() {
    local was W H
    was=$(a shell dumpsys media_session | grep -A25 "package=$PKG" | grep -m1 -o 'state=PLAYING')
    [ -n "$was" ] && { a shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1; }
    local try
    for try in 1 2; do # once more when the menu did not open (seen on the Tab after a pause)
        ui has "Weitere Optionen|More options" || { read -r W H < <(screen_size); a shell input tap $((W / 2)) $((H / 2)); sleep 1; }
        ui tap "Weitere Optionen|More options" >/dev/null; sleep 1
        ui wait "$1" 3 >/dev/null && break
        scroll_to "$1" 6 >/dev/null && break # the "More" sheet scrolls on a phone (cards in one column)
        video_menu_diag "no-entry-try$try"
        # A menu without the entry: Back only closes an open bottom sheet, never the player behind it.
        ui has "Weitere Optionen|More options" || { ui has design_bottom_sheet && back 1; }
    done
    ui tap "$1" >/dev/null; sleep 1.5
    ui has "$1" title && video_menu_diag "entry-still-shown"
    # A menu still sliding in takes the tap at a stale spot and stays open (Tab, 20.11.2026): once more, read fresh.
    if ui has "$1" title; then rm -f "$DUMP"; ui tap "$1" title >/dev/null; sleep 1.5; fi
    [ -z "$was" ] || a shell input keyevent KEYCODE_MEDIA_PLAY
}

# media_key PLAY|PAUSE [S]: the media key, then up to S seconds (default 2) until Ordo's media session says so
# (PAUSE: no longer PLAYING). Instead of a fixed sleep after the key; a pause already in effect costs nothing.
# Where the playing time itself is the point (play 3 s, then compare positions), keep the key and a sleep.
session_playing() { a shell dumpsys media_session | grep -A25 "package=$PKG" | grep -q "state=PLAYING"; }
media_key() { a shell input keyevent "KEYCODE_MEDIA_$1" >/dev/null; media_wait "$@"; }
# media_wait PLAY|PAUSE [S]: the same wait without a key, e.g. for playback to start once the player is in front.
media_wait() {
    local end; end=$(($(date +%s%3N) + $(awk "BEGIN { print int(${2:-2} * 1000) }")))
    while [ "$(date +%s%3N)" -lt "$end" ]; do
        if session_playing; then [ "$1" = PLAY ] && return 0; else [ "$1" = PAUSE ] && return 0; fi
        sleep 0.2
    done
}

# --- Names and sorting (rename-file, rename-batch, create-new, sort-view) ---
# The keyboard away, only while it shows. Back, not Escape: the Samsung keyboard does not consume Escape, so it
# cancelled the dialog behind it (Tab S9 Ultra, 6.12.2026). Back on a shown keyboard only closes the keyboard; the dialog's
# own button must still be there afterwards, else the dialog is gone and that is said on stderr. Where the OK button is
# visible above the keyboard (a tablet), tapping it straight away needs no ime_off at all.
# ime_window_hidden: the input method window is known to be gone (mInputShown can stay true after the keyboard went,
# and the Back then cancelled the dialog: rename-file, Tab S9 Ultra). Unknown (no such window, no flag) counts as shown.
ime_window_hidden() {
    a shell dumpsys window windows | tr -d '\r' | awk '
        /Window #[0-9]+ .*InputMethod/ { inime = 1; next }
        /Window #[0-9]+ / { inime = 0 }
        inime && /isVisible=true|mHasSurface=true/ { vis = 1 }
        inime && /isVisible=false|mHasSurface=false/ { hid = 1 }
        END { exit !(hid && !vis) }'
}
ime_off() {
    a shell dumpsys input_method | grep -q "mInputShown=true" || return 0
    ! ime_window_hidden || return 0
    a shell input keyevent KEYCODE_BACK; sleep 0.7
    ui has "button1|button2" || echo "ime_off: no dialog button after Back; the dialog is gone" >&2
    return 0
}
# open_dir PATH: Ordo cold, straight into that folder (a dialog or selection left by an earlier step is gone too).
open_dir() {
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -d "file://$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    guard
}
# find_row NAME: the row on screen, scrolled to in either direction (the sort order is whatever the device has).
find_row() {
    local i
    ui has "$1" nameText && return 0
    scroll_to "$1" 6 >/dev/null && return 0
    for i in 1 2 3 4 5 6 7 8; do scroll_in down >/dev/null; ui has "$1" nameText && return 0; done
    return 1
}
screen_names() { ui texts | awk -F'|' '$2 == "nameText" { print $1 }'; }
# list_order: the names of the open folder in the order the user sees them, top to bottom (rows scrolled through).
list_order() {
    local all cur new i
    all=$(screen_names)
    while scroll_in down 2>/dev/null; do cur=$(screen_names); [ "$cur" = "$all" ] && break; all=$cur; done
    all=$(screen_names)
    for i in $(seq 1 40); do
        scroll_in up 2>/dev/null || break
        cur=$(screen_names)
        new=$(grep -vxFf <(printf '%s\n' "$all") <<<"$cur")
        [ -n "$new" ] || break
        all+=$'\n'"$new"
    done
    printf '%s\n' "$all"
}
# edit_text ID: what the text field with that id holds.
edit_text() { ui texts | awk -F'|' -v id="$1" '$2 == id { print $1; exit }'; }
# type_text TEXT: typed where the cursor is ("%s" is a space). A text field replaces its selection.
type_text() { a shell input text "'$1'"; }
# type_name TEXT [ID]: TEXT typed into the field ID (default nameEdit), then read back. The Samsung keyboard adds a
# space after a "." ("entered. txt"): such a space is deleted again, and the call fails when the field still differs.
type_name() {
    local want=${1//%s/ } got i k keys
    type_text "$1"; sleep 0.5
    got=$(edit_text "${2:-nameEdit}")
    for k in 1 2 3 4 5 6; do
        [ "$got" = "$want" ] && return 0
        for ((i = 0; i < ${#got}; i++)); do [ "${got:i:1}" = "${want:i:1}" ] || break; done
        [ "${got:i:1}" = " " ] || return 1
        keys=$(printf 'KEYCODE_DPAD_RIGHT %.0s' $(seq 1 $((i + 1))))
        a shell "input keyevent KEYCODE_MOVE_HOME $keys KEYCODE_DEL KEYCODE_MOVE_END"
        got=${got:0:i}${got:i+1}
    done
    [ "$got" = "$want" ]
}
# shows_number N: the screen holds the number N, however the locale groups it ("16.527", "16,527", "16 527" with a
# space or a narrow no-break space).
shows_number() {
    ui texts | python3 -c '
import re, sys
want = sys.argv[1]
for m in re.finditer(r"\d{1,3}(?:[.,\u00a0\u202f ]\d{3})+|\d+", sys.stdin.read()):
    if re.sub(r"\D", "", m.group()) == want:
        sys.exit(0)
sys.exit(1)' "$1"
}
# clear_field: everything in the focused text field away.
# clear_field: the focused text field emptied. Ctrl+A on the Samsung keyboard can keep an existing selection (only the
# base name), so the rest is deleted from the end too; 80 covers every name the tests type.
clear_field() {
    a shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_A; a shell input keyevent KEYCODE_DEL
    a shell input keyevent 123 $(printf '67 %.0s' $(seq 80))
}
# job_error: a file job's error dialog is showing ("Error while creating", "Error while renaming “x”", …).
job_error() { ui texts | grep -qE '^(Fehler beim |Error while )'; }
close_job_errors() { local i; for i in 1 2 3 4 5 6; do job_error || return 0; back; done; ! job_error; }
# double_tap BUTTON_ID: two taps on that button at the same instant (two taps started at once, not one after the other).
double_tap() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds "$1" | head -1)
    [ -n "${y2:-}" ] || return 1
    guard
    a shell "input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) & input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) & wait"
}
# Rotation: rot_save once at the start, rot_restore in the EXIT trap (it does nothing when rot_save never ran).
rot_save() {
    ROT0=$(a shell settings get system user_rotation | tr -d '\r'); AUTO0=$(a shell settings get system accelerometer_rotation | tr -d '\r')
    case $ROT0 in [0-3]) ;; *) ROT0=0 ;; esac
    case $AUTO0 in [01]) ;; *) AUTO0=1 ;; esac
}
rotate_other() {
    local other=1; case ${ROT0:-0} in 1 | 3) other=0 ;; esac
    a shell settings put system accelerometer_rotation 0; a shell settings put system user_rotation "$other"
    rm -f "$DUMP"; sleep 2 # deliberate: the activity is recreated and the dialog is put back
}
rotate_back() { a shell settings put system user_rotation "${ROT0:-0}"; rm -f "$DUMP"; sleep 2; }
rot_restore() {
    [ -n "${ROT0:-}" ] || return 0
    a shell settings put system user_rotation "$ROT0" >/dev/null 2>&1; a shell settings put system accelerometer_rotation "${AUTO0:-1}" >/dev/null 2>&1
}
# batch_expect PATTERN [FOLDERNAME...]: reads the old names (one per line, in list order) and prints "new<TAB>old" for each
# (a folder as "new/<TAB>old"), sorted, the way BatchRename.newNames builds them: numbers from 1, at least two digits,
# the extension kept (a folder has none; a double extension such as .tar.gz stays whole), "{n}" appended when missing.
batch_expect() {
    python3 -c '
import sys
pattern, dirs = sys.argv[1].strip(), set(sys.argv[2:])
if "{n}" not in pattern:
    pattern += " {n}"
names = [l.rstrip("\n") for l in sys.stdin if l.strip()]
width = max(2, len(str(len(names))))
for i, name in enumerate(names, 1):
    ext = ""
    if name not in dirs and name.rfind(".") > 0:
        last = name.rsplit(".", 1)[1]
        ext = "." + last
        if last.lower() in ("bz", "bz2", "gz", "sit", "xz", "z"):
            second = name[: -len(ext)].rsplit(".", 1)
            if len(second) == 2 and second[1]:
                ext = "." + second[1] + ext
    print(pattern.replace("{n}", str(i).zfill(width)) + ext + ("/" if name in dirs else "") + "\t" + name)
' "$@" | LC_ALL=C sort
}

# Night rule (20.11.2026, a test device was heard): every suite starts with media at 0 or does not start at all.
# Volume keys first (on the W90 and the Pixel `cmd media_session volume --set` was unreliable), then --set as a fallback.
media_volume() { a shell cmd media_session volume --stream 3 --get 2>/dev/null | grep -oE 'volume is [0-9]+' | grep -oE '[0-9]+'; }
# Already at 0: nothing to press (25 key presses cost 5 s per suite on the Tab S9, more on slower devices).
[ "$(media_volume)" = 0 ] || a shell 'for i in $(seq 25); do input keyevent KEYCODE_VOLUME_DOWN; done'
[ "$(media_volume)" = 0 ] || a shell cmd media_session volume --stream 3 --set 0 >/dev/null 2>&1
[ "$(media_volume)" = 0 ] || { echo "ABORT: media volume is $(media_volume), not 0"; exit 2; }

# ---- Move/copy walk-throughs (move-*.sh). The files are made and judged with adb; the screen only starts the jobs.
# mv_open DIR: opens that folder in Ordo (a fresh task, so a picker or paste bar of a run before is gone).
mv_open() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    sleep 2; guard
}
mv_sum() { a shell "md5sum '$1' 2>/dev/null" | tr -d '\r' | awk '{print $1}'; }
# mv_tree DIR: every directory and every file below DIR, files with their MD5: the whole state of a tree.
mv_tree() { a shell "cd '$1' 2>/dev/null && { find . -type d | sort; find . -type f | sort | xargs md5sum; }" | tr -d '\r'; }
mv_exists() { [ "$(a shell "test -e '$1' && echo y" | tr -d '\r')" = y ]; }
# mv_select NAME...: long-taps the first row, taps the others, and goes on only when the bar counts exactly them.
mv_select() {
    local n=$# first=$1; shift
    ui longtap "$first" >/dev/null; sleep 1
    for f in "$@"; do ui tap "$f" >/dev/null; done
    sleep 1
    ui see "$n ausgewählt|$n selected"
}
# mv_pick copy|move: the selection bar's own button, by id.
mv_pick() {
    if [ "$1" = copy ]; then ui tap "Kopieren|Copy" selectionCopyButton >/dev/null; else ui tap "Verschieben|Move" selectionMoveButton >/dev/null; fi
    sleep 1
}
# mv_paste_bar copy|move N: the paste bar offers exactly that for N items.
mv_paste_bar() {
    local t label="copy here|hierher kopieren"; [ "$1" = copy ] || label="move here|hierher verschieben"
    ui wait action_paste 5 >/dev/null 2>&1; t=$(ui texts)
    grep -qiE "^($label)\|action_paste\|" <<<"$t" && grep -qE "^$2 (selected|ausgewählt)\|" <<<"$t"
}
# mv_more LABEL: the selection bar's overflow entry (Copy to…, Move to…, Select all).
mv_more() { ui tap selectionMoreButton >/dev/null; sleep 0.5; more_entry "$1"; ui tap "$1" >/dev/null; sleep 1.5; }
# more_entry LABEL: brings LABEL into view in the open selection More menu. On a landscape phone the menu is taller
# than the space above the bar; it scrolls and opens at its last entries (A15, 15.12.2026), so the first ones
# (Folder colour, Compress, Rename) lie above: swipe down first, then up.
more_entry() {
    local i
    ui has "$1" && return 0
    for i in 1 2 3 4; do scroll_in down || break; ui has "$1" && return 0; done
    scroll_to "$1" 4
}
# mv_row_menu NAME: opens the row menu (the ⋮ button) of the row named NAME. The button has no id of its own per
# row: it is the menuButton whose vertical span holds the row's name.
mv_row_menu() {
    local _ y1 y2 cy bx1 by1 bx2 by2
    read -r _ y1 _ y2 < <(ui bounds "$1" | head -1) || return 1
    cy=$(((y1 + y2) / 2))
    while read -r bx1 by1 bx2 by2; do
        if [ "$by1" -le "$cy" ] && [ "$by2" -ge "$cy" ]; then
            guard; a shell input tap $(((bx1 + bx2) / 2)) $(((by1 + by2) / 2)); sleep 1; return 0
        fi
    done < <(ui bounds menuButton)
    return 1
}
# mv_in_picker: the destination picker (Ordo's own folder screen in pick mode) is in front.
mv_in_picker() { ui has action_open; }
# mv_dialog_title: title of the open dialog (empty when none).
mv_dialog_title() { ui texts | awk -F'|' '$2 == "alertTitle" { print $1; exit }'; }
# mv_conflict NAME: the name clash dialog for exactly this file or folder is open (Replace / Merge).
mv_conflict() {
    local t; ui wait targetNameText 6 >/dev/null 2>&1 || return 1
    t=$(mv_dialog_title)
    [ "$t" = "Replace file “$1”?" ] || [ "$t" = "Datei \"$1\" überschreiben?" ] ||
        [ "$t" = "Merge folder “$1”?" ] || [ "$t" = "Ordner \"$1\" zusammenführen?" ]
}
# mv_no_dialog: nothing of a job's dialog is on screen.
mv_no_dialog() { ! ui has alertTitle && ! ui has targetNameText; }
# mv_rotate / mv_unrotate: other orientation and back. Save before, restore in the EXIT trap through mv_unrotate.
mv_rotate() {
    [ -n "${MV_OLD_ROT+x}" ] || { MV_OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r'); MV_OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r'); }
    local other=1; [ "${MV_OLD_ROT:-0}" = 0 ] || other=0
    a shell settings put system accelerometer_rotation 0; a shell settings put system user_rotation "$other"; sleep 3
}
mv_unrotate() {
    [ -n "${MV_OLD_ROT+x}" ] || return 0
    a shell settings put system user_rotation "${MV_OLD_ROT:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${MV_OLD_AUTO:-1}" >/dev/null 2>&1; sleep 2
}
# mv_sd: a writable SD card (public volume) as /storage/XXXX-XXXX, empty when there is none.
mv_sd() {
    local sd; sd=$(a shell "ls -d /storage/*-*" 2>/dev/null | head -1 | tr -d '\r')
    [ -n "$sd" ] && [ "$(a shell "touch '$sd/.ordo-e2e-w' 2>/dev/null && rm -f '$sd/.ordo-e2e-w' && echo y" | tr -d '\r')" = y ] && echo "$sd"
}
# mv_ime_hide: closes the keyboard only when it is shown (Back on no keyboard would leave the dialog; Escape does not
# close the Samsung keyboard, it cancels the dialog).
mv_ime_hide() { ime_off; }
# mv_keep_both: in the open name clash dialog, expands the name field and gives the new file the name "keep-<old>",
# then the dialog's own first button (now Rename) is the one to tap.
mv_keep_both() {
    ui tap showNameLayout >/dev/null; sleep 1
    ui tap nameEdit >/dev/null; a shell input keyevent KEYCODE_MOVE_HOME; a shell input text keep-; sleep 1
    mv_ime_hide
}
