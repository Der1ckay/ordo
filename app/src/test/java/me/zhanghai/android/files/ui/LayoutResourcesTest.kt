/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LayoutResourcesTest {
    private val layouts = File("src/main/res").listFiles { file -> file.name.startsWith("layout") }!!
        .flatMap { it.listFiles { file -> file.extension == "xml" }!!.toList() }

    private fun elements(file: File): List<Element> =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("*").let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }

    @Test
    fun archivePasswordFieldsDoNotOfferToSaveCredentials() {
        // Samsung Pass covered the archive dialogs; server and backup logins may still be saved by a password manager.
        val archiveDialogs = listOf("create_archive_dialog.xml", "archive_password_dialog.xml")
            .map { File("src/main/res/layout/$it") }
        for (file in archiveDialogs) {
            assertEquals(
                file.name, "noExcludeDescendants",
                elements(file).first().getAttribute("android:importantForAutofill")
            )
        }
        val passwordFields = archiveDialogs.flatMap { file ->
            elements(file).filter { it.getAttribute("android:inputType") == "textPassword" }
                .map { file.name to it }
        }
        assertTrue("password fields not found", passwordFields.isNotEmpty())
        for ((fileName, field) in passwordFields) {
            assertEquals(fileName, "no", field.getAttribute("android:importantForAutofill"))
        }
    }

    @Test
    fun fileNameFieldsDoNotOfferSuggestions() {
        val fields = mapOf(
            "name_dialog_name_include.xml" to "@+id/nameEdit",
            "batch_rename_dialog.xml" to "@+id/patternEdit",
            "file_list_fragment_bottom_bar_include.xml" to "@+id/bottomCreateFileNameEdit",
            "file_job_conflict_dialog_view.xml" to "@+id/nameEdit"
        )
        for ((fileName, id) in fields) {
            val field = elements(File("src/main/res/layout/$fileName"))
                .single { it.getAttribute("android:id") == id }
            val inputTypes = field.getAttribute("android:inputType").split('|').toSet()
            assertTrue(fileName, "text" in inputTypes)
            assertTrue(fileName, "textNoSuggestions" in inputTypes)
        }
    }

    @Test
    fun homeSearchFieldStaysInTheTopBar() {
        val searchCard = elements(File("src/main/res/layout/home_fragment.xml"))
            .single { it.getAttribute("android:id") == "@+id/searchCard" }
        val ancestors = generateSequence(searchCard.parentNode) { it.parentNode }.map { it.nodeName }.toList()
        assertTrue("search field is not in the top bar", "eightbitlab.com.blurview.BlurView" in ancestors)
        assertTrue("search field scrolls away", ancestors.none { "ScrollView" in it })
    }

    // One row: side menu, search, assistant, more. Every icon has a TalkBack label and a 48 dp touch target.
    @Test
    fun homeTopBarIconsAreLabelledAndLargeEnough() {
        val buttons = elements(File("src/main/res/layout/home_fragment.xml")).filter { it.tagName == "ImageButton" }
        assertEquals(
            listOf("@+id/menuButton", "@+id/assistantButton", "@+id/moreButton"),
            buttons.map { it.getAttribute("android:id") }
        )
        for (button in buttons) {
            val id = button.getAttribute("android:id")
            assertTrue("$id has no label", button.getAttribute("android:contentDescription").startsWith("@string/"))
            assertEquals(id, "48dp", button.getAttribute("android:layout_width"))
            assertEquals(id, "48dp", button.getAttribute("android:layout_height"))
        }
    }

    @Test
    fun fileItemOverflowButtonsAreLabelled() {
        for (name in listOf("file_item_list.xml", "file_item_grid.xml")) {
            val button = elements(File("src/main/res/layout/$name"))
                .single { it.getAttribute("android:id") == "@+id/menuButton" }
            assertEquals(
                name, "@string/abc_action_menu_overflow_description",
                button.getAttribute("android:contentDescription")
            )
        }
    }

    @Test
    fun homeHasTheSideMenuOfTheFileList() {
        val root = elements(File("src/main/res/layout/home_fragment.xml")).first()
        assertEquals("androidx.drawerlayout.widget.DrawerLayout", root.tagName)
        val fileList = elements(File("src/main/res/layout/file_list_fragment_include.xml"))
        for (layout in listOf(elements(File("src/main/res/layout/home_fragment.xml")), fileList)) {
            val drawer = layout.single { it.getAttribute("android:id") == "@+id/navigationFragment" }
            assertEquals("start", drawer.getAttribute("android:layout_gravity"))
        }
    }

    @Test
    fun waitingUsesOneLoadingAnimation() {
        assertTrue("layouts not found", layouts.size > 50)
        var loadingIndicators = 0
        for (file in layouts) {
            for (element in elements(file)) {
                val name = element.tagName
                assertTrue("${file.name} uses the platform spinner", name != "ProgressBar")
                if (name.endsWith(".CircularProgressIndicator")) {
                    // A ring is only for progress that can show a percentage.
                    assertTrue(
                        "${file.name} spins without the loading animation",
                        element.hasAttribute("app:indicatorSize")
                    )
                }
                if (name.endsWith(".LoadingIndicator")) {
                    ++loadingIndicators
                }
            }
        }
        // The storage scan is not among them: it has its own picture, ScanProgressView, which ends as a chart.
        // The picture editor has one in each of its two layouts (phone, tablet landscape) while the preview renders.
        assertEquals(12, loadingIndicators)
    }

    // Code casts a view by its id; a size variant (layout-w600dp, layout-land) that keeps the old view class under
    // that id crashes only on the devices that load it.
    @Test
    fun aViewIdHasTheSameClassInEveryVariantOfALayout() {
        for ((name, variants) in layouts.groupBy { it.name }.filterValues { it.size > 1 }) {
            val classes = variants.flatMap { file ->
                elements(file).filter { it.hasAttribute("android:id") }
                    .map { it.getAttribute("android:id") to it.tagName }
            }.groupBy({ it.first }, { it.second })
            for ((id, tags) in classes) {
                assertEquals("$name: $id", 1, tags.toSet().size)
            }
        }
    }

    // Settings titles wrap instead of being cut off (German at 320 dp: "Farben vom Hintergr…"). The library's styles
    // for switch and list rows keep the title on one line; Ordo's styles for them do not, and every theme that names
    // a style for the one names Ordo's for the other too.
    @Test
    fun settingsTitlesWrap() {
        val styles = listOf("styles.xml", "styles_material3.xml")
            .flatMap { elements(File("src/main/res/values/$it")) }
            .filter { it.tagName == "style" }
            .filter { style -> listOf("SwitchPreferenceCompat", "DialogPreference").any { it in style.getAttribute("name") } }
        assertEquals(3, styles.size)
        for (style in styles) {
            val items = style.getElementsByTagName("item")
            val singleLine = (0 until items.length).map { items.item(it) as Element }
                .singleOrNull { it.getAttribute("name") == "singleLineTitle" }
            assertEquals(style.getAttribute("name"), "false", singleLine?.textContent)
        }
        for (themes in listOf("themes.xml", "themes_material3.xml")) {
            val items = elements(File("src/main/res/values/$themes")).filter { it.tagName == "item" }
            val switches = items.filter { it.getAttribute("name") == "switchPreferenceCompatStyle" }
            val lists = items.filter { it.getAttribute("name") == "dialogPreferenceStyle" }
            assertTrue(themes, switches.isNotEmpty())
            assertTrue(themes, switches.all { it.textContent.startsWith("@style/Preference.MaterialFiles.") })
            assertTrue(themes, lists.all { it.textContent == "@style/Preference.MaterialFiles.DialogPreference" })
            assertEquals(themes, switches.map { it.parentNode }, lists.map { it.parentNode })
        }
    }
}
