/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.trash

import org.junit.Assert.assertEquals
import org.junit.Test

class DeleteOfferTest {
    @Test
    fun everyCombinationOfTrashFileAndSetting() {
        // trashEnabled, canTrash, offerPermanent -> offer
        val matrix = listOf(
            Triple(true, true, true) to DeleteOffer.TRASH_OR_PERMANENT,
            Triple(true, true, false) to DeleteOffer.TRASH,
            Triple(true, false, true) to DeleteOffer.PERMANENT,
            Triple(true, false, false) to DeleteOffer.PERMANENT,
            Triple(false, true, true) to DeleteOffer.PERMANENT,
            Triple(false, true, false) to DeleteOffer.PERMANENT,
            Triple(false, false, true) to DeleteOffer.PERMANENT,
            Triple(false, false, false) to DeleteOffer.PERMANENT
        )
        for ((input, expected) in matrix) {
            val (trashEnabled, canTrash, offerPermanent) = input
            assertEquals("$input", expected, deleteOffer(trashEnabled, canTrash, offerPermanent))
        }
    }
}
