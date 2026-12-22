/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.content.ContentValues
import android.net.Uri
import android.content.pm.ProviderInfo
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MidwordWatchProviderTest {
    @Test
    fun providerStartsWithApplicationAndKeepsContentOperationsReadOnly() {
        useRobolectricApplication()
        assertFalse(MidwordWatchProvider().onCreate())

        val provider = MidwordWatchProvider()
        provider.attachInfo(RuntimeEnvironment.getApplication(), ProviderInfo())
        assertTrue(provider.onCreate())

        val uri = Uri.parse("content://me.zhanghai.android.files.test")
        assertNull(provider.query(uri, null, null, null, null))
        assertNull(provider.getType(uri))
        assertNull(provider.insert(uri, ContentValues()))
        assertEquals(0, provider.delete(uri, null, null))
        assertEquals(0, provider.update(uri, ContentValues(), null, null))
    }
}
