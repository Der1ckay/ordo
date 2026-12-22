# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Queries on a uiautomator XML dump that do not need adb."""

import re
import xml.etree.ElementTree as ET


BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def _matches(node, target):
    wanted = target.split("|")
    name = node.attrib.get("resource-id", "").split("/")[-1]
    return any(node.attrib.get(key, "") in wanted for key in ("text", "content-desc")) or name in wanted


def scrollable_bounds(xml, anchor=None):
    """Return the deepest usable scrollable container, optionally containing a visible anchor."""
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None

    candidates = []

    def visit(node, depth):
        contains_anchor = _matches(node, anchor) if anchor else False
        for child in node:
            contains_anchor = visit(child, depth + 1) or contains_anchor
        match = BOUNDS.fullmatch(node.attrib.get("bounds", ""))
        # A HorizontalScrollView (a chip row such as the sound sheet's presets) never moves vertically, and a slider
        # (also the equalizer curve's virtual band handles) is dragged by a swipe instead of scrolling the sheet.
        cls = node.attrib.get("class", "")
        if (node.attrib.get("scrollable") == "true" and match and (not anchor or contains_anchor)
                and not cls.endswith("HorizontalScrollView") and not cls.endswith("SeekBar")):
            bounds = tuple(map(int, match.groups()))
            width, height = bounds[2] - bounds[0], bounds[3] - bounds[1]
            # Excludes horizontal tab strips and zero-sized accessibility placeholders.
            if width >= 40 and height >= 80:
                candidates.append((depth, width * height, bounds))
        return contains_anchor

    visit(root, 0)
    if not candidates:
        return None
    # NestedScrollView/RecyclerView wins over an outer coordinator; area breaks ties between panes.
    return max(candidates, key=lambda item: (item[0], item[1]))[2]


def sideways_scroller_around(xml, x, y):
    """Bounds of the smallest HorizontalScrollView that holds the point, or None: where a sideways swipe moves a row."""
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    best = None
    for node in root.iter("node"):
        match = BOUNDS.fullmatch(node.attrib.get("bounds", ""))
        if not match or node.attrib.get("scrollable") != "true" or not node.attrib.get("class", "").endswith("HorizontalScrollView"):
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        area = (x2 - x1) * (y2 - y1)
        if x1 <= x <= x2 and y1 <= y <= y2 and (best is None or area < best[0]):
            best = (area, (x1, y1, x2, y2))
    return best[1] if best else None
