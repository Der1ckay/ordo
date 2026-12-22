#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Lower bounds for the JVM line coverage of the packages where a silent bug costs users data.

    ./gradlew :app:koverXmlReportDebug && python3 utils/coverage-check.py

Each bound is the measured value (docs/TEST-ABDECKUNG.md) minus two percentage points, rounded down. A package counts
with its subpackages. Exit 1 when a package falls below its bound or is missing from the report.
"""
import math
import sys
import xml.etree.ElementTree as ET

ROOT = "me/zhanghai/android/files/"
# package (with subpackages) -> minimum line coverage in percent; measured 03.12.2026 on main after 1.0.1,
# trash, vault and backup on 09.12.2026 with the Robolectric screen tests, filejob with the Robolectric job runs,
# provider/common and provider/archive with the JVM provider tests; filejob and provider/archive raised 11.12.2026,
# viewer 17.12.2026 with the Robolectric player and library screen tests (raised the same day with the image, text,
# tag editor, extract and connected music session tests, and a third time with the subtitle, signal path, seeking,
# session, sheet and file tests), launcher 17.12.2026 with the Robolectric
# icon switch tests, player 17.12.2026 with the Robolectric playback service, cast and sound tests, ai 17.12.2026 with
# the Robolectric command sheet, download and debug entry tests
BOUNDS = {
    "ai": 86, "player": 82, "launcher": 97, "trash": 85, "viewer": 75, "vault": 88, "documents": 91,
    "backup": 89, "provider/common": 78, "provider/archive": 91, "filejob": 81,
}


def measure(report):
    lines = {}
    for package in ET.parse(report).getroot().findall("package"):
        name = package.get("name")
        for key in BOUNDS or [name[len(ROOT):].split("/")[0]]:
            if name == ROOT + key or name.startswith(ROOT + key + "/"):
                for counter in package.findall("counter"):
                    if counter.get("type") == "LINE":
                        covered, missed = lines.get(key, (0, 0))
                        lines[key] = (covered + int(counter.get("covered")), missed + int(counter.get("missed")))
    return {key: 100 * covered / (covered + missed) for key, (covered, missed) in lines.items() if covered + missed}


def main():
    report = sys.argv[1] if len(sys.argv) > 1 else "app/build/reports/kover/debug/report.xml"
    measured = measure(report)
    failed = False
    for key in sorted(BOUNDS or measured):
        value, bound = measured.get(key), BOUNDS.get(key)
        if bound is None:
            print(f"{key:20} {value:6.2f} %   (bound would be {max(0, math.floor(value) - 2)})")
        elif value is None or value < bound:
            failed = True
            print(f"{key:20} {'missing' if value is None else f'{value:6.2f} %'}   BELOW the bound of {bound} %")
        else:
            print(f"{key:20} {value:6.2f} %   bound {bound} %")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
