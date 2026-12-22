#!/bin/bash
# Picking a file for another app (an upload in the browser: the system picker's "Open from" list hands over to Ordo):
# Ordo opens in pick mode without asking for notifications, and tapping a file returns it and closes Ordo.
# Usage: e2e/pick-file.sh <serial>
. "$(dirname "$0")/lib.sh" "$1"
DIR=/storage/emulated/0/ordo-e2e-pick
wake; grant
a shell "rm -rf $DIR; mkdir -p $DIR"
wav=$(mktemp --suffix=.wav)
python3 - "$wav" <<'PY'
import struct, sys, io, wave
buf = io.BytesIO()
with wave.open(buf, "wb") as out:
    out.setnchannels(2); out.setsampwidth(2); out.setframerate(44100)
    out.writeframes(struct.pack("<hh", 0, 0) * 4410)
open(sys.argv[1], "wb").write(buf.getvalue())
PY
push_checked "$wav" "$DIR/upload-test.wav"; rc=$?; rm -f "$wav"
[ $rc = 0 ] || exit 1
# Revoked for the check below and given back at the end, whatever kind of device: a suite that came after this one
# met the notification question on a real device (21.11.2026).
had=$(a shell dumpsys package "$PKG" | grep -m1 -o "POST_NOTIFICATIONS: granted=true")
clean_up() {
    a shell "rm -rf $DIR"
    [ -z "$had" ] || a shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
    grant
}
trap clean_up EXIT
a shell pm revoke "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
a shell am force-stop "$PKG"
a shell am start -W -a android.intent.action.GET_CONTENT -c android.intent.category.OPENABLE -t "audio/*" \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
sleep 3
focus() { a shell dumpsys window | grep -m1 mCurrentFocus; }
no_prompt() { ! focus | grep -q GrantPermissions; }
ordo_closed() { ! focus | grep -q "$PKG/"; }
if ! wait_on filelist.FileListActivity 6 || ! ui has "Datei wählen|Select a file"; then
    fail "Ordo opens in pick mode"; finish
fi
pass "Ordo opens in pick mode"
check_or_abort "no notification prompt while picking" no_prompt
if ! scroll_to ordo-e2e-pick || ! ui tap ordo-e2e-pick >/dev/null 2>&1 || ! scroll_to upload-test.wav; then
    fail "the test file is offered"; finish
fi
pass "the test file is offered"
if ! ui tap upload-test.wav >/dev/null || ! eventually 5 ordo_closed; then
    fail "picking the file closes Ordo"; finish
fi
pass "picking the file closes Ordo"
finish
