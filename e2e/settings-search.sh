#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# The search in the settings (1.0.1, issue #245): a word without a hit shows the empty text, a setting of another page
# is found from the overview, a tap opens that page with the setting on it, Back returns to the hits, closes the search
# and only then leaves the settings; a row a page builds in code (the icon colour of an app) is found by its heading.
# Read-only.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0

SETTINGS=settings.SettingsActivity
NIGHT_TITLE="Nachtmodus|Night mode"
AI="KI-Assistent|AI assistant"

# A run that stopped inside a page or with the search open leaves that state in the task: start from the overview.
a shell am force-stop "$PKG"
a shell am start -W -n "$PKG/me.zhanghai.android.files.$SETTINGS" >/dev/null
sleep 2
guard
if ! ui wait "$AI" 8 >/dev/null || ! ui tap action_search >/dev/null; then
    fail "the settings toolbar has a search"; finish
fi
pass "the settings toolbar has a search"

a shell input text zzordoe2e; sleep 1
# The last two words are joined by a no-break space (U+00A0), so that no word stands alone on a second line.
check "a word without a hit shows the empty text" ui see "Keine Einstellungen gefunden|No settings found"
ui tap search_close_btn >/dev/null

# The overview is still behind the open, empty search: its language picks the word to type.
if ui has "Aussehen"; then a shell input text Nachtmodus; else a shell input text "Night%smode"; fi
sleep 1
check "a setting of another page is found" ui see "$NIGHT_TITLE" titleText
check "the hit names its page" ui has "Aussehen|Appearance" pageText
ui tap "$NIGHT_TITLE" titleText >/dev/null
# The page's own row (id title; a hit is titleText). Not "Motion": a landscape phone shows it below the fold.
check "the hit opens its page with the setting on it" ui see "$NIGHT_TITLE" title
check "the page shows the setting" ui has "$NIGHT_TITLE"
guard

back
check "Back returns to the hits" ui see "$NIGHT_TITLE" titleText
# The first Back may only take the keyboard away; the search is closed once the overview is back.
back
ui has "$AI" || back
check "Back closes the search before the settings" ui see "$AI"
check "still in the settings" on "$SETTINGS"

# A row that is not in the preference XML: the icon colour rows, found by the heading they stand under.
ui tap action_search >/dev/null
if ui has "Aussehen"; then a shell input text Icon-Farben; else a shell input text "Icon%scolours"; fi
sleep 1
check "a row built in code is found by its heading" ui see "Ordo|Ordo Dev" titleText
ui tap "Ordo|Ordo Dev" titleText >/dev/null
# On a phone the page scrolls to the hit, so the heading may be above the screen: a colour row is what must show.
check "the hit opens the page with the icon colours" ui see color_name
guard
back; back
ui has "$AI" || back
check "back in the overview" ui see "$AI"
back
finish
