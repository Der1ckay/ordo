#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# Archives from start to end, WRITES: /storage/emulated/0/ordo-e2e-archive/src holds ordo-a.txt, ordo-b.bin (100 KiB
# of random bytes), ordo-sub/ordo-c.txt and a ready ordodup.zip; the folder is removed at the end. The three sources
# are selected and compressed through "Compress" (CreateArchiveDialogFragment) as .zip, .tar.xz (the phone is rotated
# while the dialog is open) and .7z, and as a .zip with a password. Each archive is read on the host (zipfile, tarfile,
# 7z when installed): the magic bytes, the three members, the bytes of each member. Then it is extracted through
# "Extract" + "Extract here" into an empty folder, and every extracted file has the MD5 of its source.
# Also: the .zip is opened as a folder (members listed, a subfolder entered, Back walks out again).
# Careless paths in the dialog: empty name, spaces only, "a/b", a name that exists (ordodup: the old ZIP keeps its
# MD5), Cancel, Back with the keyboard up, an empty password for a password-protected ZIP to extract, the wrong
# password (the dialog asks again; once after rotating), Cancel in it (no wrong file stays under a final name),
# the right password after the wrong one. The type ordo remembers is put back to .zip by the last archive made.
# What is not checked here: extracting into a full disk (archive-extract-full.sh).
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-archive
SRC=$DIR/src
PW=ordo-e2e-secret
tmp=$(mktemp -d)
rot_acc=$(a shell settings get system accelerometer_rotation | tr -d '\r')
rot_user=$(a shell settings get system user_rotation | tr -d '\r')
rot_save # rotate_other/rotate_back turn from the orientation the run starts in (a landscape phone included)
cleanup() {
    a shell settings put system user_rotation "${rot_user:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${rot_acc:-1}" >/dev/null 2>&1
    a shell am force-stop "$PKG" >/dev/null 2>&1
    a shell "rm -rf $DIR"
    rm -rf "$tmp"
}
trap cleanup EXIT

dmd5() { a shell "md5sum $1" 2>/dev/null | tr -d '\r' | cut -d' ' -f1; }
magic() { a shell "head -c $2 $1 | od -An -tx1" | tr -d ' \r\n'; }
# stray: names in the folder that no step of this suite creates (a keyboard that changed the typed name leaves one).
stray() { listing | grep -vxE 'ordo-a\.txt|ordo-b\.bin|ordo-sub|ordodup\.zip|ordo-pack\.(zip|tar\.xz|7z)|ordo-pw\.zip|out-(zip|txz|sevenz|pw|pw2)'; }
listing() { a shell "ls -A $SRC" | tr -d '\r' | sort; }
# Back, never Escape: the Samsung keyboard does not consume Escape, so it cancelled the dialog (ime_off in lib.sh).
hide_ime() { ime_off; }
open_dir() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui wait "${2:-ordo-sub}" 10 || scroll_to "${2:-ordo-sub}" 6 # a phone shows only part of the folder
    # A copy another suite left pending keeps its paste bar, and a tap on a row then opens instead of selecting.
    if ui has action_paste; then ui tap "Schließen|Close" >/dev/null; sleep 0.5; fi
    ui has "${2:-ordo-sub}"
}
# The list runs on under the selection bar: after a rotation a row's centre can sit on the bar, and a tap there hits
# Copy. Rows are tapped only above the bar, the list is pushed up once when needed.
above_bar() {
    local top y
    top=$(ui bounds selectionBar 2>/dev/null | awk '{print $2; exit}')
    y=$(ui bounds "$1" nameText 2>/dev/null | awk '{print int(($2 + $4) / 2); exit}')
    [ -n "$y" ] && [ "$y" -lt "${top:-99999}" ]
}
tap_row() { above_bar "$1" || { scroll_in up >/dev/null; sleep 0.5; above_bar "$1"; } && ui tap "$1" nameText >/dev/null; }
# Without the selection a tap opens the row: ordo-b.bin went to "Open with" when the long tap missed (A15, 15.12.2026).
select_sources() {
    find_row ordo-a.txt && ui longtap ordo-a.txt nameText >/dev/null && ui see selectionMoreButton || return 1
    sleep 0.8
    find_row ordo-b.bin && tap_row ordo-b.bin && find_row ordo-sub && tap_row ordo-sub && ui see selectionMoreButton
}
open_dialog() {
    ui tap selectionMoreButton >/dev/null; sleep 1.2
    more_entry "Komprimieren|Compress" >/dev/null
    ui tap "Komprimieren|Compress" >/dev/null
    # The name field opens with the keyboard; on a landscape phone it is full screen and takes the tap on a type radio.
    ui see nameEdit && hide_ime
}
# The name field is prefilled with the parent folder's name: always cleared first. "%s" is a space ("input text" refuses
# a text of only blanks). lib.sh's type_name reads the field back.
enter_name() { ui tap nameEdit >/dev/null; clear_field; [ -z "$1" ] || type_name "$1"; }
# fresh_dialog: the open dialog closed with Cancel and a new one opened, so each refusal starts from a clean dialog.
fresh_dialog() {
    hide_ime; ui tap button2 >/dev/null; eventually 6 dialog_gone || return 1
    ui has selectionMoreButton >/dev/null || select_sources >/dev/null
    open_dialog && ui tap zipRadio >/dev/null
}
dialog_gone() { ! ui has nameEdit; }
# make_archive RADIO NAME [PASSWORD]: selection, dialog, type, password, name, Enter. The password field has no Enter
# action of its own, so it is typed first and the name last.
make_archive() {
    open_dir "$SRC" && select_sources && open_dialog || return 1
    ui tap "$1" >/dev/null
    if [ -n "${3:-}" ]; then ui tap passwordEdit >/dev/null; a shell input text "$3"; hide_ime; fi
    enter_name "$2"
    hide_ime; ui tap button1 >/dev/null
    eventually 10 dialog_gone || return 1
    ! stray | grep -q .
}
# extract_into ARCHIVE OUTDIR: the archive is on the clipboard as an extract job; the folder is entered and pasted into.
extract_into() {
    ui has autofill_save_no && ui tap autofill_save_no >/dev/null # a Samsung Pass prompt
    open_dir "$SRC" "$1" || return 1
    ui longtap "$1" >/dev/null; sleep 0.8
    ui tap selectionMoreButton >/dev/null; sleep 1.2
    more_entry "Extrahieren|Extract" >/dev/null
    ui tap "Extrahieren|Extract" >/dev/null; sleep 1
    find_row "$2" && tap_row "$2"; sleep 1.2
    ui see "Hier entpacken|Extract here" && ui tap "Hier entpacken|Extract here" >/dev/null
}
# Every source found once under OUT, byte for byte.
out_equal() {
    local f n p
    for f in ordo-a.txt:$ma ordo-b.bin:$mb ordo-c.txt:$mc; do
        n=$(a shell "find $1 -type f -name ${f%%:*}" | tr -d '\r' | grep -c .)
        [ "$n" = 1 ] || return 1
        p=$(a shell "find $1 -type f -name ${f%%:*}" | tr -d '\r' | head -1)
        [ "$(dmd5 "$p")" = "${f##*:}" ] || return 1
    done
}
# No file under OUT carries a source's name with other bytes (a wrong password must not leave garbage behind).
out_no_garbage() {
    local f p
    for f in ordo-a.txt:$ma ordo-b.bin:$mb ordo-c.txt:$mc; do
        for p in $(a shell "find $1 -type f -name ${f%%:*}" | tr -d '\r'); do [ "$(dmd5 "$p")" = "${f##*:}" ] || return 1; done
    done
}
close_job_error() {
    local i
    for i in 1 2 3; do
        guard
        ui has "Abbrechen|Cancel" button2 && ui tap "Abbrechen|Cancel" button2 >/dev/null ||
            { ui has "Überspringen|Skip" && ui tap "Überspringen|Skip" >/dev/null; } || break
        sleep 1
    done
}
# host_check KIND FILE [PASSWORD]: the members and their bytes, read with the host's own tools.
host_check() {
    case $1 in
    zip) python3 - "$2" "$tmp/src" "${3:-}" <<'PY'
import hashlib, sys, zipfile
path, src, pw = sys.argv[1:4]
z = zipfile.ZipFile(path)
names = z.namelist()
if pw:
    assert all(i.flag_bits & 1 for i in z.infolist() if not i.is_dir()), "members are not encrypted"
    sys.exit(0)
assert z.testzip() is None
for want in ("ordo-a.txt", "ordo-b.bin", "ordo-sub/ordo-c.txt"):
    hits = [n for n in names if n.endswith(want)]
    assert len(hits) == 1, (want, names)
    assert z.read(hits[0]) == open(f"{src}/{want.split('/')[-1]}", "rb").read(), want
PY
    ;;
    tar.xz) python3 - "$2" "$tmp/src" <<'PY'
import sys, tarfile
path, src = sys.argv[1:3]
t = tarfile.open(path, "r:xz")
names = t.getnames()
for want in ("ordo-a.txt", "ordo-b.bin", "ordo-c.txt"):
    hits = [m for m in t.getmembers() if m.isfile() and m.name.endswith(want)]
    assert len(hits) == 1, (want, names)
    assert t.extractfile(hits[0]).read() == open(f"{src}/{want}", "rb").read(), want
PY
    ;;
    7z) if command -v 7z >/dev/null; then
            local d; d=$(mktemp -d -p "$tmp") && 7z x -y -o"$d" "$2" >/dev/null &&
                for f in ordo-a.txt ordo-b.bin ordo-c.txt; do
                    [ "$(find "$d" -type f -name $f | wc -l)" = 1 ] && cmp -s "$(find "$d" -type f -name $f)" "$tmp/src/$f" || return 1
                done
        else echo "SKIP no 7z on the host: the .7z members are only checked through Ordo's extraction"; fi ;;
    esac
}

mkdir -p "$tmp/src"
printf 'ordo e2e a %s\n' "$RANDOM$RANDOM" > "$tmp/src/ordo-a.txt"
head -c 102400 /dev/urandom > "$tmp/src/ordo-b.bin"
printf 'ordo e2e c %s\n' "$RANDOM$RANDOM" > "$tmp/src/ordo-c.txt"
printf 'old archive %s\n' "$RANDOM" > "$tmp/old.txt"
python3 - "$tmp" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1] + "/ordodup.zip", "w") as z:
    z.write(sys.argv[1] + "/old.txt", "old.txt")
PY
ma=$(md5sum < "$tmp/src/ordo-a.txt" | cut -d' ' -f1); mb=$(md5sum < "$tmp/src/ordo-b.bin" | cut -d' ' -f1)
mc=$(md5sum < "$tmp/src/ordo-c.txt" | cut -d' ' -f1); mdup=$(md5sum < "$tmp/ordodup.zip" | cut -d' ' -f1)
a shell "rm -rf $DIR; mkdir -p $SRC/ordo-sub $DIR/out"
a push "$tmp/src/ordo-a.txt" "$SRC/ordo-a.txt" >/dev/null
a push "$tmp/src/ordo-b.bin" "$SRC/ordo-b.bin" >/dev/null
a push "$tmp/src/ordo-c.txt" "$SRC/ordo-sub/ordo-c.txt" >/dev/null
a push "$tmp/ordodup.zip" "$SRC/ordodup.zip" >/dev/null
for d in zip txz sevenz pw pw2; do a shell "mkdir -p $SRC/out-$d"; done
check_or_abort "the sources are on the device byte for byte" \
    eval '[ "$(dmd5 $SRC/ordo-a.txt)" = "$ma" ] && [ "$(dmd5 $SRC/ordo-b.bin)" = "$mb" ] && [ "$(dmd5 $SRC/ordo-sub/ordo-c.txt)" = "$mc" ]'
export E2E_SEE=12
launch

# --- 1. The dialog, careless first (ZIP selected).
check_or_abort "the three sources are selected and the archive dialog opens" eval 'open_dir "$SRC" && select_sources && open_dialog'
guard
ui tap zipRadio >/dev/null
before=$(listing)
enter_name ""; hide_ime; ui tap button1 >/dev/null
check "an empty name is refused: the dialog stays and says so" eval 'ui see "Dateiname darf nicht leer sein|File name cannot be empty" && ui has nameEdit'
check "an empty name makes no hidden .zip (CreateArchiveDialogFragment adds the extension before the empty check)" \
    eval '[ "$(listing)" = "$before" ]'
check_or_abort "a fresh dialog opens (spaces)" fresh_dialog
enter_name "%s%s%s"; hide_ime; ui tap button1 >/dev/null
check "spaces only are refused the same way" eval 'ui see "Dateiname darf nicht leer sein|File name cannot be empty" && ui has nameEdit'
check "spaces only make no file" eval '[ "$(listing)" = "$before" ]'
check_or_abort "a fresh dialog opens (slash)" fresh_dialog
enter_name "a/b"; hide_ime; ui tap button1 >/dev/null
check "a name with a slash is refused" eval 'ui see "Ungültiger Dateiname|Invalid file name" && ui has nameEdit'
check "a name with a slash makes no file or folder" eval '[ "$(listing)" = "$before" ]'
check_or_abort "a fresh dialog opens (existing name)" fresh_dialog
check_or_abort "the existing name is typed as it is" enter_name "ordodup"; hide_ime; ui tap button1 >/dev/null
ui has autofill_save_no && ui tap autofill_save_no >/dev/null # a Samsung Pass save prompt, when it came
check "a name that exists is refused" eval 'ui see "Eine Datei mit diesem Namen existiert bereits|A file with this name already exists" && ui has nameEdit'
check "the existing ordodup.zip is untouched" eval '[ "$(dmd5 $SRC/ordodup.zip)" = "$mdup" ]'
check_or_abort "a fresh dialog opens (cancel)" fresh_dialog
enter_name "ordo-never"; hide_ime
ui tap button2 >/dev/null
check "Cancel closes the dialog" eventually 6 dialog_gone
check "Cancel makes no archive" eval '[ "$(listing)" = "$before" ]'
guard
# The selection survives a cancel; the second dialog is closed with Back (the keyboard takes the first one).
ui has selectionMoreButton >/dev/null || select_sources >/dev/null
check_or_abort "the dialog opens again" open_dialog
enter_name "ordo-never"
for i in 1 2 3; do dialog_gone && break; back 1; done
check "Back (keyboard first, then the dialog) closes it" eventually 6 dialog_gone
check "Back makes no archive" eval '[ "$(listing)" = "$before" ]'
guard

# --- 2. ZIP: create, host, open as folder, extract.
check_or_abort "a ZIP is made from the selection" make_archive zipRadio ordo-pack
guard
check_or_abort "ordo-pack.zip exists on disk" eventually 15 a shell "test -s $SRC/ordo-pack.zip"
check "it starts with the ZIP signature" eval '[ "$(magic $SRC/ordo-pack.zip 2)" = 504b ]'
a pull "$SRC/ordo-pack.zip" "$tmp/pack.zip" >/dev/null 2>&1
check "the host reads the ZIP: three members, bytes equal" host_check zip "$tmp/pack.zip"
check "the sources are untouched" eval '[ "$(dmd5 $SRC/ordo-b.bin)" = "$mb" ]'
check_or_abort "the ZIP opens as a folder" eval 'open_dir "$SRC" ordo-pack.zip && ui tap ordo-pack.zip >/dev/null && ui see ordo-a.txt'
check "the folder lists the three sources' names" eval 'ui has ordo-b.bin && ui has ordo-sub'
ui tap ordo-sub >/dev/null
check "a subfolder inside the ZIP opens" ui see ordo-c.txt
back 1.5
check "Back leaves the subfolder" ui see ordo-sub
back 1.5; back 1.5
# The folder runs past a phone's screen: the rows are scrolled to (A15, 15.12.2026).
check "Back leaves the ZIP for the folder it lies in" eval 'ui see "out-zip|out-txz|out-sevenz|out-pw|out-pw2" nameText && find_row ordo-pack.zip && find_row ordodup.zip'
guard
extract_into ordo-pack.zip out-zip
check "Extract here puts every file out with its MD5" eventually 30 out_equal "$SRC/out-zip"
check "the ZIP itself is unchanged by extracting" eval '[ "$(dmd5 $SRC/ordo-pack.zip)" = "$(md5sum < "$tmp/pack.zip" | cut -d" " -f1)" ]'
guard

# --- 3. tar.xz, with the phone turned while the dialog is open.
a shell settings put system accelerometer_rotation 0
open_dir "$SRC" >/dev/null; select_sources >/dev/null
check_or_abort "the dialog opens for .tar.xz" open_dialog
ui tap tarXzRadio >/dev/null
check ".tar.xz has no password field" eval '! ui has passwordEdit'
enter_name "ordo-pack"; hide_ime
rotate_other
check "rotating keeps the dialog open" ui see nameEdit
check "rotating keeps the typed name" ui has ordo-pack nameEdit
rotate_back
check "rotating back keeps the dialog" ui see nameEdit
hide_ime; ui tap button1 >/dev/null
check "the .tar.xz is made (the type survived the rotation)" eventually 20 a shell "test -s $SRC/ordo-pack.tar.xz"
check "it starts with the xz signature" eval '[ "$(magic $SRC/ordo-pack.tar.xz 6)" = fd377a585a00 ]'
a pull "$SRC/ordo-pack.tar.xz" "$tmp/pack.tar.xz" >/dev/null 2>&1
check "the host reads the tar.xz: three members, bytes equal" host_check tar.xz "$tmp/pack.tar.xz"
check "the ZIP of the same name was not replaced" eval '[ "$(magic $SRC/ordo-pack.zip 2)" = 504b ]'
guard
extract_into ordo-pack.tar.xz out-txz
check "a .tar.xz extracts with the MD5 of every source" eventually 30 out_equal "$SRC/out-txz"
guard

# --- 4. 7z.
check_or_abort "a 7z is made" make_archive sevenZRadio ordo-pack
check "ordo-pack.7z exists" eventually 20 a shell "test -s $SRC/ordo-pack.7z"
check "it starts with the 7z signature" eval '[ "$(magic $SRC/ordo-pack.7z 6)" = 377abcaf271c ]'
a pull "$SRC/ordo-pack.7z" "$tmp/pack.7z" >/dev/null 2>&1
check "the host reads the 7z: members equal" host_check 7z "$tmp/pack.7z"
guard
extract_into ordo-pack.7z out-sevenz
check "a .7z extracts with the MD5 of every source" eventually 30 out_equal "$SRC/out-sevenz"
guard

# --- 5. ZIP with a password; this one also puts the remembered type back to .zip.
check_or_abort "a ZIP with a password is made" make_archive zipRadio ordo-pw "$PW"
check "ordo-pw.zip exists" eventually 20 a shell "test -s $SRC/ordo-pw.zip"
a pull "$SRC/ordo-pw.zip" "$tmp/pw.zip" >/dev/null 2>&1
check "every member of it is encrypted (host)" host_check zip "$tmp/pw.zip" "$PW"
if command -v 7z >/dev/null; then
    check "the host opens it with the password" 7z t -p"$PW" "$tmp/pw.zip"
    check "the host cannot open it with a wrong one" eval '! 7z t -pwrong-pw-ordo "$tmp/pw.zip"'
fi
guard

# Extract it: empty password, wrong password (and rotate), Cancel; then again with wrong and right.
extract_into ordo-pw.zip out-pw
check_or_abort "the password dialog comes up" wait_on fileaction.ArchivePasswordDialogActivity 20
check "it asks for the ZIP" ui has "Passwort erforderlich|Password required"
ui tap button1 >/dev/null
check "an empty password is refused and the dialog stays" eval 'ui see "Passwort darf nicht leer sein|Password cannot be empty" && ui has passwordEdit'
ui tap passwordEdit >/dev/null; a shell input text "wrong-pw-ordo"; hide_ime
ui tap button1 >/dev/null
check "a wrong password asks again" eventually 20 eval 'on fileaction.ArchivePasswordDialogActivity && ui has passwordEdit'
rotate_other
check "rotating keeps the password dialog" eval 'on fileaction.ArchivePasswordDialogActivity && ui has passwordEdit'
rotate_back
ui tap button2 >/dev/null
check "Cancel ends the dialog" eventually 15 eval '! on fileaction.ArchivePasswordDialogActivity'
sleep 2; close_job_error; guard
check "no wrong file stands under a source's name" out_no_garbage "$SRC/out-pw"
check "the password ZIP is unchanged" eval '[ "$(dmd5 $SRC/ordo-pw.zip)" = "$(md5sum < "$tmp/pw.zip" | cut -d" " -f1)" ]'

extract_into ordo-pw.zip out-pw2
check_or_abort "the password dialog comes up again" wait_on fileaction.ArchivePasswordDialogActivity 20
ui tap passwordEdit >/dev/null; a shell input text "wrong-pw-ordo"; hide_ime; ui tap button1 >/dev/null
check_or_abort "a wrong password asks again" eventually 20 eval 'on fileaction.ArchivePasswordDialogActivity && ui has passwordEdit'
ui tap passwordEdit >/dev/null; clear_field; a shell input text "$PW"; hide_ime; ui tap button1 >/dev/null
check "the right password extracts every file with its MD5" eventually 40 out_equal "$SRC/out-pw2"
guard

# The AES ZIP as a folder: either the password is asked or the members are listed; nothing else may happen.
open_dir "$SRC" ordo-pw.zip >/dev/null
ui tap ordo-pw.zip >/dev/null
check "an AES ZIP opened as a folder lists its members or asks for the password" \
    eventually 20 eval 'ui has ordo-a.txt || on fileaction.ArchivePasswordDialogActivity'
if on fileaction.ArchivePasswordDialogActivity; then ui tap button2 >/dev/null; sleep 2; close_job_error; fi
guard
finish
