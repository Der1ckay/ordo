# Open-with extraction: second-review device cases

Status: pending device verification. Run `extract-open-with.sh --write <serial>` first. Use a debuggable
Ordo build and a separate test content provider that can delay query, delay open, stream in chunks, and
report a chosen display name/size. The repository does not currently include that provider fixture.
Use only disposable archives and destinations. Record device, Android version, build and result for each case.

1. **Archive name and repeat extraction.** The script checks `ordo-e2e-open.zip` through both URI schemes,
   including `Download/ordo-e2e-open/hello.txt` and the nested file. The content case must then offer to merge
   `ordo-e2e-open` on repetition. Skip the merge and verify the previous contents remain unchanged. A skipped
   MediaStore case is not evidence that content extraction passed; rerun with the test provider.
2. **Two concurrent extractions.** Let provider A pause halfway through a copy, then start B through another
   VIEW intent. Resume A. Both pickers must extract their complete archives. Inspect `run-as <package>` cache
   entries: each copy has a different UUID parent and its original basename; neither session disappears while
   its preparation or extraction job is active. Each job removes its own session on success, failure and cancel.
3. **Process death and restoration.** Open A's picker, press Home, and use `am kill <package>` after it becomes
   eligible for background killing (do not force-stop, which discards the task). Verify the PID actually ended.
   Start B, then return to A's saved task through Recents. A must still extract if its copy is under 24 hours old.
   Repeat after deleting only A's cache archive with `run-as`, and after truncating it. Confirming A's picker
   must show the existing cannot-read message and close without submitting an extraction job. Also rotate
   immediately around picker confirmation to check that restoration validation neither loses nor repeats it.
4. **Startup age rule.** In the stopped debug app's cache, prepare disposable session directories with mtimes
   older than 24 hours and younger than 24 hours, containing partial and completed copies. Start the ordinary
   home screen without an extraction intent. Only the old unregistered directories must disappear. During the
   same process, create another old disposable session and start an extraction: no second startup sweep must
   run. Unit tests cover the exact 24-hour boundary deterministically without relying on device clock timing.
5. **UTF-8 names.** Make the provider report 75 copies of `旅` followed by `.zip` (229 UTF-8 bytes). Verify the
   cache basename is unchanged and the output folder has those 75 characters. Also report an oversized CJK
   name and an emoji name ending in `.zip`, and an oversized name ending in `.tar.gz`. Inspect that the cached
   names are at most 255 UTF-8 bytes, retain their extensions and contain no broken surrogate pairs. Extract
   them successfully. The oversized names can be virtual provider metadata, not on-disk fixture names.
6. **Cancel during provider preparation.** Separately stall the provider's metadata query, asset open, and
   stream read. Tap Cancel (also test Back) while each is stalled. The dialog and transparent activity must
   disappear without waiting for the provider. Confirm the provider receives cancellation for query/open.
   Release the stalled call: any returned descriptor must close, no picker may appear, and the partial session
   must be removed after the worker finishes. Repeat with a provider that ignores cancellation until released.
   Inspect debug StrictMode/logcat for main-thread disk I/O and leaked descriptors.
7. **Incomplete and failed copies.** Return fewer or more bytes than a reported positive size, return an empty
   stream, throw during read, and simulate insufficient space on a disposable emulator. No picker may be
   launched for an incomplete copy; use the existing cannot-read or no-space message and remove its session.

Clean up only these fixtures and their destinations. Do not clear the app's entire cache or alter the device
clock to exercise age handling.
