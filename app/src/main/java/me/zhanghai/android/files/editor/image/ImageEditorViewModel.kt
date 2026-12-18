/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.probeFallbackImageFormat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImageEditorUiState(
    val preview: Bitmap? = null,
    val originalPreview: Bitmap? = null,
    val recipe: EditRecipe = EditRecipe(emptyList()),
    val dirty: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loading: Boolean = true,
    val exportProgress: Float? = null,
    val exportedFile: File? = null,
    val error: Boolean = false,
    val unknownOperations: Boolean = false,
    // The saved edit could not be read (damaged, or from a newer version): the original is shown instead.
    val savedRecipeUnreadable: Boolean = false,
    val looks: List<LookPreview> = emptyList(),
    val savedLooks: List<SavedLookPreview> = emptyList(),
    val lookBasePreview: Bitmap? = null,
    val histogram: Histogram? = null,
    val clippingOverlay: ClippingOverlay? = null,
    /** Title of the progress dialog: exporting, or one of the AI steps that also write a copy. */
    val exportTitle: Int = R.string.image_editor_exporting,
)

data class LookPreview(val lutId: String, val key: String?, val title: String, val bitmap: Bitmap?)

data class SavedLookPreview(val look: SavedLook, val bitmap: Bitmap?)

class ImageEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableUiState = MutableStateFlow(ImageEditorUiState())
    val uiState: StateFlow<ImageEditorUiState> = mutableUiState.asStateFlow()

    private lateinit var sourceFile: File
    private lateinit var store: EditRecipeStore
    private lateinit var lutStore: LutStore
    private lateinit var savedLookStore: SavedLookStore
    private var savedLooks: List<SavedLookPreview> = emptyList()
    private lateinit var editor: ImageEditorState
    private lateinit var sourcePreview: Bitmap
    private lateinit var originalHistogram: Histogram
    private lateinit var originalClippingOverlay: ClippingOverlay
    private var previewEdge = 0
    private var renderJob: Job? = null
    private var exportJob: Job? = null
    private var looksJob: Job? = null
    private var looks: List<LookPreview> = emptyList()
    private var lookBasePreview: Bitmap? = null
    private var lookPreviewRecipe: EditRecipe? = null
    private val lookPreviewCache = mutableMapOf<String, Bitmap>()
    private var lookPreviewsActive = false
    private var cropping = false
    private var keepUnreadableBackup = false

    fun initialize(file: File, previewEdge: Int, draftJson: String? = null) {
        if (::sourceFile.isInitialized) return
        require(previewEdge > 0)
        this.previewEdge = previewEdge
        sourceFile = file
        store = EditRecipeStore(File(getApplication<Application>().applicationInfo.dataDir, "no_backup/image-edit-recipes").toPath())
        lutStore = LutStore(File(getApplication<Application>().applicationInfo.dataDir, "no_backup/image-edit-luts")) // path only: initialize runs on the main thread
        savedLookStore = SavedLookStore(File(getApplication<Application>().applicationInfo.dataDir, "no_backup/image-edit-looks"))
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    // A recipe this version cannot read must not lock the picture out of the editor.
                    val loadedRecipe = try {
                        store.load(file.toPath())
                    } catch (_: Exception) {
                        keepUnreadableBackup = true
                        null
                    }
                    val builtIns = lutStore.ensureBuiltInLooks()
                    savedLooks = savedLookStore.list().map { SavedLookPreview(it, null) }
                    val recipe = loadedRecipe?.recipe ?: EditRecipe(emptyList())
                    looks = builtIns.map { LookPreview(it.lutId, it.key, it.key, null) }
                    recipe.operations.filterIsInstance<LutOperation>().lastOrNull()?.let { operation ->
                        if (looks.none { it.lutId == operation.lutId }) {
                            lutStore.resolve(operation.lutId)?.let { lut ->
                                looks = looks + LookPreview(operation.lutId, null,
                                    lut.title?.takeIf(String::isNotBlank) ?: operation.lutId.take(12), null)
                            }
                        }
                    }
                    val missingLut = recipe.operations.filterIsInstance<LutOperation>()
                        .any { !lutStore.contains(it.lutId) }
                    Triple(decodeOriented(file, previewEdge), recipe,
                        loadedRecipe?.unknownOperationTypes?.isNotEmpty() == true || missingLut)
                }
                sourcePreview = loaded.first
                val sourceAnalysis = withContext(Dispatchers.Default) { analyzePreview(sourcePreview) }
                originalHistogram = sourceAnalysis.histogram
                originalClippingOverlay = sourceAnalysis.clippingOverlay
                // Unsaved edits that survived process death (see draftJson) replace the saved recipe but keep it as the baseline.
                val draft = draftJson?.let { runCatching { EditRecipe.parse(it).recipe }.getOrNull() }
                val sourceSize = ImageSize(sourcePreview.width, sourcePreview.height)
                editor = if (draft != null) ImageEditorState(draft, loaded.second, sourceSize)
                    else ImageEditorState(loaded.second, sourceSize = sourceSize)
                if (editor.recipe.operations.isEmpty()) {
                    mutableUiState.update { it.snapshot(sourcePreview, sourcePreview, loaded.third, sourceAnalysis) }
                } else {
                    mutableUiState.update { it.snapshot(originalPreview = sourcePreview, unknown = loaded.third) }
                    requestPreview(immediate = true)
                }
                if (keepUnreadableBackup) mutableUiState.update { it.copy(savedRecipeUnreadable = true) }
            } catch (_: Exception) {
                mutableUiState.update { it.copy(loading = false, error = true) }
            }
        }
    }

    /**
     * While the crop tool is open the preview leaves the crop out, so that the frame can sit on the
     * whole picture. Every other operation, rotation included, stays visible.
     */
    fun setCropping(active: Boolean) {
        if (cropping == active) return
        cropping = active
        if (!::editor.isInitialized) return
        requestPreview(immediate = true)
    }

    // −/+ and the ruler are live before the picture has loaded (monkey seed 1213); until then there is nothing to edit.
    fun beginChange() {
        if (::editor.isInitialized) editor.beginChange()
    }

    /** Closes a change left open, such as a held −/+ whose view went away before the finger lifted. */
    fun endChange() {
        if (!::editor.isInitialized) return
        editor.endChange()
        publishAndRender()
    }

    fun set(operation: EditOperation, final: Boolean = true) {
        if (!::editor.isInitialized) return
        editor.set(operation)
        if (final) editor.endChange()
        publishAndRender()
    }

    fun addLocal(operation: LocalAdjustmentOperation): Int {
        if (!::editor.isInitialized) return -1
        val index = editor.addLocal(operation)
        publishAndRender()
        return index
    }

    fun updateLocal(index: Int, operation: LocalAdjustmentOperation, final: Boolean = true) {
        if (!::editor.isInitialized) return
        if (!final) editor.beginChange()
        editor.updateLocal(index, operation, final)
        publishAndRender()
    }

    fun updateHeal(operation: HealOperation) {
        if (!::editor.isInitialized) return
        editor.updateHeal(operation)
        publishAndRender()
    }

    /** Moves a layer up or down the stack; returns its new index. */
    fun moveLocal(index: Int, direction: Int): Int {
        if (!::editor.isInitialized) return index
        val moved = editor.moveLocal(index, direction)
        publishAndRender()
        return moved
    }

    fun removeLocal(index: Int) {
        if (!::editor.isInitialized) return
        editor.removeLocal(index)
        publishAndRender()
    }

    fun undo() { if (::editor.isInitialized && editor.undo()) publishAndRender() }
    fun redo() { if (::editor.isInitialized && editor.redo()) publishAndRender() }
    // "Reset all" is in the menu while a big picture still loads, or after loading failed.
    fun reset() { if (!::editor.isInitialized) return; editor.reset(); publishAndRender() }

    fun autoAdjust() {
        if (!::originalHistogram.isInitialized || !::editor.isInitialized) return
        editor.setAll(me.zhanghai.android.files.editor.image.autoAdjust(originalHistogram))
        publishAndRender()
    }

    fun clearLook() {
        if (!::editor.isInitialized) return
        editor.remove("lut")
        publishAndRender()
    }

    fun setLookPreviewsActive(active: Boolean) {
        lookPreviewsActive = active
        if (!active) looksJob?.cancel()
    }

    fun prepareLookPreviews(immediate: Boolean = true) {
        if (!::editor.isInitialized) return
        lookPreviewsActive = true
        val baseRecipe = lookPreviewBaseRecipe(editor.recipe)
        val sameBase = baseRecipe == lookPreviewRecipe
        if (sameBase && lookBasePreview != null &&
            looks.all { lookPreviewCache[it.lutId] != null } &&
            savedLooks.all { lookPreviewCache[savedLookKey(it.look)] != null }) {
            val cached = looks.map { it.copy(bitmap = lookPreviewCache[it.lutId]) }
            looks = cached
            savedLooks = savedLooks.map { it.copy(bitmap = lookPreviewCache[savedLookKey(it.look)]) }
            mutableUiState.update { it.copy(
                looks = cached, savedLooks = savedLooks, lookBasePreview = lookBasePreview
            ) }
            return
        }
        if (!sameBase) {
            lookBasePreview = null
            lookPreviewCache.clear()
        }
        val cachedBase = lookBasePreview
        val cachedLooks = lookPreviewCache.toMap()
        looksJob?.cancel()
        looksJob = viewModelScope.launch {
            if (!immediate) delay(LOOK_PREVIEW_DEBOUNCE_MILLIS)
            val dimensions = RecipeRenderer.outputSize(ImageSize(sourcePreview.width, sourcePreview.height), baseRecipe)
            val size = fitInside(dimensions.width, dimensions.height, LOOK_PREVIEW_EDGE)
            val lookList = looks
            val savedList = savedLooks
            val sourceSize = ImageSize(sourcePreview.width, sourcePreview.height)
            val rendered = withContext(Dispatchers.Default) {
                val renderContext = kotlin.coroutines.coroutineContext
                val base = cachedBase ?: BitmapRecipeRenderer.render(
                    sourcePreview, baseRecipe, ImageSize(size.first, size.second),
                    shouldCancel = { !renderContext.isActive }, lutResolver = lutStore)
                val choices = lookList.map { look ->
                    val recipe = EditRecipe(baseRecipe.operations + LutOperation(look.lutId, 1f))
                    val bitmap = cachedLooks[look.lutId] ?: BitmapRecipeRenderer.render(
                        sourcePreview, recipe, ImageSize(size.first, size.second),
                        shouldCancel = { !renderContext.isActive }, lutResolver = lutStore)
                    look.copy(bitmap = bitmap)
                }
                // shortcut: an own Look is previewed on the edit without its LUT, like the built-in ones; a Look
                // without a LUT applied to an edit with one shows that LUT on the picture but not on the tile.
                val saved = savedList.map { preview ->
                    val bitmap = cachedLooks[savedLookKey(preview.look)] ?: BitmapRecipeRenderer.render(
                        sourcePreview, applyLook(baseRecipe, preview.look.recipe, sourceSize),
                        ImageSize(size.first, size.second),
                        shouldCancel = { !renderContext.isActive }, lutResolver = lutStore)
                    preview.copy(bitmap = bitmap)
                }
                Triple(base, choices, saved)
            }
            lookPreviewRecipe = baseRecipe
            lookBasePreview = rendered.first
            if (!sameBase) lookPreviewCache.clear()
            rendered.second.forEach { look -> look.bitmap?.let { lookPreviewCache[look.lutId] = it } }
            rendered.third.forEach { look -> look.bitmap?.let { lookPreviewCache[savedLookKey(look.look)] = it } }
            looks = rendered.second
            // Looks saved, renamed or deleted meanwhile keep their place; only the pictures come from this render.
            savedLooks = savedLooks.map { current ->
                current.copy(bitmap = lookPreviewCache[savedLookKey(current.look)])
            }
            mutableUiState.update { it.copy(
                looks = rendered.second, savedLooks = savedLooks, lookBasePreview = rendered.first
            ) }
        }
    }

    fun importLut(uri: Uri, displayName: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    require(displayName.endsWith(".cube", ignoreCase = true))
                    val input = requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri))
                    val id = lutStore.import(input)
                    val title = lutStore.resolve(id)?.title?.takeIf(String::isNotBlank)
                        ?: displayName.substringBeforeLast('.')
                    LookPreview(id, null, title, null)
                }
            }
            imported.onSuccess { look ->
                looks = looks.filterNot { it.lutId == look.lutId } + look
                // A look can be imported before the picture has loaded; set() and the previews wait for it.
                set(LutOperation(look.lutId, 1f))
                prepareLookPreviews()
            }
            onComplete(imported.isSuccess)
        }
    }

    /** Whether the edit holds anything an own Look could keep. */
    fun canSaveLook(): Boolean = ::editor.isInitialized && lookRecipe(editor.recipe).operations.isNotEmpty()

    /** Saves the edit's picture-independent steps as a Look named [name]; [onComplete] gets whether it worked. */
    fun saveLook(name: String, onComplete: (Boolean) -> Unit = {}) {
        if (!::editor.isInitialized) return onComplete(false)
        val recipe = editor.recipe
        changeSavedLooks(onComplete) { savedLookStore.save(name, recipe) }
    }

    fun renameLook(id: String, name: String, onComplete: (Boolean) -> Unit = {}) =
        changeSavedLooks(onComplete) { savedLookStore.rename(id, name) }

    fun deleteLook(id: String, onComplete: (Boolean) -> Unit = {}) =
        changeSavedLooks(onComplete) { savedLookStore.delete(id) }

    fun applySavedLook(look: SavedLook) {
        if (!::editor.isInitialized) return
        editor.setAll(look.recipe.operations)
        publishAndRender()
    }

    private fun changeSavedLooks(onComplete: (Boolean) -> Unit, change: () -> Unit) {
        if (!::savedLookStore.isInitialized) return onComplete(false)
        viewModelScope.launch {
            val listed = withContext(Dispatchers.IO) {
                runCatching { change(); savedLookStore.list() }
            }
            listed.onSuccess { list ->
                // A renamed Look keeps its picture; the name is not part of the cache key.
                savedLooks = list.map { SavedLookPreview(it, lookPreviewCache[savedLookKey(it)]) }
                mutableUiState.update { it.copy(savedLooks = savedLooks) }
                if (lookPreviewsActive) prepareLookPreviews()
            }
            onComplete(listed.isSuccess)
        }
    }

    /** The unsaved recipe for the fragment's saved state; null when nothing is unsaved. */
    fun draftJson(): String? = if (::editor.isInitialized && editor.isDirty) editor.recipe.toJson() else null

    /** [onComplete] gets the failure, or null when the recipe was saved. */
    fun save(onComplete: (Exception?) -> Unit = {}) {
        if (!::editor.isInitialized) return onComplete(IllegalStateException("Picture not loaded"))
        val recipe = editor.recipe
        viewModelScope.launch {
            val failure = withContext(Dispatchers.IO) {
                try {
                    store.save(sourceFile.toPath(), recipe, keepUnreadableBackup)
                    null
                } catch (e: Exception) {
                    e
                }
            }
            if (failure == null) {
                keepUnreadableBackup = false
                // File lists and the gallery show the new edit badge and thumbnail.
                ImageRecipeChanges.notifyChanged()
            }
            onComplete(failure)
        }
    }

    /** The export result and a failure are shown once; the fragment clears them after showing. */
    fun consumeMessages() {
        // Atomic: export progress and results are written from other threads at the same time.
        mutableUiState.update { if (it.exportedFile != null || it.error) it.copy(exportedFile = null, error = false) else it }
    }

    fun export(options: ImageExportOptions) {
        exportJob?.cancel()
        mutableUiState.update { it.copy(exportProgress = 0f, exportedFile = null) }
        exportJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val output = exportEditedPicture(
                    getApplication(), sourceFile, editor.recipe, lutStore, options,
                    // A read-only source folder (SD card, another app's folder) cannot take the copy: use Pictures instead of failing.
                    output = { extension -> freeExportFile(
                        exportDirectory(sourceFile.parentFile,
                            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)),
                        sourceFile.nameWithoutExtension, extension
                    ) },
                    onProgress = { progress -> mutableUiState.update { it.copy(exportProgress = progress) } },
                    onMissingLut = { mutableUiState.update { it.copy(unknownOperations = true) } }
                )
                // Other galleries learn of the copy now, not at the next system scan.
                me.zhanghai.android.files.provider.linux.media.MediaScanner.scanPaths(listOf(output.path))
                mutableUiState.update { it.copy(exportProgress = null, exportedFile = output) }
            } catch (_: CancellationException) {
                mutableUiState.update { it.copy(exportProgress = null) }
            } catch (_: Exception) {
                mutableUiState.update { it.copy(exportProgress = null, error = true) }
            } catch (_: OutOfMemoryError) {
                // A picture too large for this device's memory says so instead of closing the app.
                mutableUiState.update { it.copy(exportProgress = null, error = true) }
            }
        }
    }

    fun cancelExport() { exportJob?.cancel() }

    private fun publishAndRender() {
        // A selection belongs to the picture it was made on.
        if (cutoutMask != null || tapCutout != null) clearCutout()
        mutableUiState.update { it.snapshot(originalPreview = sourcePreview, unknown = it.unknownOperations) }
        requestPreview(immediate = false)
        if (lookPreviewsActive) prepareLookPreviews(immediate = false)
    }

    private fun requestPreview(immediate: Boolean) {
        renderJob?.cancel()
        // Without the crop, spots and masks move to where their content lies in the uncropped picture.
        val recipe = if (cropping) EditRecipe(keepOnContent(editor.recipe.operations,
            editor.recipe.operations.filterNot { it is CropOperation }, ImageSize(sourcePreview.width, sourcePreview.height)))
            else editor.recipe
        if (recipe.operations.isEmpty()) {
            mutableUiState.update { it.snapshot(
                sourcePreview, sourcePreview, it.unknownOperations,
                PreviewAnalysis(originalHistogram, originalClippingOverlay)
            ) }
            return
        }
        renderJob = viewModelScope.launch {
            if (!immediate) delay(PREVIEW_DEBOUNCE_MILLIS)
            val naturalSize = RecipeRenderer.outputSize(
                ImageSize(sourcePreview.width, sourcePreview.height), recipe
            )
            // When the full preview takes longer than a blink, a coarse pass from a small copy of the source shows
            // every step at once and the full pass follows while the finger rests.
            if (!immediate && fullPreviewMillis > QUICK_PREVIEW_THRESHOLD_MILLIS) {
                val small = quickSource
                val quickSize = RecipeRenderer.outputSize(ImageSize(small.width, small.height), recipe)
                renderPreview(small, recipe, quickSize.width to quickSize.height)?.let { quick ->
                    mutableUiState.update { it.snapshot(quick, sourcePreview, it.unknownOperations) }
                }
            }
            val size = fitInside(naturalSize.width, naturalSize.height, previewEdge)
            val started = SystemClock.uptimeMillis()
            val bitmap = renderPreview(sourcePreview, recipe, size) ?: return@launch
            fullPreviewMillis = SystemClock.uptimeMillis() - started
            val analysis = withContext(Dispatchers.Default) { analyzePreview(bitmap) }
            mutableUiState.update { it.snapshot(
                bitmap, sourcePreview, it.unknownOperations, analysis
            ) }
        }
    }

    private var fullPreviewMillis = Long.MAX_VALUE
    private var quickSourceFor: Pair<Bitmap, Bitmap>? = null
    private val quickSource: Bitmap
        get() = quickSourceFor?.takeIf { it.first === sourcePreview }?.second ?: Bitmap.createScaledBitmap(
            sourcePreview, maxOf(1, sourcePreview.width / QUICK_PREVIEW_DIVISOR),
            maxOf(1, sourcePreview.height / QUICK_PREVIEW_DIVISOR), true
        ).also { quickSourceFor = sourcePreview to it }

    /** Null when the renderer refuses a step; the last good preview stays on screen then. */
    private suspend fun renderPreview(source: Bitmap, recipe: EditRecipe, size: Pair<Int, Int>): Bitmap? = try {
        withContext(Dispatchers.Default) {
            val renderContext = kotlin.coroutines.coroutineContext
            BitmapRecipeRenderer.render(source, recipe, ImageSize(size.first, size.second),
                shouldCancel = { !renderContext.isActive }, lutResolver = lutStore,
                onMissingLut = { mutableUiState.update { it.copy(unknownOperations = true) } })
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    private fun ImageEditorUiState.snapshot(
        preview: Bitmap? = this.preview,
        originalPreview: Bitmap? = this.originalPreview,
        unknown: Boolean,
        analysis: PreviewAnalysis? = null
    ) = copy(
        preview = preview, originalPreview = originalPreview, recipe = editor.recipe,
        dirty = editor.isDirty, canUndo = editor.canUndo, canRedo = editor.canRedo,
        loading = preview == null, error = false, unknownOperations = unknown, looks = looks, savedLooks = savedLooks,
        lookBasePreview = lookBasePreview,
        histogram = analysis?.histogram ?: histogram,
        clippingOverlay = analysis?.clippingOverlay ?: clippingOverlay
    )
}

private data class PreviewAnalysis(val histogram: Histogram, val clippingOverlay: ClippingOverlay)

private fun analyzePreview(bitmap: Bitmap): PreviewAnalysis {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val sampled = IntArray(((bitmap.width + 1) / 2) * ((bitmap.height + 1) / 2))
    var sampledIndex = 0
    for (y in 0 until bitmap.height step 2) for (x in 0 until bitmap.width step 2) {
        sampled[sampledIndex++] = pixels[y * bitmap.width + x]
    }
    return PreviewAnalysis(
        histogramOf(sampled, 1), clippingOverlayOf(bitmap.width, bitmap.height, pixels)
    )
}

private fun clippingOverlayOf(width: Int, height: Int, pixels: IntArray): ClippingOverlay {
    val overlay = IntArray(pixels.size)
    pixels.forEachIndexed { index, color ->
        val red = color ushr 16 and 0xff
        val green = color ushr 8 and 0xff
        val blue = color and 0xff
        val luminance = (54 * red + 183 * green + 19 * blue + 128) ushr 8
        overlay[index] = when {
            luminance >= 254 -> 0x80ff3b30.toInt()
            luminance <= 1 -> 0x800066ff.toInt()
            else -> 0
        }
    }
    return ClippingOverlay(width, height, overlay)
}

/**
 * `<name>-bearbeitet.<ext>`, or `-bearbeitet-2`, `-3` … when that exists: an export never replaces an earlier one.
 */
internal fun freeExportFile(directory: File, name: String, extension: String, suffix: String = "bearbeitet"): File =
    generateSequence(1) { it + 1 }
        .map { File(directory, if (it == 1) "$name-$suffix.$extension" else "$name-$suffix-$it.$extension") }
        .first { !it.exists() }

/**
 * The edited copy of [sourceFile] in the format, size and metadata of [options], written to the file [output] names
 * for the extension. Shared by "Export a copy" and the viewer's Share of the edited version.
 */
internal suspend fun exportEditedPicture(
    application: android.content.Context,
    sourceFile: File,
    recipe: EditRecipe,
    lutStore: LutStore,
    options: ImageExportOptions,
    output: (extension: String) -> File,
    onProgress: (Float) -> Unit,
    onMissingLut: (String) -> Unit = {}
): File {
    val header = sourceFile.readHeader()
    // Full resolution for what Android decodes itself; the native fallback formats keep their safe cap.
    val exportEdge = if (probeFallbackImageFormat(header) != null) EXPORT_EDGE_CAP else null
    val bitmap = decodePictureOriented(application, sourceFile, exportEdge)
    val format = options.format.forPicture(bitmap.hasTransparentPixel(), header.isPngHeader())
    val outputFile = output(format.extension)
    val exportContext = kotlin.coroutines.coroutineContext
    try {
        BitmapRecipeRenderer.export(
            bitmap, recipe, sourceFile, outputFile, format, sourceIsOriented = true,
            maxEdge = options.size.maxEdge, stripMetadata = options.stripMetadata,
            shouldCancel = { !exportContext.isActive }, onProgress = onProgress, lutResolver = lutStore,
            onMissingLut = onMissingLut
        )
    } catch (e: Throwable) {
        outputFile.delete() // no half-written copy after a cancel or a full disk
        throw e
    } finally {
        bitmap.recycle()
    }
    return outputFile
}

private suspend fun ImageEditorViewModel.decodeOriented(file: File, maxEdge: Int?): Bitmap =
    decodePictureOriented(getApplication(), file, maxEdge)

/** Decodes through the shared Coil loader, so HEIC, AVIF and JPEG XL use the same fallback decoders everywhere. */
internal suspend fun decodePictureOriented(application: android.content.Context, file: File, maxEdge: Int?): Bitmap {
    val result = Coil.imageLoader(application).execute(pictureDecodeRequest(application, file, maxEdge))
    require(result is SuccessResult) { "Picture decode failed" }
    return result.drawable.toBitmap(config = Bitmap.Config.ARGB_8888)
}

internal fun pictureDecodeRequest(application: android.content.Context, file: File, maxEdge: Int?): ImageRequest =
    ImageRequest.Builder(application)
        .data(file)
        .size(if (maxEdge == null) coil.size.Size.ORIGINAL else coil.size.Size(maxEdge, maxEdge))
        .scale(Scale.FIT)
        // maxEdge is a cap: an explicit size would otherwise make Coil upscale a small picture to it, and every
        // render step after the decode would pay for the invented pixels (800 × 600 became 2048 × 1536 in the viewer).
        .precision(Precision.INEXACT)
        .allowHardware(false)
        // Callers recycle the result: it must never be the instance in Coil's memory cache.
        .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
        // Never looked up (cache off), but without it Coil's FileKeyer reads lastModified() on the main thread.
        .memoryCacheKey("picture-decode:${file.path}:$maxEdge")
        .build()

/** Cache key of an own Look's preview tile: its id and steps, so an edited file is drawn again. */
private fun savedLookKey(look: SavedLook) = "saved:${look.id}:${look.recipe.hashCode()}"

private fun fitInside(width: Int, height: Int, edge: Int): Pair<Int, Int> {
    val scale = minOf(1f, edge.toFloat() / maxOf(width, height))
    return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
}

private fun File.readHeader(): ByteArray = inputStream().buffered().use { input ->
    val header = ByteArray(64)
    val size = input.read(header)
    if (size <= 0) byteArrayOf() else header.copyOf(size)
}

private const val EXPORT_EDGE_CAP = 4096
private const val PREVIEW_DEBOUNCE_MILLIS = 30L
private const val QUICK_PREVIEW_DIVISOR = 3
private const val QUICK_PREVIEW_THRESHOLD_MILLIS = 120L
private const val LOOK_PREVIEW_DEBOUNCE_MILLIS = 150L
private const val LOOK_PREVIEW_EDGE = 96

/** Beside the original when that folder takes files, otherwise [fallback] (created when missing). */
internal fun exportDirectory(sourceDirectory: File?, fallback: File): File =
    if (sourceDirectory != null && sourceDirectory.canWrite()) sourceDirectory else fallback.also { it.mkdirs() }

