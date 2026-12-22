/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer

import me.zhanghai.android.files.trash.DeleteOffer
import me.zhanghai.android.files.trash.deleteOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerDeleteTest {
    @Test
    fun theTrashIsOfferedOnlyWhenItIsOnAndTheFileCanGoThere() {
        for (offerPermanent in listOf(true, false)) {
            assertTrue(deleteOffer(true, true, offerPermanent) != DeleteOffer.PERMANENT)
            assertEquals(DeleteOffer.PERMANENT, deleteOffer(false, true, offerPermanent))
            assertEquals(DeleteOffer.PERMANENT, deleteOffer(true, false, offerPermanent))
            assertEquals(DeleteOffer.PERMANENT, deleteOffer(false, false, offerPermanent))
        }
    }

    @Test
    fun deletePermanentlyStandsBesideTheTrashOnlyWhileTheSettingIsOn() {
        assertEquals(DeleteOffer.TRASH_OR_PERMANENT, deleteOffer(true, true, offerPermanent = true))
        assertEquals(DeleteOffer.TRASH, deleteOffer(true, true, offerPermanent = false))
    }

    @Test
    fun whatHasNoPathOfOrdosOwnIsNeverDeletable() {
        assertNull(deletablePath(null))
        assertNull(deletablePath("content://media/external/video/media/1"))
        assertNull(deletablePath("https://example.com/a.mp4"))
        assertNull(deletablePath("not a uri"))
    }
}
