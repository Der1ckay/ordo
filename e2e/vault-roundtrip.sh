#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# The vault in a normal run, WRITES: creates /storage/emulated/0/ordo-e2e-vault-rt with one PNG (made on the host)
# and removes it at the end. The PNG is moved into the Tresor (first the question is cancelled, then it is confirmed
# with a double tap: exactly one entry arises), locked, unlocked, opened in Ordo's viewer, locked and unlocked again,
# and moved out again: it is back at its old path with the same MD5. Careless paths: Back while the unlock prompt
# is up (the Tresor stays locked and shows nothing, the button asks again), a wrong PIN (only with E2E_VAULT_PIN).
# On a debug build (run-as) every check also reads the Tresor's own folder: two files per entry, no PNG signature
# in the content file, nothing left in cache/vault-open, and the entries this run made are removed at the end even
# when the run is stopped half way.
# The prompt is the owner's: the test types into it only with E2E_VAULT_PIN=<the device's numeric PIN> (a test device;
# one wrong PIN is typed first, well below the system's lockout). With E2E_VAULT_HAND=1 instead it waits up to 90 s per
# unlock for the owner. With neither, only the Back check runs, with no file in the Tresor, and the rest is SKIP.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-vault-rt
IMG=ordo-e2e-vrt.png
PIN=${E2E_VAULT_PIN:-}
HAND=${E2E_VAULT_HAND:-}
tmp=$(mktemp -d)
RUNAS=0; is_debuggable && a shell "run-as $PKG true" >/dev/null 2>&1 && RUNAS=1
vault_ids() { a shell "run-as $PKG ls no_backup/vault 2>/dev/null" | tr -d '\r' | sort; }
base=; [ $RUNAS = 1 ] && base=$(vault_ids)
new_ids() { comm -13 <(echo "$base") <(vault_ids); }
cleanup() {
    a shell am force-stop "$PKG" >/dev/null 2>&1
    a shell "rm -rf $DIR"
    # Only what this run added to the Tresor: ids that were not there at the start.
    if [ $RUNAS = 1 ]; then
        local f; for f in $(new_ids); do a shell "run-as $PKG rm -f no_backup/vault/$f" >/dev/null 2>&1; done
    elif [ -n "${moved:-}" ] && [ -z "${restored:-}" ]; then
        echo "INFO $IMG may still be in the Tresor: restore it by hand"
    fi
    rm -rf "$tmp"
}
trap cleanup EXIT

# The prompt is a system window: Ordo has no focus while it is up. A transition (focus null) does not count.
prompt_showing() {
    local f; f=$(focus_window)
    [ -n "$f" ] && [[ $f != *mCurrentFocus=null* ]] && [[ $f != *"$PKG/"* ]]
}
vault_locked() { on vault.VaultActivity && ui has unlockButton; }
vault_unlocked() { on vault.VaultActivity && ! ui has unlockButton && ! prompt_showing; }
# Types the PIN (or waits for the owner) into the prompt that is up, and waits for the Tresor to open.
unlock_vault() {
    eventually 8 prompt_showing || return 1
    if [ -n "$PIN" ]; then
        sleep 1.5 # deliberate: the PIN pad takes its focus
        a shell input text "$PIN"; a shell input keyevent KEYCODE_ENTER
        eventually 25 vault_unlocked
    else
        echo "INFO unlock the Tresor by hand now (fingerprint or screen lock); waiting up to 90 s"
        eventually 90 vault_unlocked
    fi
}
open_vault() {
    launch
    scroll_to vaultCard 6 scrollView >/dev/null
    ui tap vaultCard >/dev/null
    wait_on vault.VaultActivity 6
}
# Rows with the test name in the Tresor's list.
rows_named() { ui texts | awk -F'|' -v n="$IMG" '$2 == "nameText" && $1 == n { c++ } END { print c + 0 }'; }

python3 - "$tmp/$IMG" <<'PY'
import os, struct, sys, zlib
# 64x64 noise: its MD5 differs on every run and its bytes cannot pass for ciphertext by accident.
w = h = 64
raw = b"".join(b"\x00" + os.urandom(3 * w) for _ in range(h))
def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                              + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))
PY
want=$(md5sum "$tmp/$IMG" | awk '{ print $1 }')

# --- 1. Back while the unlock prompt is up: no file is involved yet.
open_vault
check_or_abort "the Tresor screen opens" on vault.VaultActivity
if ui has "Richte zuerst eine Bildschirmsperre ein|Set up a screen lock first"; then
    echo "SKIP no screen lock on this device: the Tresor cannot be unlocked"
    finish
fi
check_or_abort "the unlock prompt comes up by itself" eventually 8 prompt_showing
a shell input keyevent KEYCODE_BACK
check "Back in the prompt leaves the Tresor locked on its own screen" eventually 8 vault_locked
check "a locked Tresor shows its locked title" ui has "Tresor ist gesperrt|Vault is locked" lockedTitle
check "a locked Tresor shows no list" ui has unlockButton
ui tap unlockButton >/dev/null
check "the unlock button asks again" eventually 8 prompt_showing
a shell input keyevent KEYCODE_BACK
check "Back a second time is the same" eventually 8 vault_locked

if [ -z "$PIN" ] && [ "$HAND" != 1 ]; then
    echo "SKIP the rest of the vault round trip (unlocking needs the owner: E2E_VAULT_PIN=<numeric PIN> or E2E_VAULT_HAND=1)"
    finish
fi

# --- 2. A wrong PIN, then the right unlock: the test's way to know it can open the Tresor before a file goes in.
if [ -n "$PIN" ] && [[ $PIN =~ ^[0-9]+$ ]]; then
    ui tap unlockButton >/dev/null
    if eventually 8 prompt_showing; then
        sleep 1.5
        a shell input text "${PIN%?}$(((${PIN: -1} + 1) % 10))"; a shell input keyevent KEYCODE_ENTER
        sleep 3 # deliberate: the system checks the PIN
        check "a wrong PIN does not open the Tresor" eval '! vault_unlocked'
        a shell input keyevent KEYCODE_BACK
        eventually 8 vault_locked >/dev/null
    else
        fail "the unlock button asks for the PIN (wrong-PIN check)"
    fi
elif [ -n "$PIN" ]; then
    echo "SKIP wrong PIN (E2E_VAULT_PIN is not numeric: a wrong one cannot be made from it)"
fi
ui tap unlockButton >/dev/null
check_or_abort "the right unlock opens the Tresor" unlock_vault
guard

# --- 3. Into the Tresor: cancel first, then confirm with a double tap.
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/$IMG" "$DIR/$IMG" >/dev/null
check_or_abort "the test file is on the device byte for byte" eval '[ "$(a shell "md5sum $DIR/$IMG" | cut -d" " -f1)" = "$want" ]'
launch
a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
check_or_abort "the test folder opens" ui wait "$IMG" 10; guard
move_to_vault() {
    ui longtap "$IMG" >/dev/null; sleep 1
    ui tap selectionMoreButton >/dev/null; sleep 1.2
    more_entry "In den Tresor|Move to vault" >/dev/null
    ui tap "In den Tresor|Move to vault" >/dev/null
    ui see button1
}
check_or_abort "the vault question opens" move_to_vault
ui tap button2 >/dev/null; sleep 1.5
check "cancelling the question leaves the file where it was" eval '[ "$(a shell "md5sum $DIR/$IMG" | cut -d" " -f1)" = "$want" ]'
if [ $RUNAS = 1 ]; then check "cancelling puts nothing into the Tresor" eval '[ -z "$(new_ids)" ]'; fi
# The selection stays after a cancel: the second question comes from the same menu.
ui has selectionMoreButton >/dev/null || ui longtap "$IMG" >/dev/null
ui tap selectionMoreButton >/dev/null; sleep 1.2
more_entry "In den Tresor|Move to vault" >/dev/null
ui tap "In den Tresor|Move to vault" >/dev/null
check_or_abort "the vault question opens again" ui see button1
read -r x1 y1 x2 y2 < <(ui bounds "Verschieben|Move" button1 | head -1)
[ -n "${y2:-}" ] || { fail "the confirm button has no bounds"; finish; }
moved=1
# Two taps in one shell call: the second one comes before the dialog is gone.
a shell "input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))"
check "the file left its folder" eventually 20 eval '! a shell "test -e $DIR/$IMG"'
guard
if [ $RUNAS = 1 ]; then
    sleep 2 # deliberate: a second job, if the double tap had started one, would be done by now
    ids=$(new_ids)
    check "a double tap makes one entry: a content file and its info file" test "$(grep -c . <<<"$ids")" = 2
    content=$(grep -v '\.info$' <<<"$ids" | head -1)
    check "the content file is not the PNG (no signature at its start)" \
        eval '[ -n "$content" ] && [ "$(a shell "run-as $PKG head -c 4 no_backup/vault/$content | od -An -tx1" | tr -d " \r\n")" != 89504e47 ]'
    check "no temp file is left in the Tresor" eval '! grep -q "tmp$" <<<"$ids"'
fi

# --- 4. In the Tresor: lock, unlock, open.
open_vault; guard
check_or_abort "the Tresor unlocks again after the file went in" unlock_vault; guard
check_or_abort "the file is listed" ui wait "$IMG" 10
check "the file is listed once" test "$(rows_named)" = 1
ui tap "Tresor sperren|Lock vault" >/dev/null
check "Lock vault locks it" eventually 8 vault_locked
check "a locked Tresor lists no file" eval '! ui has "$IMG"'
if [ $RUNAS = 1 ]; then check "locking keeps the entry on disk" eval '[ "$(new_ids | grep -c .)" = 2 ]'; fi
ui tap unlockButton >/dev/null
check_or_abort "it unlocks again" unlock_vault; guard
check_or_abort "the file is listed again" ui wait "$IMG" 10
ui tap "$IMG" nameText >/dev/null
check "the PNG opens in Ordo's viewer" wait_on viewer.image.ImageViewerActivity 8
sleep 2; guard
if [ $RUNAS = 1 ]; then
    check "opening wrote no plaintext copy into cache/vault-open" \
        eval '[ -z "$(a shell "run-as $PKG ls cache/vault-open 2>/dev/null" | tr -d "\r")" ]'
fi
back 1.5
check "Back from the viewer is the unlocked Tresor" eventually 8 eval 'on vault.VaultActivity && ui has "$IMG"'

# --- 5. Out of the Tresor: same path, same bytes.
ui longtap "$IMG" nameText >/dev/null; sleep 1
check_or_abort "the row is selected and the bar offers Restore" ui see restoreButton
ui tap restoreButton >/dev/null
check "the file is back at its old path" eventually 30 a shell "test -f $DIR/$IMG"
check "it has the same MD5" eval '[ "$(a shell "md5sum $DIR/$IMG" | cut -d" " -f1)" = "$want" ]'
restored=1
check "the list no longer shows it" ui waitgone "$IMG" 15
if [ $RUNAS = 1 ]; then check "the Tresor's folder is as it was" eventually 15 eval '[ -z "$(new_ids)" ]'; fi
finish
