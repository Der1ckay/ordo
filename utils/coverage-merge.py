#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Merges the JVM unit-test coverage (Kover XML) with the on-device coverage (JaCoCo XML) line by line.

    python3 utils/coverage-merge.py app/build/reports/kover/debug/report.xml \
        app/build/reports/device-coverage/report.xml app/build/reports/merged-coverage/report.xml

A line counts as covered when either report covered it. Which lines hold code is taken from Kover: JaCoCo also reports
the line numbers that Kotlin gives inlined function bodies (beyond the end of the file, ~13 % extra), so its lines outside
Kover's set are dropped. The unit column therefore equals Kover's own number. Writes a JaCoCo-shaped XML (utils/coverage-check.py reads it too) and
prints line coverage per top-level package: unit tests, device, merged.
"""
import os
import sys
import xml.etree.ElementTree as ET

ROOT = "me/zhanghai/android/files/"


def lines(report):
    """{(package, sourcefile, line): covered} for the app's packages."""
    result = {}
    for package in ET.parse(report).getroot().iter("package"):
        name = package.get("name")
        if not name.startswith(ROOT.rstrip("/")):
            continue
        for source in package.findall("sourcefile"):
            for line in source.findall("line"):
                key = (name, source.get("name"), int(line.get("nr")))
                result[key] = result.get(key, False) or int(line.get("ci")) > 0
    return result


def top(package):
    return package[len(ROOT):].split("/")[0] if package.startswith(ROOT) else "(root)"


def percent(data, keys):
    return 100 * sum(data[k] for k in keys) / len(keys)


def main(unit_xml, device_xml, out_xml):
    unit, device = lines(unit_xml), lines(device_xml)
    device = {k: device.get(k, False) for k in unit}
    merged = {k: covered or device[k] for k, covered in unit.items()}

    root = ET.Element("report", name="merged")
    by_package = {}
    for (package, source, nr), covered in merged.items():
        by_package.setdefault(package, {}).setdefault(source, []).append((nr, covered))
    for package, sources in sorted(by_package.items()):
        p = ET.SubElement(root, "package", name=package)
        for source, entries in sorted(sources.items()):
            s = ET.SubElement(p, "sourcefile", name=source)
            for nr, covered in sorted(entries):
                ET.SubElement(s, "line", nr=str(nr), mi="0" if covered else "1", ci="1" if covered else "0")
        n = [c for entries in sources.values() for _, c in entries]
        ET.SubElement(p, "counter", type="LINE", missed=str(n.count(False)), covered=str(n.count(True)))
    os.makedirs(os.path.dirname(out_xml) or ".", exist_ok=True)
    ET.ElementTree(root).write(out_xml, encoding="utf-8", xml_declaration=True)

    groups = {}
    for key in merged:
        groups.setdefault(top(key[0]), []).append(key)
    fmt = lambda v: f"{v:6.2f}"
    print(f"{'package':22} {'lines':>6}  {'unit %':>6}  {'device %':>8}  {'merged %':>8}")
    for name, keys in sorted(groups.items(), key=lambda g: -len(g[1])):
        print(f"{name:22} {len(keys):6}  {fmt(percent(unit, keys))}  {fmt(percent(device, keys)):>8}  "
              f"{fmt(percent(merged, keys)):>8}")
    keys = list(merged)
    print(f"{'TOTAL':22} {len(keys):6}  {fmt(percent(unit, keys))}  {fmt(percent(device, keys)):>8}  "
          f"{fmt(percent(merged, keys)):>8}")
    print(f"merged report: {out_xml}")


def self_check():
    import tempfile
    d = tempfile.mkdtemp()
    a, b, out = (os.path.join(d, n) for n in ("a.xml", "b.xml", "m.xml"))
    pkg = ROOT + "x"
    open(a, "w").write(f'<report><package name="{pkg}"><sourcefile name="A.kt"><line nr="1" mi="0" ci="2"/>'
                       '<line nr="2" mi="1" ci="0"/></sourcefile></package></report>')
    open(b, "w").write(f'<report><package name="{pkg}"><sourcefile name="A.kt"><line nr="2" mi="0" ci="1"/>'
                       '<line nr="99" mi="0" ci="1"/></sourcefile></package></report>')
    main(a, b, out)
    assert lines(out) == {(pkg, "A.kt", 1): True, (pkg, "A.kt", 2): True}


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-check"]:
        sys.exit(self_check())
    main(*sys.argv[1:4])
