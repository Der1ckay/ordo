#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Copy perceptually changed README screenshots into a checkout."""
import argparse
import pathlib
import tempfile

from PIL import Image, ImageDraw


# Compared on a 96-px-wide grey thumbnail: compression noise stays below DELTA, while a new tile or a changed
# label moves more than SHARE of the pixels. An 8x8 hash missed such UI changes.
WIDTH, DELTA, SHARE = 96, 24, 0.004


def thumbnail(path, size=None):
    with Image.open(path) as image:
        grey = image.convert("L")
        return grey.resize(size or (WIDTH, max(1, round(grey.height * WIDTH / grey.width))), Image.Resampling.BOX)


def changed(source, target):
    if not target.is_file():
        return True
    new = thumbnail(source)
    old = thumbnail(target, new.size)
    moved = sum(abs(a - b) > DELTA for a, b in zip(new.getdata(), old.getdata()))
    return moved > SHARE * new.width * new.height


def sync(source, repo):
    destination = repo / "docs/screenshots"
    changed_count = unchanged_count = 0
    for path in sorted(source.rglob("*.png")):
        relative = path.relative_to(source)
        target = destination / relative
        if not changed(path, target):
            unchanged_count += 1
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        with Image.open(path) as image:
            image.save(target, format="PNG", optimize=True)
        print(f"changed {relative}")
        changed_count += 1
    print(f"{changed_count} changed, {unchanged_count} unchanged")
    return changed_count


def self_test():
    with tempfile.TemporaryDirectory() as directory:
        root = pathlib.Path(directory)
        source, repo = root / "new", root / "repo"
        source.mkdir()
        old = repo / "docs/screenshots/en/test.png"
        old.parent.mkdir(parents=True)
        image = Image.new("RGB", (96, 96), "white")
        ImageDraw.Draw(image).rectangle((12, 12, 70, 70), fill="navy")
        image.save(source / "same.png")
        image.save(old)
        assert not changed(source / "same.png", old)

        recompressed = source / "recompressed.png"
        jpeg = root / "recompressed.jpg"
        image.save(jpeg, quality=92)
        with Image.open(jpeg) as lossy:
            lossy.save(recompressed)
        assert not changed(recompressed, old)

        different = source / "different.png"
        other = Image.new("RGB", (96, 96), "black")
        ImageDraw.Draw(other).ellipse((15, 15, 80, 80), fill="white")
        other.save(different)
        assert changed(different, old)

        # A small new element (a tile, a badge) is a real change.
        tile = source / "tile.png"
        small = image.copy()
        ImageDraw.Draw(small).rectangle((76, 76, 90, 90), fill="orange")
        small.save(tile)
        assert changed(tile, old)
        assert changed(source / "same.png", repo / "docs/screenshots/en/new.png")
    print("self-test passed")


def main():
    parser = argparse.ArgumentParser(usage="%(prog)s <new dir> <repo>")
    parser.add_argument("source", nargs="?", type=pathlib.Path)
    parser.add_argument("repo", nargs="?", type=pathlib.Path)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if args.source is None or args.repo is None:
        parser.error("<new dir> and <repo> are required")
    sync(args.source.resolve(), args.repo.resolve())


if __name__ == "__main__":
    main()
