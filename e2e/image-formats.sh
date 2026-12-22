#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=1800
# Format matrix for pictures, WRITES: copies the picture test library (IMAGE_CORPUS, default ~/ordo-corpus/bilder, built
# by utils/image-corpus.sh) to /storage/emulated/0/ordo-e2e-imgfmt and removes it again. Each file is opened in Ordo's
# image viewer: it passes when the picture shows and no error text appears within 20 s. A screenshot of every file goes
# to SHOTS (default /tmp/image-formats-<serial>) for the eye check (EXIF rotation, colours, animation).
. "$(dirname "$0")/lib.sh" "$@"
CORPUS=${IMAGE_CORPUS:-$HOME/ordo-corpus/bilder}
SHOTS=${SHOTS:-/tmp/image-formats-${SERIAL//[^A-Za-z0-9]/_}}
DIR=/storage/emulated/0/ordo-e2e-imgfmt
VIEWER=me.zhanghai.android.files.viewer.image.ImageViewerActivity
[ -d "$CORPUS" ] || { echo "SKIP picture format matrix (no library at $CORPUS; run utils/image-corpus.sh)"; exit 0; }
trap 'a shell am force-stop "$PKG"; a shell "rm -rf $DIR"' EXIT
mkdir -p "$SHOTS"

mime() {
    case "${1,,}" in
        *.jpg | *.jpeg) echo image/jpeg ;; *.png) echo image/png ;; *.webp) echo image/webp ;;
        *.avif) echo image/avif ;; *.jxl) echo image/jxl ;; *.heic) echo image/heic ;;
        *.dng) echo image/x-adobe-dng ;; *.cr2) echo image/x-canon-cr2 ;; *.cr3) echo image/x-canon-cr3 ;;
        *.nef) echo image/x-nikon-nef ;; *.arw) echo image/x-sony-arw ;; *.raf) echo image/x-fuji-raf ;;
        *.orf) echo image/x-olympus-orf ;; *.rw2) echo image/x-panasonic-rw2 ;; *) echo 'image/*' ;;
    esac
}
# 0 = the picture shows, 1 = the error text is up, 2 = still loading.
state() {
    local t
    t=$(ui texts)
    grep -q "|errorText|" <<< "$t" && return 1
    grep -q "|progress|" <<< "$t" && return 2
    # The picture views carry no text, so ui.py does not list them: the viewer's toolbar is up, without error or
    # spinner, means it shows.
    grep -qE "^\|\|(Nach oben|Navigate up)$" <<< "$t" && return 0
    return 2
}
shows() {
    local end=$((SECONDS + 20)) s
    while :; do
        state; s=$?
        [ $s = 2 ] || return $s
        [ $SECONDS -ge $end ] && return 2
        sleep 1
    done
}

wake
grant
a logcat -b crash -c
a shell "rm -rf $DIR; mkdir -p $DIR"
for f in "$CORPUS"/*; do
    name=$(basename "$f")
    case "$name" in SOURCES.md | SHA256SUMS) continue ;; esac
    a push "$f" "$DIR/$name" >/dev/null
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR/$name" -t "$(mime "$name")" -n "$PKG/$VIEWER" >/dev/null
    sleep 1
    guard
    shows; s=$?
    screenshot "$SHOTS/$name.png" >/dev/null || true
    case $s in
        0) pass "$name shows" ;;
        1) fail "$name shows (error: $(ui texts | grep "|errorText|" | cut -d'|' -f1 | cut -c1-120))" ;;
        *) fail "$name shows (still loading after 20 s)" ;;
    esac
    a shell "rm -f '$DIR/$name'"
done
check "no crash" eval '[ "$(crashes)" = 0 ]'
finish
