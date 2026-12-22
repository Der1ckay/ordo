/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.io.ByteArrayInputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LutStoreTest {
    @Test
    fun builtInLooksAreByteDeterministic() {
        assertEquals(6, BuiltInLookGenerator.keys.size)
        BuiltInLookGenerator.keys.forEach { key ->
            assertArrayEquals(BuiltInLookGenerator.generate(key), BuiltInLookGenerator.generate(key))
            assertEquals(17, CubeLutParser.parse(BuiltInLookGenerator.generate(key)).size)
        }
    }

    @Test
    fun builtInLooksAreDistinctOnADarkColor() {
        val source = floatArrayOf(.18f, .12f, .08f)
        val samples = BuiltInLookGenerator.keys.map { key ->
            FloatArray(3).also { CubeLutParser.parse(BuiltInLookGenerator.generate(key))
                .sample(source[0], source[1], source[2], it) }
        }
        samples.forEachIndexed { index, sample ->
            assertTrue(sample.indices.sumOf { kotlin.math.abs(sample[it] - source[it]).toDouble() } > .02)
            samples.drop(index + 1).forEach { other ->
                assertTrue(sample.indices.sumOf { kotlin.math.abs(sample[it] - other[it]).toDouble() } > .01)
            }
        }
    }

    @Test
    fun importUsesContentHashAndCanResolveStoredLut() {
        val directory = Files.createTempDirectory("ordo-lut-test").toFile()
        try {
            val bytes = BuiltInLookGenerator.generate("warm")
            val store = LutStore(directory)
            val first = store.import(ByteArrayInputStream(bytes))
            val second = store.import(ByteArrayInputStream(bytes))
            assertEquals(first, second)
            assertTrue(Regex("[0-9a-f]{64}").matches(first))
            assertTrue(directory.resolve("$first.cube").isFile)
            assertEquals(17, store.resolve(first)?.size)
        } finally {
            directory.deleteRecursively()
        }
    }
}
