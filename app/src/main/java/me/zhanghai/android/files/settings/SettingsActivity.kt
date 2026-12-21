/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.annotation.XmlRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.add
import androidx.lifecycle.Lifecycle
import androidx.fragment.app.commit
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.ftpserver.FtpServerActivity
import me.zhanghai.android.files.theme.custom.AppAccentActivity
import me.zhanghai.android.files.theme.custom.CustomThemeHelper.OnThemeChangedListener
import me.zhanghai.android.files.theme.night.NightModeHelper.OnNightModeChangedListener
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.getArgsOrNull
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.startActivitySafe

class SettingsActivity : AppActivity(), OnThemeChangedListener, OnNightModeChangedListener, AppAccentActivity {
    // Ordo Musik's and Ordo Video's pages are drawn in that app's colour, so its choice shows at once.
    override val appAccent: SettingLiveData<String>?
        get() = when (section) {
            SECTION_MUSIC -> Settings.MUSIC_ACCENT
            SECTION_VIDEO -> Settings.VIDEO_ACCENT
            else -> null
        }

    private var isRestarting = false

    /** Null for the overview; otherwise one of [SECTIONS]. */
    val section: String?
        get() = args?.section?.takeIf { it in ALL_SECTIONS }

    /** The row a search hit asks this page to scroll to and mark ([SettingsSearchEntry.target]). */
    val highlight: String?
        get() = args?.highlight

    private val args: Args?
        // An intent from an older version or another app may not unparcel as these Args: then show the overview.
        get() = runCatching { intent.extras?.getArgsOrNull<Args>() }.getOrNull()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The state carried over by restart() stays in this process: this activity is exported, and a saved state
        // Bundle from another app's intent could make it restore fragments of that app's choosing.
        val savedInstanceState = savedInstanceState ?: restartState.also { restartState = null }
        super.onCreate(savedInstanceState)

        // Calls ensureSubDecor().
        findViewById<View>(android.R.id.content)
        if (savedInstanceState == null) {
            supportFragmentManager.commit { add<SettingsFragment>(android.R.id.content) }
        }
    }

    fun setApplicationLocalesPre33(locales: LocaleListCompat) {
        // HACK: Prevent this activity from being recreated due to locale change.
        delegate.onDestroy()
        AppCompatDelegate.setApplicationLocales(locales)
        restart()
    }

    override fun onThemeChanged(@StyleRes theme: Int) {
        // ActivityCompat.recreate() may call ActivityRecreator.recreate() without calling
        // Activity.recreate(), so we cannot simply override it. To work around this, we just
        // manually call restart().
        restartOrRecreate()
    }

    override fun onNightModeChangedFromHelper(nightMode: Int) {
        // ActivityCompat.recreate() may call ActivityRecreator.recreate() without calling
        // Activity.recreate(), so we cannot simply override it. To work around this, we just
        // manually call restart().
        restartOrRecreate()
    }

    // The overview stays in the back stack under a section: restarting it would start it on top of the section.
    private fun restartOrRecreate() {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) restart() else recreate()
    }

    private fun restart() {
        restartState = Bundle().apply {
            onSaveInstanceState(this)
        }
        finish()
        val intent = SettingsActivity::class.createIntent().putArgs(Args(section))
        startActivitySafe(intent)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        isRestarting = true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return isRestarting || super.dispatchKeyEvent(event)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean {
        return isRestarting || super.dispatchKeyShortcutEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        return isRestarting || super.dispatchTouchEvent(event)
    }

    override fun dispatchTrackballEvent(event: MotionEvent): Boolean {
        return isRestarting || super.dispatchTrackballEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        return isRestarting || super.dispatchGenericMotionEvent(event)
    }

    @Parcelize
    class Args(val section: String? = null, val highlight: String? = null) : ParcelableArgs

    companion object {
        const val SECTION_APPEARANCE = "appearance"
        const val SECTION_FILES = "files"
        const val SECTION_STORAGE = "storage"
        const val SECTION_TRASH = "trash"
        const val SECTION_LAUNCHER_ICONS = "launcher_icons"
        /** Ordo Musik's own settings page (its side menu); not listed in Ordo's overview. */
        const val SECTION_MUSIC = "music"
        /** Ordo Video's own settings page (its library's menu); not listed in Ordo's overview. */
        const val SECTION_VIDEO = "video"
        val SECTIONS = listOf(
            SECTION_APPEARANCE, SECTION_LAUNCHER_ICONS, SECTION_FILES, SECTION_STORAGE, SECTION_TRASH
        )
        val ALL_SECTIONS = SECTIONS + SECTION_MUSIC + SECTION_VIDEO
        /** The FTP server's page is an activity of its own ([FtpServerActivity]); the search covers it as well. */
        const val PAGE_FTP_SERVER = "ftp_server"
        /** The standard folders' page, likewise an activity of its own ([StandardDirectoryListActivity]). */
        const val PAGE_STANDARD_DIRECTORIES = "standard_directories"
        /** Every page of preferences the search reads, after the overview. */
        val SEARCH_PAGES = ALL_SECTIONS + PAGE_FTP_SERVER + PAGE_STANDARD_DIRECTORIES

        private var restartState: Bundle? = null

        fun createIntent(section: String?, highlight: String? = null) =
            when (section) {
                PAGE_FTP_SERVER ->
                    FtpServerActivity::class.createIntent().putExtra(FtpServerActivity.EXTRA_HIGHLIGHT, highlight)
                PAGE_STANDARD_DIRECTORIES -> StandardDirectoryListActivity::class.createIntent()
                    .putExtra(StandardDirectoryListActivity.EXTRA_HIGHLIGHT, highlight)
                else -> SettingsActivity::class.createIntent().putArgs(Args(section, highlight))
            }

        /**
         * The preferences of a page; the overview for null. The search reads its index from these. Not for
         * [PAGE_STANDARD_DIRECTORIES], which has no XML.
         */
        @XmlRes
        fun xmlRes(section: String?): Int =
            when (section) {
                SECTION_APPEARANCE -> R.xml.settings_appearance
                SECTION_FILES -> R.xml.settings_files
                SECTION_STORAGE -> R.xml.settings_storage
                SECTION_TRASH -> R.xml.settings_trash
                SECTION_LAUNCHER_ICONS -> R.xml.settings_launcher_icons
                SECTION_MUSIC -> R.xml.settings_music
                SECTION_VIDEO -> R.xml.settings_video
                PAGE_FTP_SERVER -> R.xml.ftp_server
                else -> R.xml.settings
            }

        @StringRes
        fun titleRes(section: String?): Int =
            when (section) {
                SECTION_APPEARANCE -> R.string.settings_section_appearance
                SECTION_FILES -> R.string.settings_section_files
                SECTION_STORAGE -> R.string.settings_section_storage
                SECTION_TRASH -> R.string.settings_trash_title
                SECTION_LAUNCHER_ICONS -> R.string.settings_section_launcher_icons
                SECTION_MUSIC -> R.string.settings_music_title
                SECTION_VIDEO -> R.string.settings_video_title
                PAGE_FTP_SERVER -> R.string.ftp_server_title
                PAGE_STANDARD_DIRECTORIES -> R.string.settings_standard_directories_title
                else -> R.string.settings_title
            }
    }
}
