#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: needs=shots timeout=2400
# Screenshot tour for visual review (and for the edge-to-edge change), WRITES: five small files (a text, a PNG, a PDF,
# a WAV and, with ffmpeg on the host, an MP4) in /storage/emulated/0/ordo-e2e-tour, removed at the end, and the
# pictures on the host in $E2E_SHOTS (the farm sets it per device and orientation; by hand
# ~/.cache/ordo-e2e/shots/<serial>-<portrait|landscape>). Night mode (Settings > Appearance) is read first, switched
# to Off (light) and On (dark) for one pass each and put back at the end, also when the suite stops half way.
# Per pass and screen: "<screen> opens" is the only check (the screen is in front), then
# `<nn>-<screen>-<light|dark>.png`. Nothing is judged by looks. Screens: home top and bottom, side menu, file list
# (Download), selection bar, row menu, file properties, view/sort sheet, create dialog (cancelled), Settings, Appearance,
# Apps and one app's menu, Storage analysis, Music library and player, Klang sheet, Video library and player, image
# viewer, PDF viewer, text editor, Tresor entry screen (never unlocked, never created; no picture when the unlock
# prompt or a release build's secure window covers it). Onboarding cannot be opened without resetting the app's data
# (not exported, shown once): SKIP. Nothing is written, moved, deleted or confirmed in Ordo: the create dialog and
# every menu are closed with Back, and the test files must have the same MD5 at the end.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0

TOUR=/storage/emulated/0/ordo-e2e-tour
DOWNLOAD=/storage/emulated/0/Download
SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
APPEARANCE="Aussehen|Appearance"
NIGHT_TITLE="Nachtmodus|Night mode"
NIGHT_SYSTEM="Nutze Systemeinstellung|Follow system"
NIGHT_OFF="Aus|Off"
NIGHT_ON="An|On"
NIGHT_TIME="Zeitbasiert|Based on time"
NIGHT_BATTERY="Basierend auf dem Batteriesparmodus|Based on battery saver"
PROPERTIES="Eigenschaften|Properties"

NIGHT_BEFORE="" NIGHT_CHANGED=0
tmp=$(mktemp -d)

# --- night mode, through the same dialog as e2e/settings-visual.sh
open_night() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null; guard
    ui wait "$APPEARANCE" 8 >/dev/null && ui tap "$APPEARANCE" >/dev/null &&
        { ui wait "$NIGHT_TITLE" 8 >/dev/null || scroll_to "$NIGHT_TITLE"; } && ui tap "$NIGHT_TITLE" >/dev/null &&
        ui wait choice_root 6 >/dev/null
}
night_selected() {
    local o
    for o in "$NIGHT_SYSTEM" "$NIGHT_OFF" "$NIGHT_ON" "$NIGHT_TIME" "$NIGHT_BATTERY"; do
        scroll_choice "$o" && ui checked "$o" && { echo "$o"; return 0; }
    done
    return 1
}
set_night() {
    open_night || return 1
    scroll_choice "$1" || { back; return 1; }
    ui tap "$1" choice_root >/dev/null 2>&1 || ui tap "$1" choice_label >/dev/null || { back; return 1; }
    ui waitgone choice_root 8 >/dev/null
    ui summary "$NIGHT_TITLE" "$1"
}

cleanup() {
    local status=$?
    a shell am force-stop "$PKG"
    a shell "rm -rf $TOUR /sdcard/ordo-e2e-ui.xml"
    rm -rf "$tmp"
    if [ "$NIGHT_CHANGED" = 1 ] && [ -n "$NIGHT_BEFORE" ]; then
        set_night "$NIGHT_BEFORE" || set_night "$NIGHT_BEFORE" || echo "FAIL night mode was NOT restored: set it to $NIGHT_BEFORE by hand"
        a shell am force-stop "$PKG"
    fi
    exit "$status"
}
trap cleanup EXIT

# --- test files
python3 - "$tmp" <<'PY'
import math, pathlib, struct, sys, wave, zlib
root = pathlib.Path(sys.argv[1])
(root / "tour-note.txt").write_text("".join(f"Zeile {i}: Ordo visual tour, line {i}.\n" for i in range(1, 41)))
with wave.open(str(root / "tour-song.wav"), "wb") as out:
    out.setnchannels(2); out.setsampwidth(2); out.setframerate(44100)
    out.writeframes(b"".join(struct.pack("<hh", int(6000 * math.sin(i / 20)), int(6000 * math.sin(i / 13)))
                             for i in range(44100 * 20)))
# A 240x160 gradient PNG.
w, h = 240, 160
raw = b"".join(b"\0" + bytes(v for x in range(w) for v in (x * 255 // w, y * 255 // h, 128)) for y in range(h))
def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)
(root / "tour-picture.png").write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                                        + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))
# A one-page PDF with a line of text, offsets computed so the cross-reference table is exact.
content = b"BT /F1 24 Tf 30 100 Td (Ordo visual tour) Tj ET"
objs = [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
        b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>",
        b"<</Length %d>>\nstream\n" % len(content) + content + b"\nendstream",
        b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"]
pdf = b"%PDF-1.4\n"; offsets = []
for i, body in enumerate(objs, 1):
    offsets.append(len(pdf)); pdf += b"%d 0 obj\n" % i + body + b"\nendobj\n"
xref = len(pdf)
pdf += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1) + b"".join(b"%010d 00000 n \n" % o for o in offsets)
pdf += b"trailer\n<</Size %d/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, xref)
(root / "tour-doc.pdf").write_bytes(pdf)
PY
HAS_VIDEO=0
if command -v ffmpeg >/dev/null && ffmpeg -v error -f lavfi -i "testsrc=size=1280x720:rate=30:duration=12" \
    -f lavfi -i "sine=frequency=440:duration=12" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -b:a 96k \
    -shortest "$tmp/tour-clip.mp4"; then
    HAS_VIDEO=1
else
    echo "SKIP video screens (no ffmpeg on the host, or it cannot make the clip)"
fi
a shell "rm -rf $TOUR; mkdir -p $TOUR"
a push "$tmp/." "$TOUR/" >/dev/null
sums() { a shell "cd $TOUR && md5sum tour-*" | tr -d '\r'; }
SUMS_BEFORE=$(sums)
check_or_abort "the test files are on the device" test "$(grep -c . <<<"$SUMS_BEFORE")" -ge 4

wake; grant; a logcat -b crash -c

# --- helpers to reach screens
# folder DIR [FILE]: the folder in Ordo's file list in a fresh process.
folder() {
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -d "file://$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    guard
    # A landscape phone shows about three rows: FILE is scrolled to (tour-note.txt and tour-song.wav sort last).
    wait_on filelist.FileListActivity 8 && { [ -z "${2:-}" ] || { ui wait nameText 10 >/dev/null && find_row "$2"; }; }
}
# viewer ACTIVITY MIME FILE: a VIEW intent for one of the test files, straight to the viewer.
viewer() {
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -d "file://$TOUR/$3" -t "$2" \
        -n "$PKG/me.zhanghai.android.files.$1" >/dev/null
    guard
    wait_on "$1" 8
}
# The side menu's tool entries sit at its end; the entry is tapped only when it lies fully between the status bar
# and the navigation bar (as in e2e/drawer.sh).
menu_scroll() { a shell input swipe $((W / 6)) $((H * $1 / 100)) $((W / 6)) $((H * $2 / 100)) 400; sleep 1; }
tap_entry() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds "$1" titleText | head -1)
    [ -n "${y2:-}" ] && [ "$y1" -ge "$TOP" ] && [ "$y2" -le "$NAV" ] || return 1
    a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 1.2
}
open_drawer() { launch; ui tap menuButton >/dev/null 2>&1; eventually 4 ui visible navigationFragment; }
# tool ENTRY ACTIVITY: ENTRY of the side menu, and that screen in front.
tool() {
    local i
    open_drawer || return 1
    menu_scroll 30 80; menu_scroll 30 80
    for i in $(seq 1 16); do
        tap_entry "$1" && { wait_on "$2" 8; return; }
        menu_scroll 65 50
    done
    return 1
}
paused() { media_key PAUSE 2 || true; }

# --- the screens, one function each; every one rebuilds its own state
s_home_top() { launch; on home.HomeActivity; }
s_home_bottom() { on home.HomeActivity || launch; local i; for i in 1 2 3 4 5 6 7 8; do scroll_in up scrollView || break; done; on home.HomeActivity; }
s_drawer() { open_drawer; }
s_filelist() { folder "$DOWNLOAD" && ui see toolbar; }
s_selection() { folder "$TOUR" tour-note.txt && ui longtap tour-note.txt nameText >/dev/null && ui see selectionMoreButton; }
# The row's own menu button: the one whose centre lies inside the row of the file name (the first menuButton belongs
# to tour-clip.mp4, which sorts first).
row_menu() {
    local y1 y2 bx1 by1 bx2 by2
    read -r _ y1 _ y2 < <(ui bounds "$1" nameText | head -1)
    [ -n "${y2:-}" ] || return 1
    while read -r bx1 by1 bx2 by2; do
        if [ $(((by1 + by2) / 2)) -ge "$y1" ] && [ $(((by1 + by2) / 2)) -le "$y2" ]; then
            a shell input tap $(((bx1 + bx2) / 2)) $(((by1 + by2) / 2)); sleep 1
            return 0
        fi
    done < <(ui bounds menuButton)
    return 1
}
# A phone's row menu is taller than the screen: Rename is always in view, Properties may need a scroll.
s_rowmenu() { folder "$TOUR" tour-note.txt && row_menu tour-note.txt && ui see "Umbenennen|Rename"; }
s_properties() {
    folder "$TOUR" tour-note.txt && row_menu tour-note.txt && scroll_to "$PROPERTIES" 6 >/dev/null && ui tap "$PROPERTIES" >/dev/null &&
        ui see "Allgemein|Basic" && ui see "Prüfsummen|Checksums"
}
s_sort() {
    folder "$TOUR" tour-note.txt || return 1
    ui tap action_view_sort >/dev/null 2>&1 ||
        { ui tap "Weitere Optionen|More options" >/dev/null && ui tap "Anzeigen und Sortieren|View and sort" >/dev/null; }
    ui see "Ordner zuerst|Folders first"
}
s_create() {
    folder "$TOUR" tour-note.txt && ui tap sd_main_fab >/dev/null && ui tap "Datei|File" >/dev/null &&
        ui see "Neue Datei|New file"
}
s_settings() { a shell am force-stop "$PKG"; a shell am start -W -n "$PKG/$SETTINGS" >/dev/null; guard; ui see "$APPEARANCE"; }
s_appearance() { s_settings && ui tap "$APPEARANCE" >/dev/null && { ui see "$NIGHT_TITLE" || scroll_to "$NIGHT_TITLE"; }; }
s_apps() { tool "Apps" apps.AppsActivity && ui wait nameText 20 >/dev/null; }
s_app_detail() { s_apps && ui tap nameText >/dev/null && ui see "App-Info|App info"; }
s_analysis() { tool "Speicher analysieren|Analyze storage" analysis.AnalysisActivity && ui wait usageHero 120 >/dev/null && sleep 2; }
s_music_library() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/me.zhanghai.android.files.viewer.audio.MusicLauncherActivity" >/dev/null; guard
    wait_on viewer.audio.MusicLauncherActivity 10 && ui see tabs
}
s_music_player() {
    folder "$TOUR" tour-song.wav && ui tap tour-song.wav >/dev/null && wait_on viewer.audio.AudioPlayerActivity 8 &&
        { paused; ui see actionSound; }
}
s_klang() { s_music_player && ui tap actionSound >/dev/null && ui see equalizerEnabled && sleep 1.5; }
s_video_library() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/me.zhanghai.android.files.viewer.video.VideoLauncherActivity" >/dev/null; guard
    wait_on viewer.video.VideoLauncherActivity 10 && ui see actionSettings
}
s_video_player() {
    folder "$TOUR" tour-clip.mp4 && ui tap tour-clip.mp4 >/dev/null && wait_on viewer.video.VideoPlayerActivity 8 &&
        { sleep 1.5; paused; }
}
# The image viewer hides its bars and gave an empty UI dump on the Tab S9 Ultra: the activity in front is the check.
s_image() { viewer viewer.image.ImageViewerActivity image/png tour-picture.png && sleep 1.5; }
s_pdf() { viewer viewer.pdf.PdfViewerActivity application/pdf tour-doc.pdf && sleep 2; }
s_text() { viewer viewer.text.TextEditorActivity text/plain tour-note.txt && ui see textEdit; }
# The first screen only: Tresor locks itself when it stops, so this is always the locked view. A system unlock prompt
# in front is cancelled with Back (never answered); a picture is taken only while the locked view is on screen.
s_vault() {
    tool "Tresor|Vault" vault.VaultActivity || return 1
    sleep 1.5
    ui has unlockButton || { back 1; }
    ui see unlockButton
}

N=0
THEME=""
# screen NAME FUNCTION: "<NAME> opens", then the picture (the number is the same in both passes).
screen() {
    local file
    N=$((N + 1)); file="$SHOTS/$(printf %02d "$N")-$1-$THEME.png"
    rm -f "$file"
    if check "$1 opens ($THEME)" "$2"; then
        sleep 0.5 # deliberate: the last frame of a transition must be over before the picture
        screenshot "$file" >/dev/null
        check "$1 picture saved ($THEME)" test -s "$file"
    fi
}

tour() {
    N=0
    screen home-top s_home_top
    screen home-bottom s_home_bottom
    screen drawer s_drawer
    screen filelist s_filelist
    screen selection s_selection
    screen rowmenu s_rowmenu
    screen properties s_properties
    screen sort-sheet s_sort
    screen create-dialog s_create
    screen settings s_settings
    screen appearance s_appearance
    screen apps s_apps
    screen app-detail s_app_detail
    screen analysis s_analysis
    screen music-library s_music_library
    screen music-player s_music_player
    screen klang-sheet s_klang
    if [ "$HAS_VIDEO" = 1 ]; then
        screen video-library s_video_library
        screen video-player s_video_player
    else
        N=$((N + 2))
    fi
    screen image-viewer s_image
    screen pdf-viewer s_pdf
    screen text-editor s_text
    screen vault-entry s_vault
    echo "SKIP onboarding (not exported and shown once: opening it needs the app's data reset)"
}

# --- read the night mode, then one pass per theme
check_or_abort "the night mode dialog opens" open_night
# Size and bars only now, with Ordo in front: a phone's launcher is held upright, so read before Ordo it gave portrait
# on a landscape run, and the side menu's swipes then went below the screen (A15 landscape, 16.12.2026).
read -r W H < <(screen_size)
if [ "$W" -gt "$H" ]; then ORIENT=landscape; else ORIENT=portrait; fi
SHOTS=${E2E_SHOTS:-$HOME/.cache/ordo-e2e/shots/${SERIAL//[^A-Za-z0-9._-]/_}-$ORIENT}
mkdir -p "$SHOTS" || { echo "ABORT: cannot create $SHOTS"; exit 1; }
echo "INFO pictures go to $SHOTS ($ORIENT)"
NAV=$(a shell dumpsys window | grep -m1 -oE "type=navigationBars frame=\[0,[0-9]+\]\[$W,$H\]" | sed -E 's/.*\[0,([0-9]+)\].*/\1/')
NAV=${NAV:-$H}
TOP=$(a shell dumpsys window | grep -m1 -oE "type=statusBars frame=\[0,0\]\[$W,[0-9]+\]" | sed -E 's/.*,([0-9]+)\]$/\1/')
TOP=${TOP:-0}
NIGHT_BEFORE=$(night_selected) || { fail "night mode has a selected option"; NIGHT_BEFORE=""; }
back
[ -n "$NIGHT_BEFORE" ] || finish
echo "INFO night mode before: $NIGHT_BEFORE"
for pass in light dark; do
    THEME=$pass
    NIGHT_CHANGED=1
    if [ "$pass" = light ]; then target=$NIGHT_OFF; else target=$NIGHT_ON; fi
    check_or_abort "night mode is set for the $pass pass" set_night "$target"
    tour
done
a shell am force-stop "$PKG"
check "the test files are unchanged (MD5)" test "$(sums)" = "$SUMS_BEFORE"
check "the tour left at least 20 pictures" test "$(ls "$SHOTS" | grep -c '\.png$')" -ge 20
finish
