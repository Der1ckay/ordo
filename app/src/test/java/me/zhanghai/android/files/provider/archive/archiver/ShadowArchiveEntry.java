/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import me.zhanghai.android.libarchive.ArchiveEntry;

/** The archive entry half of {@link ShadowArchive}. */
@SuppressWarnings("unused")
@Implements(value = ArchiveEntry.class, isInAndroidSdk = false)
public class ShadowArchiveEntry {
    @Implementation
    protected static void __staticInitializer__() {}

    private static FakeLibArchive.Entry e(long entry) {
        return FakeLibArchive.entry(entry);
    }

    @Implementation
    protected static long new2(long archive) {
        return FakeLibArchive.newEntry();
    }

    @Implementation
    protected static void free(long entry) {
        FakeLibArchive.freeEntry(entry);
    }

    // Getters

    @Implementation
    protected static String pathnameUtf8(long entry) {
        return FakeLibArchive.utf8OrNull(e(entry).pathname);
    }

    @Implementation
    protected static byte[] pathname(long entry) {
        return e(entry).pathname;
    }

    @Implementation
    protected static boolean isEncrypted(long entry) {
        return e(entry).password != null;
    }

    @Implementation
    protected static ArchiveEntry.StructStat stat(long entry) {
        FakeLibArchive.Entry fake = e(entry);
        ArchiveEntry.StructStat stat = new ArchiveEntry.StructStat();
        stat.stMode = fake.filetype | fake.perm;
        stat.stSize = fake.size;
        stat.stUid = (int) fake.uid;
        stat.stGid = (int) fake.gid;
        stat.stMtim = timespec(fake.mtimeSec, fake.mtimeNsec);
        stat.stAtim = timespec(fake.atimeSec, fake.atimeNsec);
        stat.stCtim = timespec(0, 0);
        return stat;
    }

    private static ArchiveEntry.StructTimespec timespec(long sec, long nsec) {
        ArchiveEntry.StructTimespec timespec = new ArchiveEntry.StructTimespec();
        timespec.tvSec = sec;
        timespec.tvNsec = nsec;
        return timespec;
    }

    @Implementation
    protected static boolean mtimeIsSet(long entry) {
        return e(entry).mtimeSet;
    }

    @Implementation
    protected static boolean atimeIsSet(long entry) {
        return e(entry).atimeSet;
    }

    @Implementation
    protected static boolean birthtimeIsSet(long entry) {
        return e(entry).birthtimeSet;
    }

    @Implementation
    protected static long birthtime(long entry) {
        return e(entry).birthtimeSec;
    }

    @Implementation
    protected static long birthtimeNsec(long entry) {
        return e(entry).birthtimeNsec;
    }

    @Implementation
    protected static String unameUtf8(long entry) {
        return FakeLibArchive.utf8OrNull(e(entry).uname);
    }

    @Implementation
    protected static byte[] uname(long entry) {
        return e(entry).uname;
    }

    @Implementation
    protected static String gnameUtf8(long entry) {
        return FakeLibArchive.utf8OrNull(e(entry).gname);
    }

    @Implementation
    protected static byte[] gname(long entry) {
        return e(entry).gname;
    }

    @Implementation
    protected static String symlinkUtf8(long entry) {
        return FakeLibArchive.utf8OrNull(e(entry).symlink);
    }

    @Implementation
    protected static byte[] symlink(long entry) {
        return e(entry).symlink;
    }

    // Setters

    @Implementation
    protected static void setPathname(long entry, byte[] pathname) {
        e(entry).pathname = pathname;
    }

    @Implementation
    protected static void setMtime(long entry, long sec, long nsec) {
        FakeLibArchive.Entry fake = e(entry);
        fake.mtimeSet = true;
        fake.mtimeSec = sec;
        fake.mtimeNsec = nsec;
    }

    @Implementation
    protected static void setAtime(long entry, long sec, long nsec) {
        FakeLibArchive.Entry fake = e(entry);
        fake.atimeSet = true;
        fake.atimeSec = sec;
        fake.atimeNsec = nsec;
    }

    @Implementation
    protected static void setBirthtime(long entry, long sec, long nsec) {
        FakeLibArchive.Entry fake = e(entry);
        fake.birthtimeSet = true;
        fake.birthtimeSec = sec;
        fake.birthtimeNsec = nsec;
    }

    @Implementation
    protected static void setFiletype(long entry, int filetype) {
        e(entry).filetype = filetype;
    }

    @Implementation
    protected static void setSize(long entry, long size) {
        e(entry).size = size;
    }

    @Implementation
    protected static void setUid(long entry, long uid) {
        e(entry).uid = uid;
    }

    @Implementation
    protected static void setUname(long entry, byte[] uname) {
        e(entry).uname = uname;
    }

    @Implementation
    protected static void setGid(long entry, long gid) {
        e(entry).gid = gid;
    }

    @Implementation
    protected static void setGname(long entry, byte[] gname) {
        e(entry).gname = gname;
    }

    @Implementation
    protected static void setPerm(long entry, int perm) {
        e(entry).perm = perm;
    }

    @Implementation
    protected static void setSymlink(long entry, byte[] symlink) {
        e(entry).symlink = symlink;
    }
}
