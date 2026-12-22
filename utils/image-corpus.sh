#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Builds the picture test library for e2e/image-formats.sh in DIR (default ~/ordo-corpus/bilder), host side only.
# Made here from ffmpeg's own test pattern (no outside content): JPEG with EXIF rotation, PNG 8 and 16 bit, AVIF,
# JPEG XL, WebP still and animated, APNG, a 50-MP JPEG. Downloaded: RAW samples from raw.pixls.us (CC0 per sample page)
# and libheif's example.heic. No private photos. Writes SOURCES.md and SHA256SUMS. Needs ffmpeg, python3 with PIL, curl.
# Ultra HDR JPEGs only with google/libultrahdr's ultrahdr_app (UHDR_APP, default ~/src/libultrahdr/build/ultrahdr_app).
set -euo pipefail
DIR=${1:-$HOME/ordo-corpus/bilder}
mkdir -p "$DIR"
cd "$DIR"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
pattern() { echo "testsrc2=size=$1:rate=1:duration=1"; }

ff -f lavfi -i "$(pattern 4000x3000)" -frames:v 1 -q:v 3 jpeg-4000x3000.jpg
# Stored sideways with orientation 6: the viewer has to turn it upright (wide picture, not tall).
python3 - <<'EOF'
from PIL import Image
im = Image.open("jpeg-4000x3000.jpg").rotate(90, expand=True)
exif = Image.Exif()
exif[0x0112] = 6
im.save("jpeg-exif-orientation-6.jpg", quality=90, exif=exif)
EOF
ff -f lavfi -i "$(pattern 8192x6144)" -frames:v 1 -q:v 4 jpeg-50mp-8192x6144.jpg
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 png-8bit.png
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -pix_fmt rgb48be png-16bit.png
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -c:v libaom-av1 -still-picture 1 -crf 30 avif-8bit.avif
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -c:v libaom-av1 -still-picture 1 -pix_fmt yuv420p10le -crf 30 avif-10bit.avif
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -c:v libjxl -distance 1 jxl.jxl
ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -c:v libwebp -quality 85 webp-still.webp
ff -f lavfi -i "testsrc2=size=640x360:rate=10:duration=3" -c:v libwebp_anim -loop 0 webp-animated.webp
ff -f lavfi -i "testsrc2=size=640x360:rate=10:duration=3" -plays 0 -f apng apng-animated.png

UHDR_APP=${UHDR_APP:-$HOME/src/libultrahdr/build/ultrahdr_app}
if [ -x "$UHDR_APP" ]; then
    # The same pattern as PQ with SDR white at 203 nit (barely brighter) and at 1000 nit (clearly HDR on HDR screens).
    for nit in 203 1000; do
        ff -f lavfi -i "$(pattern 1920x1080)" -frames:v 1 -pix_fmt p010le -f rawvideo -vf \
            "zscale=transfer=smpte2084:primaries=bt2020:matrix=bt2020nc:transferin=bt709:primariesin=bt709:matrixin=bt709:npl=$nit" \
            hdr.p010
        "$UHDR_APP" -m 0 -p hdr.p010 -w 1920 -h 1080 -a 0 -C 2 -t 2 -z "ultrahdr-${nit}nit.jpg" >/dev/null
        rm -f hdr.p010
    done
else
    echo "no ultrahdr_app: Ultra HDR files left out" >&2
fi

get() { [ -s "$2" ] || curl -fsSL --retry 2 -o "$2" "$1"; }
R=https://raw.pixls.us/data
get "$R/Google/Pixel%208%20Pro/PXL_20240415_103400204.RAW-02.ORIGINAL.dng" raw-google-pixel8pro.dng
get "$R/Apple/iPhone%20XS/IMG_1105.dng" raw-apple-iphonexs.dng
get "$R/Sony/ZV-E10/DSC00002.ARW" raw-sony-zve10.arw
get "$R/Canon/EOS%2080D/IMG_0096.CR2" raw-canon-eos80d.cr2
get "$R/Canon/EOS%20R6/Canon_EOS_R6_CRAW_ISO_100_crop_nodual.CR3" raw-canon-eosr6.cr3
get "$R/Nikon/Z%206/DSC_0750.NEF" raw-nikon-z6.nef
get "$R/Fujifilm/XQ2/DSCF4186.RAF" raw-fujifilm-xq2.raf
get "$R/Olympus/XZ-10/P1240016.ORF" raw-olympus-xz10.orf
get "$R/Panasonic/DMC-ZS100/P1010048.RW2" raw-panasonic-zs100.rw2
get https://raw.githubusercontent.com/strukturag/libheif/master/examples/example.heic heic-libheif-example.heic

cat > SOURCES.md <<EOF
# Picture test library (built $(date +%F) by utils/image-corpus.sh)
- jpeg-*, png-*, avif-*, jxl.jxl, webp-*, apng-*: made from ffmpeg's testsrc2 pattern, no outside content.
- raw-*: raw.pixls.us sample archive (CC0 per sample; see the camera's page there).
- ultrahdr-*.jpg: the same pattern in PQ (203 and 1000 nit white), encoded with google/libultrahdr's ultrahdr_app.
- heic-libheif-example.heic: strukturag/libheif examples/example.heic.
EOF
sha256sum -- *.* | grep -v -e SOURCES.md -e SHA256SUMS > SHA256SUMS
ls -la
