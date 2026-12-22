#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Time all visible video thumbnails in a draw pass; no screenshots or image recognition heuristics."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET

LINE = re.compile(r"^\s*(\d+\.\d+)\s+.*?OrdoThumbPerf\s*: (.*)$")
STATE = re.compile(r"(ready|waiting) visible=(\d+) memory=(\d+) pending=(\d+) errors=(\d+) items=(.*)")


def records(log):
    return [(float(m[1]), m[2]) for line in log.splitlines() if (m := LINE.match(line))]


def ready_after(log, marker):
    rows = records(log)
    starts = [i for i, (_, message) in enumerate(rows) if message == marker]
    if not starts:
        return None
    start = starts[-1]
    states = [(stamp, STATE.fullmatch(message)) for stamp, message in rows[start + 1:]]
    states = [(stamp, state) for stamp, state in states if state]
    if not states or states[-1][1][1] != "ready":
        return None
    stamp, state = states[-1]
    return {"ms": round((stamp - rows[start][0]) * 1000), "visible": int(state[2]),
            "memory": int(state[3]), "items": state[6], "stamp": stamp}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package")
    parser.add_argument("--tile", default="Videos", help="Exact category label in the device language")
    parser.add_argument("--runs", type=int, default=2, help="Force-stop between runs; keep disk cache")
    parser.add_argument("--screens", type=int, default=3)
    args = parser.parse_args()
    if args.runs < 1 or args.screens < 1:
        parser.error("--runs and --screens must be positive")
    serial = os.environ.get("SERIAL")
    if not serial:
        parser.error("Set SERIAL explicitly to the test device's serial")
    adb = [os.environ.get("ADB", "adb"), "-s", serial]
    out = Path(os.environ.get("PERF_OUT", "/tmp/ordo-perf"))
    out.mkdir(parents=True, exist_ok=True)
    run_id = uuid.uuid4().hex[:8]

    def call(*cmd):
        return subprocess.check_output(adb + list(cmd), text=True)

    def shell(*cmd):
        return call("shell", *map(str, cmd))

    def log():
        return call("logcat", "-d", "-v", "epoch", "-s", "OrdoThumbPerf:I", "*:S")

    def mark(label):
        marker = f"action={run_id}-{label}"
        shell("log", "-t", "OrdoThumbPerf", marker)
        return marker

    def wait_ready(marker):
        deadline = time.monotonic() + 90
        previous = None
        stable_since = time.monotonic()
        while time.monotonic() < deadline:
            raw = log()
            result = ready_after(raw, marker)
            if result != previous:
                previous, stable_since = result, time.monotonic()
            if result and time.monotonic() - stable_since >= 1:
                (out / f"video-thumbnails-{run_id}.log").write_text(raw)
                return result
            time.sleep(0.25)
        (out / f"video-thumbnails-{run_id}.log").write_text(log())
        raise RuntimeError(f"Timed out: {marker}; missing instrumentation, no visible videos, or a failed thumbnail")

    def tile():
        shell("uiautomator", "dump", "/sdcard/ordo-perf-ui.xml")
        xml = call("exec-out", "cat", "/sdcard/ordo-perf-ui.xml")
        for node in ET.fromstring(xml).iter("node"):
            if args.tile in (node.get("text"), node.get("content-desc")):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
                return (x1 + x2) // 2, (y1 + y2) // 2
        raise RuntimeError(f"Category tile not found: {args.tile!r}; finish onboarding and grant access first")

    sizes = re.findall(r"(\d+)x(\d+)", shell("wm", "size"))
    width, height = map(int, sizes[-1])
    print(f"serial={serial} package={args.package} run={run_id}")
    print(shell("getprop", "ro.product.model").strip(), "API", shell("getprop", "ro.build.version.sdk").strip())
    print("run,action,ms,visible,memory_cache,all_memory")
    for run in range(1, args.runs + 1):
        shell("am", "force-stop", args.package)
        shell("am", "start", "-W", "-n", f"{args.package}/me.zhanghai.android.files.launcher.HomeAlias")
        time.sleep(4)
        x, y = tile()  # UI dump is outside the measured interval.
        marker = mark(f"{run}-open")
        shell("input", "tap", x, y)
        opened = wait_ready(marker)
        print(f"{run},open,{opened['ms']},{opened['visible']},{opened['memory']},"
              f"{opened['memory'] == opened['visible']}", flush=True)
        marker = mark(f"{run}-down")
        for _ in range(args.screens):
            shell("input", "swipe", width // 2, height * 3 // 4, width // 2, height // 4, 300)
            time.sleep(0.25)
        down = wait_ready(marker)
        print(f"{run},down,{down['ms']},{down['visible']},{down['memory']},"
              f"{down['memory'] == down['visible']}", flush=True)
        marker = mark(f"{run}-back")
        # Two extra swipes clamp the position to the top despite fling/rounding differences.
        for _ in range(args.screens + 2):
            shell("input", "swipe", width // 2, height // 4, width // 2, height * 3 // 4, 300)
            time.sleep(0.25)
        back = wait_ready(marker)
        if back["items"] != opened["items"]:
            raise RuntimeError("Return viewport differs from the opening viewport; increase --screens and retry")
        print(f"{run},back,{back['ms']},{back['visible']},{back['memory']},"
              f"{back['memory'] == back['visible']}", flush=True)
    print(f"Raw draw records: {out / ('video-thumbnails-' + run_id + '.log')}")


if __name__ == "__main__":
    main()
