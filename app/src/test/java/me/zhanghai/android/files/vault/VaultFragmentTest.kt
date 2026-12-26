/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.vault

import android.app.KeyguardManager
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.core.content.getSystemService
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.testing.idleMainUntil
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowDialog

/** The vault screen: what it shows locked and unlocked, and what selection, delete, restore and lock do. */
@RunWith(RobolectricTestRunner::class)
class VaultFragmentTest {
    private lateinit var controller: ActivityController<VaultActivity>

    private val activity: VaultActivity
        get() = controller.get()

    private val fragment: VaultFragment
        get() = activity.supportFragmentManager.fragments.filterIsInstance<VaultFragment>().single()

    private val viewModel: VaultViewModel
        get() = ViewModelProvider(fragment)[VaultViewModel::class.java]

    private val list: RecyclerView
        get() = fragment.requireView().findViewById(R.id.recyclerView)

    @Before
    fun setUp() {
        useRobolectricApplication()
        clearVault()
        application.getSharedPreferences("vault_pin", 0).edit().clear().commit()
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) {
            controller.pause().stop().destroy()
        }
        VaultProvider.revokeAll()
        clearVault()
    }

    private fun add(name: String, addedAt: Long): VaultEntry =
        Vault.store.add("/storage/emulated/0/Download/$name", ByteArray(3000).inputStream(), addedAt)

    private fun launch(secure: Boolean = false) {
        controller = Robolectric.buildActivity(VaultActivity::class.java).create()
        shadowOf(activity.getSystemService<KeyguardManager>()).setIsDeviceSecure(secure)
        controller.start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun unlock(expectedCount: Int) {
        viewModel.unlock()
        idleMainUntil { viewModel.isLoading.value == false && viewModel.items.value?.size == expectedCount }
        layOut()
    }

    private fun openRecent() {
        view<android.widget.LinearLayout>(R.id.folderList).getChildAt(1).performClick()
        layOut()
    }

    private fun layOut() {
        shadowOf(Looper.getMainLooper()).idle()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 1080, 4000)
    }

    private fun <T : View> view(id: Int): T = fragment.requireView().findViewById(id)

    private fun isShown(id: Int): Boolean = view<View>(id).isShown

    // The current Vault grid contains only files; its device-only notice is no longer an adapter row.
    private fun row(index: Int): View = list.findViewHolderForAdapterPosition(index)!!.itemView

    private fun menuItemVisible(id: Int): Boolean =
        view<Toolbar>(R.id.toolbar).menu.findItem(id).isVisible

    private fun findEditText(root: View): EditText? {
        if (root is EditText) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findEditText(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun findText(root: View, text: String): TextView? {
        if (root is TextView && root.text.toString() == text) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findText(root.getChildAt(index), text)?.let { return it }
            }
        }
        return null
    }

    @Test
    fun firstUseAsksToCreateAndConfirmAFourDigitPin() {
        add("a.txt", 1)
        launch(secure = false)
        assertTrue(isShown(R.id.lockedView))
        assertFalse(isShown(R.id.swipeRefreshLayout))
        assertEquals(activity.getString(R.string.vault_pin_setup_title), view<TextView>(R.id.lockedTitle).text)
        assertTrue(isShown(R.id.pinInput))
        assertEquals(4, (view<EditText>(R.id.pinInput).filters.firstOrNull() as? android.text.InputFilter.LengthFilter)?.max)
        // Nothing of the content shows while locked.
        assertEquals(emptyList<VaultEntry>(), viewModel.items.value)
        assertFalse(menuItemVisible(R.id.action_change_pin))
    }

    @Test
    fun vaultUsesItsOwnPinInsteadOfTheDeviceScreenLock() {
        launch(secure = true)
        assertTrue(isShown(R.id.lockedView))
        assertEquals(activity.getString(R.string.vault_pin_setup_title), view<TextView>(R.id.lockedTitle).text)
        assertTrue(isShown(R.id.pinInput))
        assertEquals(false, viewModel.isUnlocked.value)
    }

    @Test
    fun unlockedEmptyVaultSaysSo() {
        launch()
        unlock(0)
        assertFalse(isShown(R.id.lockedView))
        assertTrue(isShown(R.id.emptyView))
        assertEquals("This folder is empty.", view<TextView>(R.id.emptyView).text)
        // No notice row without files.
        assertEquals(0, list.adapter!!.itemCount)
        assertTrue(menuItemVisible(R.id.action_change_pin))
        assertFalse(menuItemVisible(R.id.action_select_all))
    }

    @Test
    fun unlockedVaultShowsFilesInTheGrid() {
        add("old.txt", 1)
        add("new.pdf", 2)
        launch()
        unlock(2)
        openRecent()
        assertFalse(isShown(R.id.emptyView))
        assertEquals(2, list.adapter!!.itemCount)
        assertEquals("new.pdf", row(0).findViewById<TextView>(R.id.nameText).text)
        assertEquals("old.txt", row(1).findViewById<TextView>(R.id.nameText).text)
        val description = row(1).findViewById<TextView>(R.id.descriptionText).text.toString()
        assertTrue(description, description.isNotBlank())
        assertTrue(menuItemVisible(R.id.action_select_all))
    }

    @Test
    fun longPressSelectsFilesAndShowsRestoreActions() {
        add("a.txt", 1)
        add("b.txt", 2)
        launch()
        unlock(2)
        openRecent()
        val originalRowHeight = row(0).height
        row(0).performLongClick()
        layOut()
        assertEquals(originalRowHeight, row(0).height)
        assertTrue(row(0).findViewById<View>(R.id.selectionCheckbox).isShown)
        assertEquals(1, viewModel.selectedIds.size)
        assertEquals(activity.getString(R.string.trash_selected_format, 1), activity.title.toString())
        assertFalse(menuItemVisible(R.id.action_change_pin))
        assertFalse(isShown(R.id.restoreDeleteBar))
        assertTrue(isShown(R.id.moveButton))
        // With a selection, a tap selects instead of opening.
        row(1).performClick()
        layOut()
        assertEquals(2, viewModel.selectedIds.size)
        row(1).performLongClick()
        layOut()
        assertEquals(1, viewModel.selectedIds.size)
        assertEquals(null, viewModel.openedFile.value)
    }

    @Test
    fun tapOpensATextFileInOrdosEditorThroughTheVaultProvider() {
        val entry = add("notes.txt", 1)
        launch()
        unlock(1)
        openRecent()
        row(0).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val intent = shadowOf(activity).nextStartedActivity!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("${activity.packageName}.vault", intent.data!!.authority)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.component!!.className.endsWith("TextEditorInternalActivity"))
        // A viewer is on top: stopping the vault now keeps it unlocked.
        assertEquals(null, viewModel.openedFile.value)
        viewModel.onStop()
        assertEquals(true, viewModel.isUnlocked.value)
        assertTrue(entry.id !in viewModel.selectedIds)
    }

    // Rotating the phone stops and restarts the screen: the vault must stay unlocked and keep listing its files.
    @Test
    fun rotationKeepsTheVaultUnlockedAndListed() {
        add("a.txt", 1)
        launch()
        unlock(1)
        controller.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, viewModel.isUnlocked.value)
        assertEquals(1, viewModel.items.value?.size)
        assertFalse(isShown(R.id.lockedView))
    }

    @Test
    fun deleteAsksAndThenRemovesOnlyTheSelectedFiles() {
        add("kept.txt", 1)
        add("gone.txt", 2)
        launch()
        unlock(2)
        openRecent()
        row(0).performLongClick()
        view<View>(R.id.deletePermanentlyButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(
            activity.resources.getQuantityString(R.plurals.trash_delete_message_format, 1, 1),
            dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        )
        assertEquals(2, Vault.store.entries().size)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleMainUntil { viewModel.items.value?.size == 1 }
        assertEquals(listOf("kept.txt"), Vault.store.entries().map { it.name })
    }


    @Test
    fun rootFolderCreationDialogCreatesFolderWithoutCrashing() {
        launch()
        unlock(0)
        val folderList = view<android.widget.LinearLayout>(R.id.folderList)
        folderList.getChildAt(folderList.childCount - 1).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val input = findEditText(dialog.window!!.decorView)
        assertTrue(input != null)
        input!!.setText("Documents")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleMainUntil { "Documents" in viewModel.sections.value.orEmpty() }
        assertTrue("Documents" in viewModel.sections.value.orEmpty())
    }

    @Test
    fun subfolderCreationDialogCreatesFolderWithoutCrashing() {
        Vault.store.createSection("Pictures")
        launch()
        unlock(0)
        view<android.widget.LinearLayout>(R.id.folderList).getChildAt(0).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        view<View>(R.id.createSubfolderButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val input = findEditText(dialog.window!!.decorView)
        assertTrue(input != null)
        input!!.setText("Cats")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleMainUntil { "Pictures/Cats" in viewModel.sections.value.orEmpty() }
        assertTrue("Pictures/Cats" in viewModel.sections.value.orEmpty())
    }

    @Test
    fun selectAllActionTogglesBetweenSelectAndUnselectAll() {
        add("a.txt", 1)
        add("b.txt", 2)
        launch()
        unlock(2)
        openRecent()

        val selectAction = view<Toolbar>(R.id.toolbar).menu.findItem(R.id.action_select_all)
        assertEquals(activity.getString(R.string.select_all), selectAction.title.toString())
        assertTrue(selectAction.icon != null)

        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        assertEquals(2, viewModel.selectedIds.size)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(activity.getString(R.string.unselect_all),
            view<Toolbar>(R.id.toolbar).menu.findItem(R.id.action_select_all).title.toString())

        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        assertTrue(viewModel.selectedIds.isEmpty())
        assertTrue(isShown(R.id.restoreDeleteBar))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(activity.getString(R.string.select_all),
            view<Toolbar>(R.id.toolbar).menu.findItem(R.id.action_select_all).title.toString())
    }

    @Test
    fun selectAllThenRestoreHandsTheFilesToAJob() {
        add("a.txt", 1)
        add("b.txt", 2)
        launch()
        unlock(2)
        openRecent()
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_select_all))
        assertEquals(2, viewModel.selectedIds.size)
        view<View>(R.id.restoreButton).performClick()
        assertEquals(
            FileJobService::class.java.name, shadowOf(activity.application).nextStartedService?.component?.className
        )
        assertTrue(viewModel.selectedIds.isEmpty())
        // The files stay in the vault until the job has written them out.
        assertEquals(2, Vault.store.entries().size)
    }

    @Test
    fun changePinActionOpensThePinDialogWithoutLockingTheVault() {
        add("a.txt", 1)
        launch()
        unlock(1)
        @Suppress("DEPRECATION")
        fragment.onOptionsItemSelected(RoboMenuItem(R.id.action_change_pin))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, viewModel.isUnlocked.value)
        assertTrue(ShadowDialog.getLatestDialog() is AlertDialog)
        assertFalse(isShown(R.id.lockedView))
    }

    @Test
    fun leavingTheScreenLocksIt() {
        add("a.txt", 1)
        launch()
        unlock(1)
        controller.pause().stop()
        assertEquals(false, viewModel.isUnlocked.value)
        controller.start().resume()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(isShown(R.id.lockedView))
    }

    @Test
    fun upNavigationClosesTheScreen() {
        launch()
        @Suppress("DEPRECATION")
        assertTrue(fragment.onOptionsItemSelected(RoboMenuItem(android.R.id.home)))
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("Leave the Vault?", dialog.findViewById<TextView>(android.R.id.message)!!.text.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertTrue(activity.isFinishing)
    }
    @Test
    fun moveDialogExpandsNestedFoldersWithoutNavigatingAway() {
        val entry = add("photo.jpg", 1)
        Vault.store.createSection("Pictures")
        Vault.store.createFolder("Pictures", "Cats")
        launch()
        unlock(1)
        openRecent()

        row(0).performLongClick()
        view<View>(R.id.moveButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val decor = dialog.window!!.decorView
        assertTrue(findText(decor, "Vault root") != null)
        assertTrue(findText(decor, "Pictures") != null)
        assertTrue(findText(decor, "Move here") != null)
        assertTrue(findText(decor, "Cancel") != null)

        // The whole folder row selects the destination and expands children inline.
        val picturesLabel = findText(decor, "Pictures")!!
        val picturesRow = picturesLabel.parent.parent as ViewGroup
        picturesRow.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(findText(decor, "Cats") != null)

        (findText(decor, "Cats")!!.parent.parent as View).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        findText(decor, "Move here")!!.performClick()

        idleMainUntil { Vault.store.entries().single().section == "Pictures/Cats" }
        assertEquals("Pictures/Cats", Vault.store.entries().single().section)
        assertTrue(viewModel.selectedIds.isEmpty())
    }

    @Test
    fun folderActionsAndFiltersHaveFortyEightDpTouchTargets() {
        Vault.store.createSection("Pictures")
        launch()
        unlock(0)

        val minimum = (48 * activity.resources.displayMetrics.density).toInt()
        val folderList = view<android.widget.LinearLayout>(R.id.folderList)
        val rootAdd = folderList.getChildAt(folderList.childCount - 1)
        assertTrue(rootAdd.layoutParams.width >= minimum)
        assertTrue(rootAdd.layoutParams.height >= minimum)

        folderList.getChildAt(1).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val subfolderAdd = view<View>(R.id.createSubfolderButton)
        assertTrue(subfolderAdd.layoutParams.width >= minimum)
        assertTrue(subfolderAdd.layoutParams.height >= minimum)
        val filters = view<android.widget.LinearLayout>(R.id.categoryFilterItems)
        assertTrue(filters.childCount > 0)
        for (index in 0 until filters.childCount) {
            val filter = filters.getChildAt(index)
            assertTrue(filter.layoutParams.width >= minimum)
            assertTrue(filter.layoutParams.height >= minimum)
        }
    }

    @Test
    fun backClearsSelectionWithoutLeavingTheCurrentFolder() {
        val entry = add("photo.jpg", 1)
        Vault.store.createSection("Pictures")
        Vault.store.moveToSection(listOf(entry), "Pictures")
        launch()
        unlock(1)

        // Open the Pictures root folder from the left navigation pane.
        val folderList = view<android.widget.LinearLayout>(R.id.folderList)
        folderList.getChildAt(0).performClick()
        layOut()
        row(0).performLongClick()
        assertEquals(1, viewModel.selectedIds.size)

        activity.onBackPressedDispatcher.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(viewModel.selectedIds.isEmpty())
        assertFalse(isShown(R.id.restoreDeleteBar))
        assertEquals(activity.getString(R.string.vault_title), activity.title.toString())
        val currentPath = VaultFragment::class.java.getDeclaredField("currentPath").apply {
            isAccessible = true
        }.get(fragment)
        assertEquals("Pictures", currentPath)
    }

}
