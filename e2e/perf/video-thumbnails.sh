#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Lead-operated device measurement; requires video-thumbnails.patch in the installed build.
set -euo pipefail
exec python3 "$(dirname "$0")/video_thumbnails.py" "$@"
