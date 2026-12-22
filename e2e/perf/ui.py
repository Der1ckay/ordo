#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Tiny adb UI driver for Ordo tests: ui.py <serial> <cmd> [args]; cmds: tap TEXT|ID, longtap TEXT, shot FILE, texts, start ACTIVITY [extras]
import re, subprocess, sys, time
S = sys.argv[1]; ADB = [__import__('os').environ.get('ADB', 'adb'), "-s", S]
def sh(*a): return subprocess.run(ADB + ["shell", *a], capture_output=True, text=True).stdout
def nodes():
    sh("uiautomator", "dump", "/sdcard/ui.xml")
    x = subprocess.run(ADB + ["exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
    return re.findall(r'<node [^>]*?text="([^"]*)" resource-id="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
def find(q):
    for t, rid, d, x1, y1, x2, y2 in nodes():
        if q in (t, d) or rid.endswith("/" + q):
            return (int(x1) + int(x2)) // 2, (int(y1) + int(y2)) // 2
    sys.exit(f"not found: {q}")
cmd = sys.argv[2]
if cmd == "tap": x, y = find(sys.argv[3]); sh("input", "tap", str(x), str(y))
elif cmd == "longtap": x, y = find(sys.argv[3]); sh("input", "swipe", str(x), str(y), str(x), str(y), "900")
elif cmd == "texts": print("\n".join(f"{t}|{rid.split('/')[-1]}|{d}" for t, rid, d, *_ in nodes() if t or d))
elif cmd == "shot": open(sys.argv[3], "wb").write(subprocess.run(ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout)
time.sleep(1.2)
