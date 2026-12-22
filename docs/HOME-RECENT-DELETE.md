# Recent files after deletion

A confirmed delete removes matching Recent cards immediately. `RecentDeleteFilter` keeps
those paths hidden after the job ends until a scan started after that completion returns.
A scan from an earlier generation cannot clear that hold. Files still present after a
failed or cancelled delete can then appear again.

Home uses the existing `AutoReload` scheduler for all scans. A running scan finishes before
another starts. Any number of job completions during that scan request one following
refresh, which also absorbs pending MediaStore signals. Job completions and explicit
refreshes bypass the automatic pause once the running scan finishes. Repository scans
remain on `Dispatchers.IO`.

`PendingDeletes` delivers one finish notification per job, including when both cancellation
and the worker's `finally` report completion. Weak keys retain the deduplication marker only
while the job itself is reachable. `OpenFileJob` writes only to the private open cache and
`RestorePreviewJob` only reads the archive, so their finish notifications do not refresh
Recent files. All other job types request a refresh.

While Home is stopped, completion invalidation remains pending until a fresh scan result
arrives. Restarting after rotation requests that refresh; returning from a hidden screen
uses the existing resume reload. Stopping again before a queued refresh starts does not
lose the invalidation.

Regression coverage lives in `AutoReloadTest`, `PendingDeletesTest`,
`RecentReloadGateTest` and `RecentDeleteFilterTest`. `e2e/recent-delete.sh` checks immediate
removal, restore, and cancellation around rotation. Its cancel tap uses a fresh UI lookup
instead of the former fixed wait after rotation. That lookup waits for an idle UI, so the
script does not prove that completion occurred between Home's `onStop` and `onStart`.
