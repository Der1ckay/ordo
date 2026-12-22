#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Captures fixture-only README screenshots on main and proposes perceptually changed pictures.
set -euo pipefail
APK=$(realpath "${1:?usage: $0 <debug apk>}")
REPO=$(git -C "$(dirname "$0")/.." rev-parse --show-toplevel)
[ -z "$(git -C "$REPO" status --porcelain)" ] || { echo "REFUSED: checkout is not clean"; exit 2; }

TEMP=$(mktemp -d); WORKTREE=$TEMP/main
START=$(git -C "$REPO" rev-parse --abbrev-ref HEAD)
# The night run keeps using this checkout: it always ends on the branch it started on.
cleanup() {
    git -C "$REPO" switch -q "$START" >/dev/null 2>&1 || true
    git -C "$REPO" worktree remove --force "$WORKTREE" >/dev/null 2>&1 || true
    rm -rf "$TEMP"
}
trap cleanup EXIT

git -C "$REPO" worktree add --detach "$WORKTREE" origin/main
"$WORKTREE/utils/readme-shots.sh" "$APK" "$WORKTREE"

BRANCH=bot/readme-shots-$(date +%F)
git -C "$REPO" switch -q -C "$BRANCH" origin/main
python3 "$WORKTREE/utils/readme-shots-sync.py" "$WORKTREE/docs/screenshots" "$REPO"
mapfile -t changed < <(git -C "$REPO" diff --name-only -- docs/screenshots)
if [ "${#changed[@]}" -eq 0 ]; then
    echo "README screenshots unchanged"
    exit 0
fi

git -C "$REPO" add -- docs/screenshots
git -C "$REPO" commit -m "docs: refreshed README screenshots"
git -C "$REPO" push -q -f -u origin "$BRANCH"
BODY=$TEMP/pr-body.md
printf 'Refreshed the curated, fixture-only README screenshots:\n\n' > "$BODY"
for path in "${changed[@]}"; do printf -- '- `%s`\n' "$path" >> "$BODY"; done
gh pr create -R BEKO2210/ordo --base main --head "$BRANCH" \
    --title "docs: refreshed README screenshots" --body-file "$BODY"
