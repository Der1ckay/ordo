/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

/** Image formats for which Ordo has a native fallback when Android's decoder rejects the file. */
enum class FallbackImageFormat {
    HEIF,
    AVIF,
    JPEG_XL
}

/** Detects the container from bytes, independently of a possibly missing or incorrect MIME type. */
fun probeFallbackImageFormat(bytes: ByteArray): FallbackImageFormat? {
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0x0A.toByte()) {
        return FallbackImageFormat.JPEG_XL
    }
    if (bytes.size >= JXL_CONTAINER_MAGIC.size
        && bytes.regionMatches(0, JXL_CONTAINER_MAGIC)) {
        return FallbackImageFormat.JPEG_XL
    }
    if (bytes.size < 12 || !bytes.regionMatches(4, FTYP)) return null

    // ISO BMFF: major_brand at byte 8, then compatible brands from byte 16.
    val boxSize = bytes.readUInt32(0).coerceAtMost(bytes.size.toLong()).toInt()
    if (boxSize < 12) return null
    val brands = sequence {
        yield(bytes.ascii4(8))
        var offset = 16
        while (offset + 4 <= boxSize) {
            yield(bytes.ascii4(offset))
            offset += 4
        }
    }
    var heif = false
    for (brand in brands) {
        if (brand in AVIF_BRANDS) return FallbackImageFormat.AVIF
        if (brand in HEIF_BRANDS) heif = true
    }
    return if (heif) FallbackImageFormat.HEIF else null
}

private fun ByteArray.regionMatches(offset: Int, expected: ByteArray): Boolean =
    offset >= 0 && offset + expected.size <= size
        && expected.indices.all { this[offset + it] == expected[it] }

private fun ByteArray.readUInt32(offset: Int): Long =
    ((this[offset].toLong() and 0xFF) shl 24) or
        ((this[offset + 1].toLong() and 0xFF) shl 16) or
        ((this[offset + 2].toLong() and 0xFF) shl 8) or
        (this[offset + 3].toLong() and 0xFF)

private fun ByteArray.ascii4(offset: Int): String =
    CharArray(4) { (this[offset + it].toInt() and 0xFF).toChar() }.concatToString()

private val FTYP = byteArrayOf(0x66, 0x74, 0x79, 0x70)
private val JXL_CONTAINER_MAGIC = byteArrayOf(
    0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87.toByte(), 0x0A
)
private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1")
private val AVIF_BRANDS = setOf("avif", "avis")

/** The primary image's 'irot' (quarter turns anticlockwise) and 'imir' (0 left-right, 1 top-bottom, null none). */
internal data class AvifTransform(val quarterTurns: Int, val mirrorAxis: Int?)

/**
 * avif-coder's AV1 path (libavif) returns the coded picture and leaves 'irot'/'imir' to the caller; its HEIC and AV2
 * paths turn the picture themselves. Null when there is nothing to do, the codec is not AV1 or the header is broken.
 */
internal fun readAvifTransform(bytes: ByteArray): AvifTransform? = runCatching {
    val meta = bytes.boxes(0, bytes.size).first { it.type == "meta" }
    val metaBoxes = bytes.boxes(meta.body + 4, meta.end)
    val pitm = metaBoxes.first { it.type == "pitm" }
    val primary = if (bytes[pitm.body] == 0.toByte()) {
        bytes.readUInt16(pitm.body + 4)
    } else {
        bytes.readUInt32(pitm.body + 4)
    }
    val iprp = bytes.children(metaBoxes.first { it.type == "iprp" })
    val properties = bytes.children(iprp.first { it.type == "ipco" })
    if (properties.none { it.type == "av1C" }) return@runCatching null
    val ipma = iprp.first { it.type == "ipma" }
    val version = bytes[ipma.body].toInt()
    val wideIndices = bytes[ipma.body + 3].toInt() and 1 != 0
    var offset = ipma.body + 8
    repeat(bytes.readUInt32(ipma.body + 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) {
        val item = if (version < 1) {
            bytes.readUInt16(offset).also { offset += 2 }
        } else {
            bytes.readUInt32(offset).also { offset += 4 }
        }
        val associations = (0 until (bytes[offset++].toInt() and 0xFF)).map {
            if (wideIndices) (bytes.readUInt16(offset).toInt() and 0x7FFF).also { offset += 2 }
            else bytes[offset++].toInt() and 0x7F
        }
        if (item != primary) return@repeat
        val associated = associations.mapNotNull { properties.getOrNull(it - 1) }
        val turns = associated.firstOrNull { it.type == "irot" }?.let { bytes[it.body].toInt() and 3 } ?: 0
        val mirror = associated.firstOrNull { it.type == "imir" }?.let { bytes[it.body].toInt() and 1 }
        return@runCatching if (turns == 0 && mirror == null) null else AvifTransform(turns, mirror)
    }
    null
}.getOrNull()

private class IsoBox(val type: String, val body: Int, val end: Int)

/** The ISO BMFF boxes between [start] and [end]; a box running past [end] ends the list. */
private fun ByteArray.boxes(start: Int, end: Int): List<IsoBox> {
    val boxes = ArrayList<IsoBox>()
    var offset = start
    while (offset + 8 <= end) {
        var size = readUInt32(offset)
        var header = 8
        if (size == 1L) {
            size = (readUInt32(offset + 8) shl 32) or readUInt32(offset + 12)
            header = 16
        } else if (size == 0L) {
            size = (end - offset).toLong()
        }
        if (size < header || size > end - offset) break
        boxes += IsoBox(ascii4(offset + 4), offset + header, offset + size.toInt())
        offset += size.toInt()
    }
    return boxes
}

private fun ByteArray.children(box: IsoBox): List<IsoBox> = boxes(box.body, box.end)

private fun ByteArray.readUInt16(offset: Int): Long =
    ((this[offset].toLong() and 0xFF) shl 8) or (this[offset + 1].toLong() and 0xFF)
