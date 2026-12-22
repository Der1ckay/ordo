# List performance benchmarks

How long Ordo takes to open a category or folder, to take a deleted file off the list, and to show thumbnails, measured
on a device or emulator. Used for the work on issue #230; kept so the numbers can be taken again.

These are not farm suites: they need a build with timing logs and a device filled with thousands of files.

## What is measured

| Script | Measures |
|---|---|
| `bench.sh <package> <tile> [runs]` | Cold start, tap a category tile on the home screen, milliseconds until its list is drawn |
| `folder.sh <package> <folder> [runs]` | Cold start straight into a folder, milliseconds until its list is drawn |
| `folderwarm.sh <package> <folder> [runs]` | The same in the running app |
| `delete.sh <package> <tile> <button> [runs]` | Milliseconds from confirming a delete to the list without the file, and how often the list is updated |
| `thumbs.sh <package> <folder>` | Time per thumbnail and per bound row while scrolling eight screens, memory afterwards |
| `scroll.sh <package> <tile>` | Frame statistics of twelve flings (`dumpsys gfxinfo`); only meaningful on a real device |
| `final.sh <package> <label>` | All of the above in one run, with median, minimum and maximum |
| `dataset.sh` | Copies your own photos, music, videos and documents to the test device |

The times come from log lines with the tag `OrdoPerf`. The app does not write them: apply
`instrumentation.patch` to the tree you build, and never commit it.

## A comparison, step by step

1. Fill the device: `PHOTOS=… SHOTS=… MUSIC=… VIDEOS=… DOCS=… e2e/perf/dataset.sh` (a test device only).
2. For the old and the new commit each: `git apply e2e/perf/instrumentation.patch` (the patch is made for the tree it
   is committed with; on an older commit apply its hunks by hand), give the build its own `applicationId`
   (for example `com.beko2210.ordo.perfa` and `.perfb`) so both can be installed side by side, and build
   `:app:assembleBeta`. The beta build is minified like a release and can be installed without the release key.
3. Install both, start each once, pass the welcome pages, and allow all-files access:
   `adb shell appops set <package> MANAGE_EXTERNAL_STORAGE allow`.
4. `e2e/perf/final.sh <package> old`, then `e2e/perf/final.sh <package> new`, on the same device without changing
   its files in between. Results: `$PERF_OUT/final-old.txt` and `final-new.txt` (default `/tmp/ordo-perf`).

`ADB` and `SERIAL` choose the adb binary and the device (defaults: `adb`, `emulator-5590`). The scripts tap by the
English texts of the interface: set the device to English.

## Reading the numbers

- An emulator has a fast processor and slow storage calls compared with a phone. Ratios between two builds carry over
  better than absolute times.
- Frame times of an emulator without a graphics card say nothing about scrolling on a phone.
- `delete.sh` deletes the first file of the list on every run: the folder shrinks by eight files per `final.sh`.

## Results for issue #230 (2 December 2026)

Emulator (Android 16, 4 cores, x86_64), minified beta builds, real files: 7,760 pictures (Full HD JPEG frames, PNG
screenshots, 240 photos of 4080 x 3060 and 3 MB), 443 music files, 72 videos, 11,760 documents; 20,000 files in
MediaStore. "Before" is `main` at 1.0.0, "after" the branch `perf/category-list`. Median of 5 runs (delete: 8), in
milliseconds, minimum and maximum in brackets.

| Action | Before | After |
|---|---|---|
| Open category Images (7,760 files), cold start | 2606 (2586-2692) | 606 (528-862) |
| Open category Documents (7,510 files), cold start | 2606 (1908-2663) | 519 (513-660) |
| Open category Audio (443 files), cold start | 1573 (988-1733) | 533 (435-589) |
| Open folder with 781 pictures | 346 (312-348) | 127 (126-175) |
| Open folder with 1,693 pictures | 513 (501-566) | 220 (189-227) |
| Open folder with 5,046 pictures | 1099 (1090-1220) | 425 (419-457) |
| Open folder with 11,760 documents | 2396 (2346-2420) | 725 (675-731) |
| Delete one picture in Images: file gone from the list | 2542 (2452-2599) | 26 (19-32) |
| Delete one picture in Images: list settled | 2542 (2452-2599) | 362 (345-477) |
| Thumbnail of a 3 MB photo, Android's thumbnail exists | 37-44 | 9-10 |
| Thumbnail of a 3 MB photo, first time ever | 37-44 | about 80 |
| Home screen: read and check all 20,000 files (5 cold starts) | 773 (752-862) | 390 (365-560) |
| Binding one list row | 1.07 | 0.92 |
| Memory (PSS) after scrolling 240 large photos | 90.7 MB | 87.0 MB |

Before the change, a delete first showed a loading indicator (after 912 ms) and the file left the list only with the
reload. Small categories gain as much as large ones because the time went into checking every file on the device,
not the files of the category.

Not measured here: any real device, scrolling smoothness, and a failed delete (covered by unit tests only).

## Video thumbnails, issue #259

`video-thumbnails.sh <package> [--runs 2] [--screens 3] [--tile Videos]` measures from the device log marker just
before the category tap until a draw pass containing **all currently visible video thumbnails**. It then scrolls
down, waits for thumbnails, and returns to the opening viewport. Each result includes the visible count and how
many completed requests came from `MEMORY_CACHE`. A missing/failed thumbnail times out rather than being counted
as drawn. The opening and return file sets must match. This targets the Videos category's list/grid; it does not
exercise Ordo Video's separate library or seek previews.

Lead-operated procedure (no benchmark has been run for this change):

1. Use a test device with at least several screens of playable local videos. Keep the same files, category view
   size, sorting, orientation, font/display size and system animation settings for both builds. Complete onboarding
   and grant storage access. Use English or pass the exact category label with `--tile`.
2. Apply **only** `git apply e2e/perf/video-thumbnails.patch` in the tree to be benchmarked, then build/install it
   through the normal build/device workflow. The patch adds temporary draw instrumentation; do not ship or commit
   the applied changes. On a baseline tree where a hunk differs, port the bind/success/error hooks unchanged.
   Do not combine it with `instrumentation.patch`'s adapter instrumentation.
3. Run (substitute the actual device serial and installed package):
   ```sh
   SERIAL=<serial> PERF_OUT=/tmp/ordo-perf e2e/perf/video-thumbnails.sh com.beko2210.ordo --runs 2 --screens 3
   ```
   The script force-stops only the selected app between runs, opens Home, locates Videos before timing, and uses
   screen-relative swipes. It does not erase app data, files or caches. Save its stdout next to the raw log path it
   prints, with the build SHA, date, device model/API, file count and total bytes. `ADB` selects the adb executable.
4. First compare a process-cold run with an existing disk cache (second run). To compare without **Ordo's video
   cache**, the lead can force-stop a debuggable test build and remove only `cache/video_thumbnails` using `run-as`,
   then repeat. Android's MediaStore cache is separate and may already be warm; record that rather than claiming
   a completely cold storage test. Never clear a real user's app data.
5. Reverse the temporary instrumentation: `git apply -R e2e/perf/video-thumbnails.patch`.

`open` includes category enumeration/layout and thumbnail work. `down`/`back` include the scripted gestures and
pauses; `back` ends at the final matching viewport's draw record. Two extra upward swipes clamp to the top. The
one-second settling wait is excluded from reported time. Device `logcat -v epoch` timestamps keep start/end on
one clock; shell input dispatch and logging add small overhead. An OnDraw callback proves a draw traversal, not
physical display presentation; capture a screen recording separately if investigating flashes. A retained-memory
return should report `all_memory=True`; the bounded cache cannot promise this after arbitrary scrolling or a
system memory trim. Increase `--screens` to deliberately test eviction and compare disk-cache recovery instead.
If the category opens at a remembered scroll position, return to its top once before starting the benchmark.

Host-only checks (no device access):
```sh
bash -n e2e/perf/video-thumbnails.sh
python3 -B -m unittest discover -s e2e/perf -p 'test_video_thumbnails.py'
git apply --check e2e/perf/video-thumbnails.patch
```
