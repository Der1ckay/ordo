# Text editor: external files

`TextEditorActivity` is exported so another app can offer a text document to Ordo. An external
launch accepts only one of these targets:

- a `content://` URI of a provider that does not belong to Ordo, only when the launching intent
  carries `FLAG_GRANT_READ_URI_PERMISSION` for it (the system lets a caller attach that flag only
  for a URI it may grant itself, so a persisted URI permission of Ordo is no reason to refuse). The editor can save to it only when the intent also carries
  `FLAG_GRANT_WRITE_URI_PERMISSION`; otherwise it opens read-only and shows no save action.
  Documents of `com.android.externalstorage.documents` below `Android/data`, `Android/obb` or
  `Android/media` are refused;
- a canonical `file://` path below a currently mounted (`MEDIA_MOUNTED` or `MEDIA_MOUNTED_READ_ONLY`)
  `StorageManager` volume, except paths below `Android/data`, `Android/obb`, or `Android/media`
  (case-insensitive) and the trash (`.OrdoTrash`). Paths with `//` or NUL are refused. Such a path
  always opens read-only: the caller proved no access to it.

The editor rejects every provider authority declared by Ordo's manifest (read from `PackageManager`
at run time) and every authority equal to or starting with `<package>.`, every other URI scheme,
relative or dot-segment paths, failed canonicalisation, and paths outside shared storage. URIs with
unencoded spaces or brackets in the path are quoted first; the authority is never loosened.

For an accepted filesystem path, reads open the file once and validate the `/proc/self/fd` target of
that descriptor, then read at most 1 MiB + 1 byte from it. A save opens the parent directory with
`O_RDONLY|O_DIRECTORY|O_NOFOLLOW` and validates its `/proc/self/fd` target. It then creates a
randomly named temporary file in that directory with `O_CREAT|O_EXCL|O_WRONLY|O_NOFOLLOW` through
`/proc/self/fd/<directory>/`, validates that descriptor, writes and syncs through the same
descriptor, and renames it over the target relative to the directory descriptor. The saved file is
opened with `O_NOFOLLOW` and validated again. `android.system.Os` offers no `renameat`; the rename
uses the `/proc/self/fd/<directory>/` path, which the kernel resolves through the pinned directory.
What remains: the directory itself could be renamed by another app with write access to the same
volume between validation and use; the checks cover its location at validation time only.

Ordo's own file-list, archive cache, vault, edit, open-as-text, and background-notification flows use
the non-exported `TextEditorInternalActivity` trampoline (also offered as an initial intent of the
chooser, so picking Ordo's editor there keeps working). That boundary keeps internal virtual and
private paths working without making them acceptable to another app.
