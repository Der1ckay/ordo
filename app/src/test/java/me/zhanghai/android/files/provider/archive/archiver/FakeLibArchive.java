/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.archive.archiver;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.zhanghai.android.libarchive.Archive;
import me.zhanghai.android.libarchive.ArchiveException;

/**
 * An in-memory stand-in for the native libarchive, reached through {@link ShadowArchive} and
 * {@link ShadowArchiveEntry} because the JNI library cannot load on the JVM. It writes and reads
 * its own simple container format, but keeps libarchive's contract where the app relies on it:
 * data goes through the registered callbacks, ByteBuffers are used from position to limit and
 * advanced, a second free aborts, and missing or wrong passphrases fail with libarchive's
 * messages.
 */
public final class FakeLibArchive {
    static final byte[] MAGIC = "FAKEARC1".getBytes(StandardCharsets.US_ASCII);
    private static final byte RECORD_ENTRY = 'E';
    private static final byte RECORD_DATA = 'D';

    public static final class Entry {
        public byte[] pathname;
        public boolean mtimeSet;
        public long mtimeSec;
        public long mtimeNsec;
        public boolean atimeSet;
        public long atimeSec;
        public long atimeNsec;
        public boolean birthtimeSet;
        public long birthtimeSec;
        public long birthtimeNsec;
        public int filetype;
        public long size;
        public long uid;
        public byte[] uname;
        public long gid;
        public byte[] gname;
        public int perm;
        public byte[] symlink;
        /** The passphrase the entry was written with, or null when it is not encrypted. */
        public String password;
        public byte[] data = new byte[0];
    }

    public static final class WriteState {
        public Archive.WriteCallback<Object> callback;
        public int format;
        public int filter;
        public byte[] passphrase;
        public final Map<String, String> formatOptions = new HashMap<>();
        public boolean freed;
    }

    public static final class ReadState {
        public Archive.ReadCallback<Object> readCallback;
        public Archive.SkipCallback<Object> skipCallback;
        public Archive.SeekCallback<Object> seekCallback;
        public final List<String> passphrases = new ArrayList<>();
        public List<Entry> entries;
        int nextEntry;
        Entry current;
        int dataOffset;
        boolean freed;
    }

    static final Map<Long, WriteState> writes = new HashMap<>();
    static final Map<Long, ReadState> reads = new HashMap<>();
    static final Map<Long, Entry> entries = new HashMap<>();
    private static long nextHandle = 1;

    /** Thrown once by the next readOpen1, before any data is read. */
    public static ArchiveException nextReadOpenFailure;
    /** Thrown once by the next readData. */
    public static ArchiveException nextReadDataFailure;
    /** The read handles freed so far, in order; a handle freed twice aborts instead. */
    public static final List<Long> freedReads = new ArrayList<>();
    public static int freedWrites;
    public static ReadState lastRead;
    public static WriteState lastWrite;

    private FakeLibArchive() {}

    public static void reset() {
        writes.clear();
        reads.clear();
        entries.clear();
        freedReads.clear();
        freedWrites = 0;
        nextReadOpenFailure = null;
        nextReadDataFailure = null;
        lastRead = null;
        lastWrite = null;
    }

    static synchronized long newHandle() {
        return nextHandle++;
    }

    // Write side

    static long writeNew() {
        long handle = newHandle();
        lastWrite = new WriteState();
        writes.put(handle, lastWrite);
        return handle;
    }

    static WriteState write(long handle) {
        WriteState state = writes.get(handle);
        if (state == null || state.freed) {
            throw new IllegalStateException("No live write archive " + handle);
        }
        return state;
    }

    @SuppressWarnings("unchecked")
    static void writeOpen(long archive, Archive.WriteCallback<?> callback) throws ArchiveException {
        WriteState state = write(archive);
        state.callback = (Archive.WriteCallback<Object>) callback;
        emit(state, MAGIC.clone());
    }

    static void writeHeader(long archive, long entryHandle) throws ArchiveException {
        WriteState state = write(archive);
        Entry entry = entry(entryHandle);
        if (state.passphrase != null) {
            entry.password = new String(state.passphrase, StandardCharsets.UTF_8);
        }
        emit(state, encodeHeader(entry));
    }

    static void writeData(long archive, ByteBuffer buffer) throws ArchiveException {
        WriteState state = write(archive);
        // Like the JNI: the bytes from position to limit, at most one block per call.
        int length = Math.min(buffer.remaining(), 4096);
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(RECORD_DATA);
        writeBytes(out, bytes);
        emit(state, out.toByteArray());
    }

    static void writeFree(long archive) {
        WriteState state = write(archive);
        state.freed = true;
        freedWrites++;
    }

    private static void emit(WriteState state, byte[] bytes) throws ArchiveException {
        if (state.callback == null) {
            throw new ArchiveException(Archive.ERRNO_FATAL, "Archive not opened");
        }
        state.callback.onWrite(0, null, ByteBuffer.wrap(bytes));
    }

    // Read side

    static long readNew() {
        long handle = newHandle();
        lastRead = new ReadState();
        reads.put(handle, lastRead);
        return handle;
    }

    static ReadState read(long handle) {
        ReadState state = reads.get(handle);
        if (state == null) {
            throw new IllegalStateException("No read archive " + handle);
        }
        if (state.freed) {
            throw new AssertionError("libarchive aborts on use after free");
        }
        return state;
    }

    static void readOpen1(long archive) throws ArchiveException {
        ReadState state = read(archive);
        if (nextReadOpenFailure != null) {
            ArchiveException failure = nextReadOpenFailure;
            nextReadOpenFailure = null;
            throw failure;
        }
        // Probe the source the way the seekable ZIP and 7Z readers do.
        if (state.seekCallback != null) {
            long size = state.seekCallback.onSeek(0, null, 0, android.system.OsConstants.SEEK_END);
            state.seekCallback.onSeek(0, null, -size, android.system.OsConstants.SEEK_CUR);
            state.seekCallback.onSeek(0, null, 0, android.system.OsConstants.SEEK_SET);
        }
        if (state.skipCallback != null) {
            state.skipCallback.onSkip(0, null, 0);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            ByteBuffer buffer = state.readCallback.onRead(0, null);
            if (buffer == null) {
                break;
            }
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            out.write(bytes, 0, bytes.length);
        }
        state.entries = decode(out.toByteArray());
    }

    static long readNextHeader(long archive) throws ArchiveException {
        ReadState state = read(archive);
        if (state.nextEntry >= state.entries.size()) {
            state.current = null;
            return 0;
        }
        state.current = state.entries.get(state.nextEntry++);
        state.dataOffset = 0;
        long handle = newHandle();
        entries.put(handle, state.current);
        return handle;
    }

    static void readData(long archive, ByteBuffer buffer) throws ArchiveException {
        ReadState state = read(archive);
        if (nextReadDataFailure != null) {
            ArchiveException failure = nextReadDataFailure;
            nextReadDataFailure = null;
            throw failure;
        }
        Entry entry = state.current;
        if (entry == null) {
            throw new ArchiveException(Archive.ERRNO_FATAL, "No current entry");
        }
        if (entry.password != null && !state.passphrases.contains(entry.password)) {
            // libarchive/archive_read_support_format_zip.c, errno ARCHIVE_ERRNO_MISC.
            throw new ArchiveException(-1, state.passphrases.isEmpty()
                    ? "Passphrase required for this entry" : "Incorrect passphrase");
        }
        int length = Math.min(buffer.remaining(), entry.data.length - state.dataOffset);
        buffer.put(entry.data, state.dataOffset, length);
        state.dataOffset += length;
    }

    static void readFree(long archive) {
        ReadState state = read(archive);
        state.freed = true;
        freedReads.add(archive);
    }

    // Entries

    static long newEntry() {
        long handle = newHandle();
        entries.put(handle, new Entry());
        return handle;
    }

    static Entry entry(long handle) {
        Entry entry = entries.get(handle);
        if (entry == null) {
            throw new IllegalStateException("No entry " + handle);
        }
        return entry;
    }

    static void freeEntry(long handle) {
        if (entries.remove(handle) == null) {
            throw new AssertionError("Entry freed twice: " + handle);
        }
    }

    static String utf8OrNull(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    // Container format

    /** Builds archive bytes directly, e.g. for entry names the app itself would never write. */
    public static byte[] encode(List<Entry> archiveEntries) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(MAGIC, 0, MAGIC.length);
        for (Entry entry : archiveEntries) {
            byte[] header = encodeHeader(entry);
            out.write(header, 0, header.length);
            if (entry.data.length > 0) {
                out.write(RECORD_DATA);
                writeBytes(out, entry.data);
            }
        }
        return out.toByteArray();
    }

    private static byte[] encodeHeader(Entry entry) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(RECORD_ENTRY);
            writeNullable(out, entry.pathname);
            out.writeBoolean(entry.mtimeSet);
            out.writeLong(entry.mtimeSec);
            out.writeLong(entry.mtimeNsec);
            out.writeBoolean(entry.atimeSet);
            out.writeLong(entry.atimeSec);
            out.writeLong(entry.atimeNsec);
            out.writeBoolean(entry.birthtimeSet);
            out.writeLong(entry.birthtimeSec);
            out.writeLong(entry.birthtimeNsec);
            out.writeInt(entry.filetype);
            out.writeLong(entry.size);
            out.writeLong(entry.uid);
            writeNullable(out, entry.uname);
            out.writeLong(entry.gid);
            writeNullable(out, entry.gname);
            out.writeInt(entry.perm);
            writeNullable(out, entry.symlink);
            writeNullable(out, entry.password != null
                    ? entry.password.getBytes(StandardCharsets.UTF_8) : null);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static List<Entry> decode(byte[] bytes) throws ArchiveException {
        if (bytes.length < MAGIC.length) {
            throw new ArchiveException(Archive.ERRNO_FATAL, "Truncated input");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (bytes[i] != MAGIC[i]) {
                throw new ArchiveException(84, "Unrecognized archive format");
            }
        }
        List<Entry> result = new ArrayList<>();
        try {
            DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(
                    bytes, MAGIC.length, bytes.length - MAGIC.length));
            Entry entry = null;
            while (in.available() > 0) {
                byte record = in.readByte();
                if (record == RECORD_ENTRY) {
                    entry = new Entry();
                    entry.pathname = readNullable(in);
                    entry.mtimeSet = in.readBoolean();
                    entry.mtimeSec = in.readLong();
                    entry.mtimeNsec = in.readLong();
                    entry.atimeSet = in.readBoolean();
                    entry.atimeSec = in.readLong();
                    entry.atimeNsec = in.readLong();
                    entry.birthtimeSet = in.readBoolean();
                    entry.birthtimeSec = in.readLong();
                    entry.birthtimeNsec = in.readLong();
                    entry.filetype = in.readInt();
                    entry.size = in.readLong();
                    entry.uid = in.readLong();
                    entry.uname = readNullable(in);
                    entry.gid = in.readLong();
                    entry.gname = readNullable(in);
                    entry.perm = in.readInt();
                    entry.symlink = readNullable(in);
                    byte[] password = readNullable(in);
                    entry.password = password != null
                            ? new String(password, StandardCharsets.UTF_8) : null;
                    result.add(entry);
                } else if (record == RECORD_DATA && entry != null) {
                    byte[] chunk = readNullable(in);
                    byte[] data = new byte[entry.data.length + chunk.length];
                    System.arraycopy(entry.data, 0, data, 0, entry.data.length);
                    System.arraycopy(chunk, 0, data, entry.data.length, chunk.length);
                    entry.data = data;
                } else {
                    throw new ArchiveException(Archive.ERRNO_FATAL, "Damaged archive");
                }
            }
        } catch (IOException e) {
            throw new ArchiveException(Archive.ERRNO_FATAL, "Truncated archive", e);
        }
        return result;
    }

    private static void writeBytes(ByteArrayOutputStream out, byte[] bytes) {
        DataOutputStream data = new DataOutputStream(out);
        try {
            data.writeInt(bytes.length);
            data.write(bytes);
            data.flush();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void writeNullable(DataOutputStream out, byte[] bytes) throws IOException {
        if (bytes == null) {
            out.writeInt(-1);
        } else {
            out.writeInt(bytes.length);
            out.write(bytes);
        }
    }

    private static byte[] readNullable(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0) {
            return null;
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }
}
