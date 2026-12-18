#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Runs Ordo's device tests against one device and prints a summary.
#   e2e/run.sh [--write] <adb serial>
# Without --write only tests that change nothing run. With --write the tests that create and delete their own
# files run too (never on a device whose owner has not agreed).
cd "$(dirname "$0")" || exit 1
write=0; [ "${1:-}" = "--write" ] && { write=1; shift; }
serial=${1:?usage: e2e/run.sh [--write] <adb serial>}
tests="first-run smoke settings-visual settings-search category-search back-navigation bars-replay home-header header-position home-pull drawer selection-more tablet-landscape analysis documents-provider a11y-scan"
[ "$write" = 1 ] && tests="$tests stress-delete backup-restore copy-unreadable home-auto-refresh recent-delete audio-player cast klang klang-landscape klang-stress music-formats image-formats music-library mini-player-home launcher-icons icon-colors pick-file no-midword-breaks player-seek player-stage2 video-player video-network video-sound video-subtitles video-background video-library video-seek video-picture video-picture-adjust video-detailplus video-menus sheets-polish copy-replace ftp-server-fd ftp-doze video-notification ftp-server-defaults backup-self-include vault-secure-flag text-editor-atomic-save back-from-quick-access trash-alias delete-permanent-setting trash-empty trash-retention delete-permanent-list extract-open-with folder-color image-viewer vault-no-plaintext video-crawl music-audiobook-position video-back-window move-cut-paste move-to-picker move-folder-tree move-conflict move-cancel rename-file rename-batch create-new sort-view vault-roundtrip archive-roundtrip archive-extract-full player-delete apps-overview open-apk-file file-properties text-editor-foreign-path provider-confinement share-open-with trash-double-tap archive-name file-row-overflow visual-tour file-list-toolbar analysis-menu settings-files image-editor image-viewer-actions pdf-viewer gallery-app audio-controls video-controls video-media-keys"
# Not in the runner (selftest.sh fails for a suite in none of the three lists):
#   monkey               twenty minutes of random input; only through FARM_NIGHT=1 e2e/farm.sh
#   filejob-safety       force-stops the app in the middle of file jobs; only through FARM_NIGHT=1 (or E2E_FILEJOB=1 alone)
#   file-search-options, settings-more  new (14.12.2026), not yet green on a device: the search menu step and the
#                        Ordo Music page step still miss on the A15; run by hand until they pass
not_in_runner="monkey filejob-safety file-search-options settings-more"
failed=0
for t in $tests; do
    echo "== $t"
    ./$t.sh "$serial"; code=$?
    [ $code = 2 ] && { echo "run stopped: another app is in front"; exit 2; }
    [ $code = 0 ] || failed=$((failed + 1))
done
echo "== $(echo $tests | wc -w) tests, $failed failed"
[ "$failed" = 0 ]
