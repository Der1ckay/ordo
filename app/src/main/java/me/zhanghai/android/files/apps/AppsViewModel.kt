/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.apps

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import java.io.File
import java.text.Collator
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppEntry(
    val info: ApplicationInfo,
    val label: String,
    val versionName: String?,
    val apkFiles: List<File>
) {
    val packageName: String
        get() = info.packageName

    // Read once where the entry is made (on the IO dispatcher), not by every bind on the main thread.
    val size: Long = apkFiles.sumOf { it.length() }

    val isSystem: Boolean
        get() = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
}

class AppsViewModel(application: Application) : AndroidViewModel(application) {
    private val _apps = MutableLiveData<List<AppEntry>>()
    val apps: LiveData<List<AppEntry>> = _apps

    var showSystemApps = false
        private set

    // Null until the first load ends, so that a query set before it does not show the empty state.
    private var loadedApps: List<AppEntry>? = null

    var query = ""
        set(value) {
            field = value
            publish()
        }

    private var loadJob: Job? = null

    init {
        reload()
    }

    fun setShowSystemApps(show: Boolean) {
        showSystemApps = show
        reload()
    }

    private fun publish() {
        val apps = loadedApps ?: return
        _apps.value = apps.filter { matchesQuery(it.label, it.packageName, query) }
    }

    fun reload() {
        val packageManager = getApplication<Application>().packageManager
        val showSystemApps = showSystemApps
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loadedApps = withContext(Dispatchers.IO) {
                val collator = Collator.getInstance()
                @Suppress("DEPRECATION")
                packageManager.getInstalledApplications(0)
                    .filter { showSystemApps || it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                    .map { info ->
                        val versionName = try {
                            @Suppress("DEPRECATION")
                            packageManager.getPackageInfo(info.packageName, 0).versionName
                        } catch (e: PackageManager.NameNotFoundException) {
                            null
                        }
                        AppEntry(
                            info, info.loadLabel(packageManager).toString(), versionName,
                            listOf(info.sourceDir).plus(info.splitSourceDirs.orEmpty())
                                .map { File(it) }
                        )
                    }
                    .sortedWith { a, b -> collator.compare(a.label, b.label) }
            }
            publish()
        }
    }

    // Writes the APK(s) to Download/Ordo APKs; split apps get a folder with every part.
    fun backup(app: AppEntry, onDone: (File?) -> Unit) {
        viewModelScope.launch {
            val target = withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    val directory = File(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS
                        ), BACKUP_DIRECTORY_NAME
                    )
                    writeBackup(
                        app.apkFiles, directory,
                        backupFileName(app.label, app.packageName, app.versionName)
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }
            onDone(target)
        }
    }

    companion object {
        const val BACKUP_DIRECTORY_NAME = "Ordo APKs"

        private val MARKS = Regex("\\p{Mn}+")

        private fun fold(text: String): String =
            MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

        // The label matches without case and accents ("uber" finds "Über"), the package name without case.
        fun matchesQuery(label: String, packageName: String, query: String): Boolean {
            val text = query.trim()
            return text.isEmpty() || fold(text) in fold(label) || packageName.contains(text, true)
        }

        /** Copies the APK(s) to [directory]; a failed copy removes the file or folder it created. */
        fun writeBackup(apkFiles: List<File>, directory: File, baseName: String): File {
            val target = File(directory, if (apkFiles.size == 1) "$baseName.apk" else baseName)
            val existed = target.exists()
            try {
                if (apkFiles.size == 1) {
                    apkFiles[0].copyTo(target, true)
                } else {
                    apkFiles.forEach { it.copyTo(File(target, it.name), true) }
                }
            } catch (e: Exception) {
                // shortcut: an earlier backup of the same app and version is left as it is.
                if (!existed) target.deleteRecursively()
                throw e
            }
            return target
        }

        // The package name keeps two apps with the same label and version apart.
        fun backupFileName(label: String, packageName: String, versionName: String?): String {
            val name = (if (versionName.isNullOrBlank()) label else "$label $versionName") +
                " ($packageName)"
            return name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimStart('.').trim()
                .ifEmpty { "app" }
        }
    }
}
