# Extract in the open-with chooser

`ExtractActivity` accepts supported archive MIME types through `file://` and `content://`.
A file URI must resolve to a file in shared storage, outside protected Android directories and the trash.
A content URI is copied while the activity still holds its temporary read grant.

Each content copy uses `<cacheDir>/extract/<uuid>/<archive name>`. The unique parent directory keeps
simultaneous copies separate; the archive filename determines the destination folder through the normal
file-list extraction job. `photos.zip` therefore extracts into `photos`, and another extraction encounters
that same folder and uses the existing conflict handling.

Cache filenames retain punctuation and Unicode after removing path components and control characters.
Names longer than 255 UTF-8 bytes are shortened at code-point boundaries while preserving the extension,
including compound extensions recognized by the normal file-name helper. An extension that leaves no room
for a basename is rejected with the existing cannot-read message.

A successful copy records its byte count in the activity's saved state. A copy that ends before a known
provider size is incomplete; a longer copy is kept, because providers report 0 or a too-small size for real data. After process restoration, the copy must exist, be readable and have exactly the recorded
positive length. The picker result waits for restoration and checks the copy again before handing it to
the job. A missing, truncated or unrecorded copy produces the existing cannot-read message and closes the
activity. This is a completeness check, not an archive integrity scan; the extraction job handles corrupt
archive contents.

Once per process startup, a background worker removes unregistered sessions strictly older than 24 hours,
using the session directory's modification time. Registration and the age/membership/deletion check share
a lock. Starting another extraction never sweeps the cache. Recent sessions survive loss of the in-memory
registry, and old sessions registered by this process remain protected. Legacy flat `extract_open` cache
files use the same age rule. Finished, failed and cancelled jobs release their own copies in the background.

Cancel immediately publishes the cancelled UI state, dismisses the dialog and finishes the transparent
activity. Metadata queries and asset-descriptor opens receive a `CancellationSignal`. Provider cancellation
and resource closure run separately in the background; a stalled cancellation handler cannot delay the UI
or stream closure. A resource returned after cancellation is closed on the preparation worker. Partial copies
are deleted after preparation unwinds, so an uncooperative provider can delay cleanup without keeping the
activity visible.

Unit coverage is in `ExtractOpenTest`, `ExtractCacheTest` and `ExtractCancellationTest`. Automated device
coverage is in `e2e/extract-open-with.sh`; additional device cases are in
[`e2e/extract-open-with-review.md`](../e2e/extract-open-with-review.md). These changes have not been built or
run on a device in the review worktree; run `./gradlew testDebugUnitTest` on the build machine.
