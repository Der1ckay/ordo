/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import me.zhanghai.android.libarchive.Archive;
import me.zhanghai.android.libarchive.ArchiveException;

/** Routes the libarchive calls the app makes to {@link FakeLibArchive}; see there. */
@SuppressWarnings({"unchecked", "rawtypes", "unused"})
@Implements(value = Archive.class, isInAndroidSdk = false)
public class ShadowArchive {
    /** Skips loading the JNI library, which is built for Android only. */
    @Implementation
    protected static void __staticInitializer__() {}

    @Implementation
    protected static void setCharset(long archive, byte[] charset) {}

    // Read

    @Implementation
    protected static long readNew() {
        return FakeLibArchive.readNew();
    }

    @Implementation
    protected static void readSupportFilterAll(long archive) {}

    @Implementation
    protected static void readSupportFormatAll(long archive) {}

    @Implementation
    protected static void readSetCallbackData(long archive, Object data) {}

    @Implementation
    protected static void readSetReadCallback(long archive, Archive.ReadCallback callback) {
        FakeLibArchive.read(archive).readCallback = callback;
    }

    @Implementation
    protected static void readSetSkipCallback(long archive, Archive.SkipCallback callback) {
        FakeLibArchive.read(archive).skipCallback = callback;
    }

    @Implementation
    protected static void readSetSeekCallback(long archive, Archive.SeekCallback callback) {
        FakeLibArchive.read(archive).seekCallback = callback;
    }

    @Implementation
    protected static void readAddPassphrase(long archive, byte[] passphrase) {
        FakeLibArchive.read(archive).passphrases.add(
                new String(passphrase, StandardCharsets.UTF_8));
    }

    @Implementation
    protected static void readOpen1(long archive) throws ArchiveException {
        FakeLibArchive.readOpen1(archive);
    }

    @Implementation
    protected static long readNextHeader(long archive) throws ArchiveException {
        return FakeLibArchive.readNextHeader(archive);
    }

    @Implementation
    protected static void readData(long archive, ByteBuffer buffer) throws ArchiveException {
        FakeLibArchive.readData(archive, buffer);
    }

    @Implementation
    protected static void readFree(long archive) {
        FakeLibArchive.readFree(archive);
    }

    // Write

    @Implementation
    protected static long writeNew() {
        return FakeLibArchive.writeNew();
    }

    @Implementation
    protected static void writeSetBytesPerBlock(long archive, int bytesPerBlock) {}

    @Implementation
    protected static void writeSetBytesInLastBlock(long archive, int bytesInLastBlock) {}

    @Implementation
    protected static void writeSetFormat(long archive, int format) {
        FakeLibArchive.write(archive).format = format;
    }

    @Implementation
    protected static void writeAddFilter(long archive, int filter) {
        FakeLibArchive.write(archive).filter = filter;
    }

    @Implementation
    protected static void writeSetPassphrase(long archive, byte[] passphrase) {
        FakeLibArchive.write(archive).passphrase = passphrase;
    }

    @Implementation
    protected static void writeSetFormatOption(long archive, byte[] module, byte[] option,
            byte[] value) {
        FakeLibArchive.write(archive).formatOptions.put(
                new String(option, StandardCharsets.UTF_8),
                new String(value, StandardCharsets.UTF_8));
    }

    @Implementation
    protected static void writeOpen(long archive, Object data, Archive.OpenCallback open,
            Archive.WriteCallback write, Archive.CloseCallback close) throws ArchiveException {
        FakeLibArchive.writeOpen(archive, write);
    }

    @Implementation
    protected static void writeHeader(long archive, long entry) throws ArchiveException {
        FakeLibArchive.writeHeader(archive, entry);
    }

    @Implementation
    protected static void writeData(long archive, ByteBuffer buffer) throws ArchiveException {
        FakeLibArchive.writeData(archive, buffer);
    }

    @Implementation
    protected static void writeFree(long archive) {
        FakeLibArchive.writeFree(archive);
    }
}
