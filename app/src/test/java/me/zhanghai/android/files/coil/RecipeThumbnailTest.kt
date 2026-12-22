/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RecipeThumbnailTest {
    @Test
    fun cacheKeyTracksRecipeContentAndSidecarTimeButPreservesTheUneditedKey() {
        val baseKey = "image-uri:thumbnail-size"
        val json = """{"version":1,"operations":[{"type":"exposure","ev":1.0}]}"""
        val revision = recipeThumbnailRevision(json, 1234L)
        val sameRecipeRevision = recipeThumbnailRevision(json, 1234L)

        assertEquals(baseKey, recipeThumbnailCacheKey(baseKey, null))
        assertEquals(
            recipeThumbnailCacheKey(baseKey, revision),
            recipeThumbnailCacheKey(baseKey, sameRecipeRevision)
        )
        assertNotEquals(
            recipeThumbnailCacheKey(baseKey, revision),
            recipeThumbnailCacheKey(baseKey, recipeThumbnailRevision(json.replace("1.0", "2.0"), 1234L))
        )
        assertNotEquals(
            recipeThumbnailCacheKey(baseKey, revision),
            recipeThumbnailCacheKey(baseKey, recipeThumbnailRevision(json, 1235L))
        )
    }
}
