# Video thumbnails

The file/category list (including its grid), home recents, storage analysis and Ordo Video use the same Coil path
and file-attributes request. A key includes the provider-qualified path, byte size, last-modified milliseconds,
requested pixel size and scale. The video library reads these attributes when loading its list, off the UI thread.
A refreshed file revision gets a new key. Like any metadata-based cache, edits that preserve both size and mtime
cannot be distinguished; refresh the file's modification time when replacing its contents.

Coil retains decoded thumbnails in the application's shared memory cache, bounded to one quarter of the app's
available heap. Returning to a retained thumbnail needs no decode. Thumbnail binds in the list, recents, analysis
and conflict dialog no longer clear the image before the cache lookup. Coil's ImageView lifecycle cancels requests when rows detach and restarts them when
reattached. Local Linux paths use two decode permits shared across screens; remote, document and content sources
share a separate single permit. Queued cancelled requests do not start a decode. The entire fetch, including
queueing, times out for the caller after 10 seconds and uses the request's error drawable. A native
MediaMetadataRetriever call cannot be interrupted and retains its own permit until it returns, even after timeout.

For video requests, Ordo first reads its rendered thumbnail cache. On a miss, Android 10+ can supply a MediaStore
thumbnail if its path and byte size match and its modification time matches the file at second granularity.
MediaStore only records whole seconds; fractional file timestamps within that second also qualify. Document providers may supply
their own thumbnail. Otherwise Ordo extracts a frame directly, without first opening the video to look for audio
cover art. Android 8.1+ supports scaled frame extraction; older versions require a full frame followed by scaling.
The output is scaled and cropped for the request without upscaling small frames, uses software bitmaps, and can
be reused by views on either theme. Only hardware frames need a software copy; each owned source bitmap is recycled
as soon as a distinct copy, scaled bitmap or crop replaces it.

Rendered PNG thumbnails of ordinary public local videos are stored under `cacheDir/video_thumbnails` using Coil's
64 MiB disk LRU. Android may evict cache data. Provider URIs (including the vault), archives, remote files, private
files, `Android/data`, `Android/obb`, `vault` and `vault-open` paths are excluded from this cache, with segment
comparisons ignoring case. `.OrdoTrash` is not excluded. Allowed roots come only from the current user's
`Context.getExternalFilesDirs` volumes, not the whole `/storage` tree. Canonical-path checks also reject
public symlinks to private/decrypted files or another user's storage. Before a disk write, size and modification
time are re-read through the same file-attribute provider used for the key; a changed or unreadable source skips
the write. Private input is never submitted to MediaStore for thumbnail creation.
Images, PDFs, APK icons and audio covers retain their existing fetchers.

No new setting, permission, library, network request, layout, touch target or spoken label is introduced.
Device timing and visual validation are still required; [the benchmark](../e2e/perf/README.md) explains how.
