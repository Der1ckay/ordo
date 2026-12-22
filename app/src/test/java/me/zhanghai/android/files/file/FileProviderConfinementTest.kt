/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.file

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLEncoder

class FileProviderConfinementTest {
    // What Uri.getPath() returns for a URI made by fileProviderUri: the file URI as one encoded segment.
    private fun ordoPath(fileUri: String) = "/" + URLEncoder.encode(fileUri, "UTF-8").replace("+", "%20")

    private fun accepted(uriPath: String?) = FileProviderConfinement.embeddedUri(uriPath)

    @Test fun pathsOrdoCreatesAreAccepted() {
        assertEquals("/storage/emulated/0/Download/a b.txt",
            accepted(ordoPath("file:///storage/emulated/0/Download/a%20b.txt"))!!.path)
        assertEquals("/sdcard/Ünï/日本.txt", accepted(ordoPath("file:///sdcard/%C3%9Cn%C3%AF/%E6%97%A5%E6%9C%AC.txt"))!!.path)
        assertEquals("/a/100%.txt", accepted(ordoPath("file:///a/100%25.txt"))!!.path)
        assertEquals("/a/..b/%2e", accepted(ordoPath("file:///a/..b/%252e"))!!.path)
        assertNotNull(accepted(ordoPath("smb://nas/share/Movies/a.mkv")))
        assertNotNull(accepted(ordoPath("sftp://user@host:22/home/a.txt")))
        assertNotNull(accepted(ordoPath("dav://nas/remote.php/dav/files/a.txt")))
        assertNotNull(accepted(ordoPath("davs://nas:8443/dav/a%20b.txt")))
    }

    @Test fun parentSegmentIsRejectedHoweverItIsEncoded() {
        assertNull(accepted("/file%3A%2F%2F%2Fsdcard%2FDownload%2F..%2F..%2Fdata"))
        // Encoded a second time: the slashes only appear after the next decoding step.
        assertNull(accepted("/file%3A%2F%2F%2Fsdcard%252F..%252F..%252Fdata"))
        assertNull(accepted("/file%3A%2F%2F%2Fsdcard%2F%2e%2e%2Fdata"))
        assertNull(accepted(ordoPath("file:///sdcard/Download/%2e%2e/data")))
        assertNull(accepted(ordoPath("file:///sdcard/Download/%2E%2E/data")))
        assertNull(accepted(ordoPath("file:///sdcard/Download/..%2Fdata")))
    }

    @Test fun trailingAndLeadingDotSegmentsAreRejected() {
        assertNull(accepted(ordoPath("file:///sdcard/Download/..")))
        assertNull(accepted(ordoPath("file:///sdcard/Download/.")))
        assertNull(accepted(ordoPath("file:///sdcard/./Download/a")))
        assertNull(accepted(ordoPath("file:///../data/a")))
        assertNull(accepted(ordoPath("smb://nas/share/../other/a")))
    }

    @Test fun onlyOneEncodedSegmentIsAccepted() {
        val one = ordoPath("file:///sdcard/a.txt")
        assertNull(accepted("$one/b"))
        assertNull(accepted("$one/"))
        assertNull(accepted("$one/.."))
        assertNull(accepted("/file:///sdcard/a.txt"))
        assertNull(accepted(one.removePrefix("/")))
        assertNull(accepted("//$one"))
    }

    @Test fun onlyFileAndOrdosRemoteSchemesAreAccepted() {
        assertNull(accepted(ordoPath("content://com.example.provider/a")))
        assertNull(accepted(ordoPath("http://example.com/a")))
        assertNull(accepted(ordoPath("archive:file:///sdcard/a.zip")))
        assertNull(accepted(ordoPath("jar:file:///sdcard/a.jar!/b")))
        assertNull(accepted(ordoPath("/sdcard/a.txt")))
        assertNull(accepted(ordoPath("file:///sdcard/a.txt?x=1")))
        assertNull(accepted(ordoPath("file:///sdcard/a.txt#x")))
        assertNull(accepted(ordoPath("file://host/sdcard/a.txt")))
        assertNull(accepted(ordoPath("file:sdcard/a.txt")))
        assertNull(accepted(ordoPath("file:///sdcard/a%00.txt")))
    }

    @Test fun emptyOrBrokenPathsAreRejected() {
        assertNull(accepted(null))
        assertNull(accepted(""))
        assertNull(accepted("/"))
        assertNull(accepted("/%"))
        assertNull(accepted("/file%3A%2F%2F%2Fa%ZZ"))
    }

    @Test fun replacedBytesAreRejectedInEveryStep() {
        assertNull(accepted("/file%3A%2F%2F%2Fdir%2Fbad%FFlink"))
        assertNull(accepted("/file%3A%2F%2F%2Fdir%2Fbad%25FFlink"))
        assertNull(accepted("/file%3A%2F%2F%2Fdir%2Fbad%25EF%25BF%25BDlink"))
        assertNull(accepted("/file%3A%2F%2F%2Fdir%2Fbad\uFFFDlink"))
    }

    @Test fun anotherAppMayOnlyReachAPlainLocalFile() {
        assertNotNull(FileProviderConfinement.embeddedLocalUri(ordoPath("file:///storage/emulated/0/a.zip")))
        for (remote in listOf("smb://nas/share/a.zip", "sftp://u@host/a.zip", "ftp://h/a.zip", "ftps://h/a.zip", "ftpes://h/a.zip")) {
            assertNotNull(remote, accepted(ordoPath(remote)))
            assertNull(remote, FileProviderConfinement.embeddedLocalUri(ordoPath(remote)))
        }
        assertNull(FileProviderConfinement.embeddedLocalUri(null))
    }

    @Test fun remoteNamesRefuseBackslashQueryAndFragment() {
        assertNull(accepted(ordoPath("smb://nas/share/..%5Cother/a")))
        assertNull(accepted(ordoPath("smb://nas/share/%5c..%5ca")))
        assertNull(accepted(ordoPath("sftp://u@host/a%5Cb")))
        assertNull(accepted(ordoPath("smb://nas/share/a?x=1")))
        assertNull(accepted(ordoPath("sftp://u@host/a?x=1")))
        assertNull(accepted(ordoPath("smb://nas/share/a#x")))
        assertNull(accepted(ordoPath("file:///sdcard/a.txt#x")))
        // The FTP server's mode and encoding are the only query Ordo makes.
        assertNotNull(accepted(ordoPath("ftp://h/a.zip?mode=passive&encoding=UTF-8")))
        assertNull(accepted(ordoPath("ftp://h/a.zip?other=1")))
        assertNull(accepted(ordoPath("ftp://h/a.zip?mode=passive&x=1")))
        assertNull(accepted(ordoPath("ftp://h/a.zip?encoding=a%5Cb")))
        assertNull(accepted(ordoPath("ftp://h/a.zip#x")))
    }
}
