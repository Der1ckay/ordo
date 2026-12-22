/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.view.ViewGroup
import android.widget.EditText
import androidx.annotation.XmlRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceViewHolder
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.filelist.toUserFriendlyString
import me.zhanghai.android.files.storage.FileSystemRoot
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.util.extraPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Host for one settings XML page. The storage list is a single file-system root: the default list also contains
 * the primary volume, and building the navigation roots from that volume looks up a StorageVolume that Robolectric
 * does not have.
 */
internal class PreferenceScreenHostActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_MaterialFiles)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager.commitNow {
                add(android.R.id.content, PreferenceScreenHostFragment())
            }
        }
    }
}

internal class PreferenceScreenHostFragment : me.zhanghai.android.files.ui.PreferenceFragmentCompat() {
    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        val xml = requireActivity().intent.getIntExtra(EXTRA_XML, 0)
        if (xml != 0) {
            addPreferencesFromResource(xml)
        }
    }

    companion object {
        const val EXTRA_XML = "xml"
    }
}

internal fun launchPreferenceScreen(@XmlRes xml: Int): ActivityController<PreferenceScreenHostActivity> {
    useRobolectricApplication()
    Settings.STORAGES.putValue(listOf(FileSystemRoot(null, true)))
    val intent = Intent().putExtra(PreferenceScreenHostFragment.EXTRA_XML, xml)
    val controller = Robolectric.buildActivity(PreferenceScreenHostActivity::class.java, intent)
    controller.setup()
    shadowOf(Looper.getMainLooper()).idle()
    return controller
}

internal fun hostOf(
    controller: ActivityController<PreferenceScreenHostActivity>
): PreferenceScreenHostFragment =
    controller.get().supportFragmentManager.fragments
        .filterIsInstance<PreferenceScreenHostFragment>()
        .single()

internal fun ActivityController<PreferenceScreenHostActivity>.rotate() {
    recreate()
    shadowOf(Looper.getMainLooper()).idle()
}

/** Process death: the saved bundle is restored, retained fragments are not. */
internal fun relaunchFromSavedState(
    controller: ActivityController<PreferenceScreenHostActivity>
): ActivityController<PreferenceScreenHostActivity> {
    val state = Bundle()
    val intent = controller.get().intent
    controller.saveInstanceState(state).pause().stop().destroy()
    val next = Robolectric.buildActivity(PreferenceScreenHostActivity::class.java, intent).setup(state)
    shadowOf(Looper.getMainLooper()).idle()
    return next
}

internal fun Context.defaultPrefs() =
    PreferenceManager.getDefaultSharedPreferences(this)

internal fun idleMain() {
    shadowOf(Looper.getMainLooper()).idle()
}

internal fun bindPreference(activity: Activity, preference: Preference): PreferenceViewHolder {
    val parent = activity.findViewById<ViewGroup>(android.R.id.content)
    val view = android.view.LayoutInflater.from(preference.context)
        .inflate(preference.layoutResource, parent, false)
    parent.addView(view)
    view.measure(
        android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
        android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
    )
    view.layout(0, 0, view.measuredWidth, view.measuredHeight.coerceAtLeast(1))
    val holder = PreferenceViewHolder.createInstanceForTests(view)
    preference.onBindViewHolder(holder)
    return holder
}

internal fun clickForDialog(preference: Preference): AlertDialog {
    preference.performClick()
    idleMain()
    return ShadowDialog.getLatestDialog() as AlertDialog
}

internal fun AlertDialog.clickButton(which: Int) {
    getButton(which)!!.performClick()
    idleMain()
}

internal fun AlertDialog.editText(): EditText = findViewById(android.R.id.edit)!!

/**
 * [PathPreference] reads [PathPreference.persistedPath] while the superclass constructor runs, before a subclass
 * field initializer would have executed.
 */
internal object MemoryPaths {
    var path: Path = Paths.get("/memory")
    var writes: Int = 0
}

internal class MemoryPathPreference : PathPreference {
    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: android.util.AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: android.util.AttributeSet?, defStyleAttr: Int) : super(
        context, attrs, defStyleAttr
    )
    constructor(
        context: Context,
        attrs: android.util.AttributeSet?,
        defStyleAttr: Int,
        defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes)

    override var persistedPath: Path
        get() = MemoryPaths.path
        set(value) {
            MemoryPaths.writes += 1
            MemoryPaths.path = value
        }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class PathPreferenceTest {
    private var controller: ActivityController<PreferenceScreenHostActivity>? = null

    private val activity: PreferenceScreenHostActivity
        get() = controller!!.get()

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
    }

    private fun launch(xml: Int = 0): PreferenceScreenHostFragment {
        controller?.pause()?.stop()?.destroy()
        controller = launchPreferenceScreen(xml)
        return hostOf(controller!!)
    }

    private fun memoryPreference(host: PreferenceScreenHostFragment): MemoryPathPreference {
        MemoryPaths.path = Paths.get("/memory")
        MemoryPaths.writes = 0
        val preference = MemoryPathPreference(activity)
        preference.key = "memory_path"
        host.preferenceScreen.addPreference(preference)
        return preference
    }

    @Test
    fun clickStartsTheDirectoryPickerWithTheCurrentPath() {
        val host = launch()
        val preference = memoryPreference(host)

        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivityForResult!!.intent

        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, started.action)
        assertEquals(Paths.get("/memory"), started.extraPath)
    }

    @Test
    fun resultUpdatesThePathAndIgnoresCancelWrongCodeAndMissingPath() {
        val host = launch()
        val preference = memoryPreference(host)
        val code = preference.key.hashCode() and 0xFFFF
        val picked = Paths.get("/storage/emulated/0/OrdoPicked")

        host.onActivityResult(code, Activity.RESULT_CANCELED, Intent().apply { extraPath = picked })
        assertEquals(Paths.get("/memory"), preference.path)
        assertEquals(0, MemoryPaths.writes)

        host.onActivityResult(code xor 0x1, Activity.RESULT_OK, Intent().apply { extraPath = picked })
        assertEquals(Paths.get("/memory"), preference.path)
        assertEquals(0, MemoryPaths.writes)

        host.onActivityResult(code, Activity.RESULT_OK, Intent())
        assertEquals(Paths.get("/memory"), preference.path)
        assertEquals(0, MemoryPaths.writes)

        host.onActivityResult(code, Activity.RESULT_OK, Intent().apply { extraPath = picked })
        assertEquals(picked, preference.path)
        assertEquals(picked, MemoryPaths.path)
        assertEquals(1, MemoryPaths.writes)
    }

    @Test
    fun assigningTheSamePathDoesNotWriteAgain() {
        val host = launch()
        val preference = memoryPreference(host)
        val picked = Paths.get("/storage/emulated/0/OrdoSame")
        preference.path = picked
        val writes = MemoryPaths.writes

        preference.path = Paths.get("/storage/emulated/0/OrdoSame")

        assertEquals(writes, MemoryPaths.writes)
        assertEquals(picked, preference.path)
    }

    @Test
    fun summaryUsesTheRootNameOrTheFriendlyPath() {
        val host = launch()
        val preference = memoryPreference(host)
        assertNull(preference.summaryProvider)

        preference.path = Paths.get("/")
        assertEquals(
            activity.getString(R.string.storage_file_system_root_title),
            PathPreference.SimpleSummaryProvider.provideSummary(preference).toString()
        )

        val other = Paths.get("/storage/emulated/0/OrdoTest")
        preference.path = other
        assertEquals(
            other.toUserFriendlyString(),
            PathPreference.SimpleSummaryProvider.provideSummary(preference).toString()
        )
        assertEquals("/storage/emulated/0/OrdoTest", preference.path.toUserFriendlyString())
    }

    @Test
    fun missingStoragePermissionStillOpensThePicker() {
        val host = launch()
        val preference = memoryPreference(host)
        shadowOf(application).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            activity.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        )

        preference.performClick()
        idleMain()
        val started = shadowOf(activity).nextStartedActivityForResult!!.intent

        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, started.action)
        assertEquals(preference.path, started.extraPath)
    }

    @Test
    fun inflatedDefaultDirectoryInstallsTheSummaryProvider() {
        val host = launch(R.xml.settings_files)
        val preference = host.findPreference<DefaultDirectoryPreference>(
            activity.getString(R.string.pref_key_file_list_default_directory)
        )!!

        assertSame(PathPreference.SimpleSummaryProvider, preference.summaryProvider)
        assertEquals(preference.path.toUserFriendlyString(), preference.summary.toString())
    }

    @Test
    fun allConstructorsReadTheStoredPath() {
        launch()
        MemoryPaths.path = Paths.get("/ctor")
        MemoryPaths.writes = 0
        val constructed = listOf(
            MemoryPathPreference(activity),
            MemoryPathPreference(activity, null),
            MemoryPathPreference(activity, null, 0),
            MemoryPathPreference(activity, null, 0, 0)
        )

        constructed.forEach { preference ->
            assertEquals(Paths.get("/ctor"), preference.path)
            assertNull(preference.summaryProvider)
        }
        assertEquals(0, MemoryPaths.writes)
    }
}
