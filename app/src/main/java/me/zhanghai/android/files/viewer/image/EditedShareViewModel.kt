/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.image

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.zhanghai.android.files.editor.image.EditRecipe
import me.zhanghai.android.files.editor.image.ImageExportOptions
import me.zhanghai.android.files.editor.image.LutStore
import me.zhanghai.android.files.editor.image.exportEditedPicture
import me.zhanghai.android.files.file.AppPrivateStorage

/**
 * Renders the saved edit of a picture into the share cache. The render outlives a rotation; the fragment that is
 * started when it ends hands the file to the share sheet.
 */
class EditedShareViewModel(application: Application) : AndroidViewModel(application) {
    sealed interface State {
        data class Rendering(val progress: Float) : State
        data class Ready(val file: File) : State
        object Failed : State
    }

    private val mutableState = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = mutableState.asStateFlow()
    private var job: Job? = null

    fun render(source: File, recipe: EditRecipe, options: ImageExportOptions) {
        job?.cancel()
        mutableState.value = State.Rendering(0f)
        job = viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            mutableState.value = try {
                State.Ready(exportEditedPicture(
                    app, source, recipe,
                    LutStore(File(app.applicationInfo.dataDir, "no_backup/image-edit-luts")), options,
                    output = { extension ->
                        sharedEditFile(File(app.cacheDir, AppPrivateStorage.SHARED_EDITS_DIRECTORY),
                            source.nameWithoutExtension, extension)
                    },
                    onProgress = { progress -> if (isActive) mutableState.value = State.Rendering(progress) }
                ))
            } catch (e: CancellationException) {
                null
            } catch (e: Exception) {
                State.Failed
            } catch (e: OutOfMemoryError) {
                State.Failed
            }
        }
    }

    fun cancel() {
        job?.cancel()
        mutableState.value = null
    }

    /** The result was shown: a later fragment must not share or warn again. */
    fun consume() {
        mutableState.value = null
    }
}

/** Share asks which version only when a saved edit makes the picture on screen differ from the file. */
internal fun shareAsksForVersion(recipe: EditRecipe?): Boolean = recipe?.operations?.isNotEmpty() == true

/**
 * `<name>-bearbeitet.<ext>` in a new random folder inside [directory], emptied first: only the latest shared edit
 * stays in the cache, the name is the one "Export a copy" gives, and every share gets a new, unguessable URI (an app
 * still holding the grant of an earlier share cannot read a later one under the same name).
 */
@Throws(IOException::class)
internal fun sharedEditFile(directory: File, name: String, extension: String): File {
    directory.deleteRecursively()
    val folder = File(directory, java.util.UUID.randomUUID().toString())
    if (!folder.mkdirs()) throw IOException("Cannot create $folder")
    return File(folder, "$name-bearbeitet.$extension")
}
