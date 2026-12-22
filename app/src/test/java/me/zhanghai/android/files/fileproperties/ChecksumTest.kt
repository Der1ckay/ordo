package me.zhanghai.android.files.fileproperties

import me.zhanghai.android.files.fileproperties.checksum.ChecksumInfo
import me.zhanghai.android.files.fileproperties.checksum.computeChecksumInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChecksumTest {
    @Test
    fun computesKnownMd5() {
        val info = computeChecksumInfo("abc".byteInputStream()) { false }!!
        assertEquals("900150983cd24fb0d6963f7d28e17f72", info.checksums[ChecksumInfo.Algorithm.MD5]!!.lowercase())
    }

    @Test
    fun stopsWhenCancelled() {
        assertNull(computeChecksumInfo("abc".byteInputStream()) { true })
    }
}
