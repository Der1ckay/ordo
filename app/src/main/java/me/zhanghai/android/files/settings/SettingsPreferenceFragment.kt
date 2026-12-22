/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.graphics.drawable.VectorDrawable
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.coroutines.launch
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.about.AboutActivity
import me.zhanghai.android.files.about.RateOrdo
import me.zhanghai.android.files.backup.BackupActivity
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.ftpserver.FtpServerActivity
import me.zhanghai.android.files.legal.LegalActivity
import me.zhanghai.android.files.vault.VaultActivity
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.theme.custom.CustomThemeHelper
import me.zhanghai.android.files.theme.custom.ThemeColor
import me.zhanghai.android.files.theme.night.NightMode
import me.zhanghai.android.files.theme.night.NightModeHelper
import me.zhanghai.android.files.ui.Motion
import me.zhanghai.android.files.ui.PreferenceFragmentCompat
import me.zhanghai.android.files.ui.ScrollingViewOnApplyWindowInsetsListener
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.viewer.video.background.VideoBackground
import me.zhanghai.android.files.viewer.video.background.VideoBackgroundRules.PipAvailability

open class SettingsPreferenceFragment : PreferenceFragmentCompat() {
    private var localePreference: LocalePreference? = null
    private var iconSettleCount = 0
    private var musicFoldersDialog: androidx.appcompat.app.AlertDialog? = null
    private val musicFolderLauncher =
        registerForActivityResult(FileListActivity.OpenDirectoryContract(), ::onMusicFolderPicked)

    private val section: String?
        get() = (requireActivity() as SettingsActivity).section

    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(SettingsActivity.xmlRes(section))

        localePreference = preferenceScreen.findPreference(getString(R.string.pref_key_locale))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            localePreference?.setApplicationLocalesPre33 = { locales ->
                val activity = requireActivity() as SettingsActivity
                activity.setApplicationLocalesPre33(locales)
            }
        }
        if (section == SettingsActivity.SECTION_MUSIC) {
            bindMusicFolders()
            preferenceScreen.findPreference<Preference>("music_icon_colors")?.setOnPreferenceClickListener {
                startActivitySafe(SettingsActivity.createIntent(SettingsActivity.SECTION_LAUNCHER_ICONS))
                true
            }
        }
        if (section == SettingsActivity.SECTION_VIDEO) bindVideo()
        if (section == SettingsActivity.SECTION_APPEARANCE) bindHomeHiddenTiles()
        if (section == null) {
            bindOverview()
        } else {
            // Rows without an icon keep the same text start as rows that have one.
            reserveIconSpace(preferenceScreen)
        }
    }

    private fun bindMusicFolders() {
        val preference = preferenceScreen.findPreference<Preference>(
            getString(R.string.pref_key_music_extra_folders)
        ) ?: return
        Settings.MUSIC_EXTRA_FOLDERS.observe(this) { folders ->
            preference.summary = folders.sorted().joinToString("\n")
                .ifEmpty { getString(R.string.settings_music_extra_folders_none) }
        }
        preference.setOnPreferenceClickListener {
            showMusicFoldersDialog()
            true
        }
    }

    /** A compact list editor around Ordo's own path picker; no filesystem work happens on the UI thread. */
    private fun showMusicFoldersDialog() {
        musicFoldersDialog?.dismiss()
        val context = requireContext()
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, 0, padding, padding)
        }
        Settings.MUSIC_EXTRA_FOLDERS.value.orEmpty().sorted().forEach { path ->
            rows.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = path
                    setPadding(0, (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Button(context).apply {
                    setText(R.string.settings_music_extra_folders_remove)
                    contentDescription = getString(R.string.settings_music_extra_folders_remove_named, path)
                    setOnClickListener {
                        Settings.MUSIC_EXTRA_FOLDERS.putValue(
                            Settings.MUSIC_EXTRA_FOLDERS.value.orEmpty() - path
                        )
                        showMusicFoldersDialog()
                    }
                })
            })
        }
        rows.addView(Button(context).apply {
            setText(R.string.settings_music_extra_folders_add)
            setOnClickListener { musicFolderLauncher.launch(null) }
        })
        val scroll = ScrollView(context).apply { addView(rows) }
        musicFoldersDialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.settings_music_extra_folders_title)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .create().also { dialog ->
                dialog.setOnDismissListener { if (musicFoldersDialog === dialog) musicFoldersDialog = null }
                dialog.show()
            }
    }

    private fun onMusicFolderPicked(path: Path?) {
        path ?: return
        if (!path.isLinuxPath) {
            android.widget.Toast.makeText(
                requireContext(), R.string.settings_music_extra_folders_local_only,
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        Settings.MUSIC_EXTRA_FOLDERS.putValue(
            Settings.MUSIC_EXTRA_FOLDERS.value.orEmpty() + path.toFile().absolutePath
        )
        showMusicFoldersDialog()
    }

    override fun onDestroyView() {
        musicFoldersDialog?.dismiss()
        musicFoldersDialog = null
        super.onDestroyView()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val list = view.findViewById<RecyclerView>(androidx.preference.R.id.recycler_view)
        list.clipToPadding = false
        list.setOnApplyWindowInsetsListener(ScrollingViewOnApplyWindowInsetsListener(list))
        // Only on the way in from a search hit, not again after a rotation.
        if (savedInstanceState == null) {
            (requireActivity() as SettingsActivity).highlight?.let { highlightPreference(it) }
        }
    }

    private fun reserveIconSpace(group: PreferenceGroup) {
        for (i in 0 until group.preferenceCount) {
            when (val preference = group.getPreference(i)) {
                is PreferenceCategory -> reserveIconSpace(preference)
                else -> preference.isIconSpaceReserved = true
            }
        }
        group.tintIcons()
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is androidx.preference.ListPreference &&
            preference.key == getString(R.string.pref_key_video_upscaler)) {
            showUpscalerSheet(preference)
        } else if (preference is VisualListPreference) {
            if (parentFragmentManager.findFragmentByTag(DIALOG_FRAGMENT_TAG) == null) {
                displayPreferenceDialog(VisualListPreferenceDialogFragment(), preference.key)
            }
        } else {
            super.onDisplayPreferenceDialog(preference)
        }
    }

    /** "Upscaling" in the Klang sheet frame of the video menus: a symbol and a short explanation per choice. */
    private fun showUpscalerSheet(preference: androidx.preference.ListPreference) {
        val sheet = me.zhanghai.android.files.viewer.audio.KlangSheet(
            requireContext(), R.drawable.video_enhance_icon_24dp, preference.title ?: ""
        )
        sheet.info(getString(R.string.video_settings_upscaler_info))
        val icons = listOf(
            R.drawable.video_upscale_standard_icon_24dp, R.drawable.video_upscale_film_icon_24dp,
            R.drawable.video_upscale_cartoon_icon_24dp, R.drawable.video_upscale_auto_icon_24dp
        )
        val summaries = resources.getStringArray(R.array.video_settings_upscaler_summaries)
        val card = sheet.card(R.drawable.video_enhance_icon_24dp, null)
        val values = preference.entryValues
        preference.entries.forEachIndexed { index, entry ->
            val value = values[index].toString()
            val chosen = value == preference.value
            sheet.row(card, icons.getOrElse(index) { 0 }, entry, summaries.getOrNull(index), sheet.check(chosen)) {
                if (preference.callChangeListener(value)) preference.value = value
                sheet.dialog.dismiss()
            }.isSelected = chosen
        }
        sheet.show()
    }

    /** The home tiles to hide: the summary names them, and the last tile on the home screen cannot go (#315). */
    private fun bindHomeHiddenTiles() {
        val hidden = preferenceScreen.findPreference<androidx.preference.MultiSelectListPreference>(
            getString(R.string.pref_key_home_hidden_tiles)
        ) ?: return
        hidden.summaryProvider = Preference.SummaryProvider<androidx.preference.MultiSelectListPreference> { pref ->
            pref.entryValues.indices.filter { pref.entryValues[it] in pref.values }.joinToString(", ") {
                pref.entries[it]
            }.ifEmpty { getString(R.string.settings_home_hidden_tiles_none) }
        }
        hidden.setOnPreferenceChangeListener { _, value ->
            @Suppress("UNCHECKED_CAST")
            me.zhanghai.android.files.home.HomeTiles.canHide(value as Set<String>).also {
                if (!it) showToast(R.string.settings_home_hidden_tiles_keep_one)
            }
        }
    }

    /**
     * Ordo Video's page: the folders to hide come from the device's videos (read in the background), the summary
     * names the hidden ones; clearing "Continue watching" asks first.
     */
    private fun bindVideo() {
        val hidden = preferenceScreen.findPreference<androidx.preference.MultiSelectListPreference>(
            getString(R.string.pref_key_video_hidden_folders)
        )
        if (hidden != null) {
            hidden.summaryProvider = Preference.SummaryProvider<androidx.preference.MultiSelectListPreference> {
                it.values.map { path ->
                    // The storage root by its name, as in the folder chips (not "0").
                    me.zhanghai.android.files.viewer.video.VideoLibrary.folderName(
                        path, getString(R.string.home_storage_internal), getString(R.string.backup_target_sd)
                    )
                }.sorted().joinToString(", ")
                    .ifEmpty { getString(R.string.video_settings_hidden_folders_none) }
            }
            hidden.isEnabled = false
            val context = requireContext().applicationContext
            // Read while attached: the scan can outlast the page, and getString() then throws (Pixel 9, 14.12.2026).
            val internalName = getString(R.string.home_storage_internal)
            val sdName = getString(R.string.backup_target_sd)
            lifecycleScope.launch {
                val folders = withContext(Dispatchers.IO) {
                    // Every folder with videos, hidden ones included, so a hidden folder can be shown again.
                    me.zhanghai.android.files.viewer.video.VideoLibrary(
                        me.zhanghai.android.files.viewer.video.queryVideos(context), true,
                        java.text.Collator.getInstance(), me.zhanghai.android.files.viewer.video.VideoPrefs.Sort.NAME,
                        internalStorageName = internalName,
                        sdCardName = sdName
                    ).folders.sortedBy { it.name.lowercase() }
                }
                val paths = (folders.map { it.path } + hidden.values).distinct()
                hidden.entries = paths.map { path ->
                    val folder = folders.find { it.path == path }
                    if (folder != null) "${folder.name} (${folder.videos.size})" else path.substringAfterLast('/')
                }.toTypedArray()
                hidden.entryValues = paths.toTypedArray()
                hidden.isEnabled = paths.isNotEmpty()
            }
        }
        preferenceScreen.findPreference<Preference>("video_clear_history")?.setOnPreferenceClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.video_settings_clear_history_confirm)
                .setPositiveButton(R.string.video_settings_clear_history_action) { _, _ ->
                    lifecycleScope.launch {
                        val context = requireContext().applicationContext
                        withContext(Dispatchers.IO) {
                            me.zhanghai.android.files.viewer.video.VideoResumeStore(context).clear()
                            me.zhanghai.android.files.viewer.video.subtitles.SubtitleStore.load(context).clearChoices()
                            me.zhanghai.android.files.viewer.video.picture.PictureAdjustStore.load(context).clear()
                        }
                        android.widget.Toast.makeText(
                            context, R.string.video_settings_clear_history_done, android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
    }

    private fun bindOverview() {
        fun open(key: String, intent: () -> Intent) {
            preferenceScreen.findPreference<Preference>(key)!!.setOnPreferenceClickListener {
                startActivitySafe(intent())
                true
            }
        }
        SettingsActivity.SECTIONS.forEach { section -> open("section_$section") { SettingsActivity.createIntent(section) } }
        open("link_backup") { BackupActivity::class.createIntent() }
        open("link_ftp_server") { FtpServerActivity::class.createIntent() }
        open("link_vault") { VaultActivity::class.createIntent() }
        fun onClick(key: String, action: (android.content.Context) -> Unit) {
            preferenceScreen.findPreference<Preference>(key)!!.setOnPreferenceClickListener {
                action(requireContext())
                true
            }
        }
        onClick("link_rate", RateOrdo::openStore)
        onClick("link_share", RateOrdo::share)
        onClick("link_feedback", RateOrdo::reportIssue)
        open("link_legal") { LegalActivity::class.createIntent() }
        open("link_about") { AboutActivity::class.createIntent() }
        preferenceScreen.findPreference<Preference>("link_about")!!.summary =
            getString(R.string.settings_about_summary, BuildConfig.VERSION_NAME)
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        // Every tappable row gets Ordo's rounded, accent-tinted touch feedback instead of a full-width flash.
        // On sub-pages the first eight icons settle once (scale + fade); with motion off they simply stand.
        listView.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                if (view.isClickable && view.getTag(R.id.ordo_row_ripple) == null) {
                    view.background = ContextCompat.getDrawable(view.context, R.drawable.ordo_row_ripple)
                    view.setTag(R.id.ordo_row_ripple, true)
                }
                if (section != null) settleIcon(view)
            }

            override fun onChildViewDetachedFromWindow(view: View) {}
        })

        val viewLifecycleOwner = viewLifecycleOwner
        // The following may end up passing the same lambda instance to the observer because it has
        // no capture, and result in an IllegalArgumentException "Cannot add the same observer with
        // different lifecycles" if activity is finished and instantly started again. To work around
        // this, always use an instance method reference.
        // https://stackoverflow.com/a/27524543
        //Settings.THEME_COLOR.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        //Settings.MATERIAL_DESIGN_3.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        //Settings.NIGHT_MODE.observe(viewLifecycleOwner) { NightModeHelper.sync() }
        //Settings.BLACK_NIGHT_MODE.observe(viewLifecycleOwner) { CustomThemeHelper.sync() }
        Settings.THEME_COLOR.observe(viewLifecycleOwner, this::onThemeColorChanged)
        Settings.MATERIAL_DESIGN_3.observe(viewLifecycleOwner, this::onMaterialDesign3Changed)
        Settings.NIGHT_MODE.observe(viewLifecycleOwner, this::onNightModeChanged)
        Settings.BLACK_NIGHT_MODE.observe(viewLifecycleOwner, this::onBlackNightModeChanged)
        Settings.ACCENT.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.ACCENT_CUSTOM_COLOR.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.MUSIC_ACCENT_CUSTOM_COLOR.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.VIDEO_ACCENT_CUSTOM_COLOR.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.WALLPAPER_COLORS.observe(viewLifecycleOwner, this::onWallpaperColorsChanged)
        Settings.MUSIC_ACCENT.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.VIDEO_ACCENT.observe(viewLifecycleOwner, this::onAccentChanged)
        Settings.MUSIC_COVER_COLORS.observe(viewLifecycleOwner, this::onMusicCoverColorsChanged)
    }

    // The mini player picture above redraws with the choice (live preview).
    private fun onMusicCoverColorsChanged(coverColors: Boolean) {
        listView?.adapter?.notifyDataSetChanged()
    }

    private fun onAccentChanged(accent: String) {
        CustomThemeHelper.sync()
        // The swatch row and the "Custom colour" row below it describe one choice: redraw both.
        listView?.adapter?.notifyDataSetChanged()
    }

    private fun onWallpaperColorsChanged(wallpaperColors: Boolean) {
        CustomThemeHelper.sync()
    }

    private fun onThemeColorChanged(themeColor: ThemeColor) {
        CustomThemeHelper.sync()
    }

    private fun onMaterialDesign3Changed(isMaterialDesign3: Boolean) {
        CustomThemeHelper.sync()
    }

    private fun onNightModeChanged(nightMode: NightMode) {
        NightModeHelper.sync()
    }

    private fun onBlackNightModeChanged(blackNightMode: Boolean) {
        CustomThemeHelper.sync()
    }

    private fun settleIcon(row: View) {
        if (!Motion.any || iconSettleCount >= ICON_SETTLE_MAX) return
        val icon = row.findViewById<ImageView>(android.R.id.icon) ?: return
        if (icon.visibility != View.VISIBLE || icon.drawable == null) return
        if (icon.getTag(R.id.on_first_sight) != null) return
        val delay = iconSettleCount * ICON_SETTLE_STAGGER_MS
        iconSettleCount++
        icon.setTag(R.id.on_first_sight, true)
        icon.alpha = 0f
        icon.scaleX = 0.85f
        icon.scaleY = 0.85f
        icon.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delay)
            .setDuration(ICON_SETTLE_DURATION_MS)
            .setInterpolator(EMPHASIZED)
            .start()
    }

    override fun onResume() {
        super.onResume()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Refresh locale preference summary because we aren't notified for an external change
            // between system default and the locale that's the current system default.
            localePreference?.notifyChanged()
        }
        if (section == SettingsActivity.SECTION_VIDEO) bindVideoBackPip()
    }

    /** The "on Back" switch needs picture-in-picture; the user may switch it off for Ordo in the system settings. */
    private fun bindVideoBackPip() {
        val preference = preferenceScreen.findPreference<Preference>(getString(R.string.pref_key_video_back_pip))
            ?: return
        val availability = VideoBackground.pipAvailability(requireContext())
        preference.isEnabled = availability == PipAvailability.AVAILABLE
        preference.setSummary(
            when (availability) {
                PipAvailability.AVAILABLE -> R.string.video_settings_back_pip_summary
                PipAvailability.UNSUPPORTED -> R.string.video_settings_back_pip_unsupported
                PipAvailability.DISABLED_FOR_APP -> R.string.video_settings_back_pip_denied
            }
        )
    }

    companion object {
        // @see PreferenceFragmentCompat.DIALOG_FRAGMENT_TAG
        private const val DIALOG_FRAGMENT_TAG = "androidx.preference.PreferenceFragment.DIALOG"
        private const val ICON_SETTLE_MAX = 8
        private const val ICON_SETTLE_STAGGER_MS = 30L
        private const val ICON_SETTLE_DURATION_MS = 240L
        private val EMPHASIZED = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}

/**
 * The symbols of settings rows are white vectors; without a tint they vanish on the light theme. Pictures drawn in code
 * (night mode, black night mode) keep their own colours.
 */
fun PreferenceGroup.tintIcons() {
    val color = context.getColorByAttr(androidx.appcompat.R.attr.colorControlNormal)
    for (i in 0 until preferenceCount) {
        val preference = getPreference(i)
        if (preference is PreferenceGroup) {
            preference.tintIcons()
            continue
        }
        val icon = preference.icon ?: continue
        if (icon is VectorDrawable || icon is VectorDrawableCompat) {
            preference.icon = icon.mutate().apply { setTint(color) }
        }
    }
}
