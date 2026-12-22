/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.image

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.exifinterface.media.ExifInterface
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import coil.size.Size
import coil.size.ViewSizeResolver
import com.caverock.androidsvg.SVG
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView.DefaultOnImageEventListener
import java8.nio.file.Path
import java8.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import me.zhanghai.android.files.coil.fadeIn
import me.zhanghai.android.files.editor.image.BitmapRecipeRenderer
import me.zhanghai.android.files.editor.image.EditRecipe
import me.zhanghai.android.files.editor.image.decodePictureOriented
import me.zhanghai.android.files.editor.image.EditRecipeStore
import me.zhanghai.android.files.editor.image.ImageSize
import me.zhanghai.android.files.editor.image.LutStore
import me.zhanghai.android.files.coil.FallbackImageFormat
import me.zhanghai.android.files.coil.probeFallbackImageFormat
import me.zhanghai.android.files.databinding.ImageViewerItemBinding
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.filejob.OPEN_CACHE_MAX_AGE_MILLIS
import me.zhanghai.android.files.filejob.deleteStaleCacheEntries
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.common.AndroidFileTypeDetector
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.common.readAttributes
import me.zhanghai.android.files.ui.SimpleAdapter
import me.zhanghai.android.files.util.fadeInUnsafe
import me.zhanghai.android.files.util.fadeOutUnsafe
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.shortAnimTime
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class ImageViewerAdapter(
    private val lifecycleOwner: LifecycleOwner,
    private val listener: (View) -> Unit,
    private val gainmapListener: (Path, Boolean) -> Unit
) : SimpleAdapter<Path, ImageViewerAdapter.ViewHolder>() {
    /** The "Edited" chip's distance from the bottom, just above the glass bar (set by the viewer, which knows its height). */
    var editedChipBottomMargin = -1

    // Copies of archive entries made for this viewer (main thread only); all go when the viewer's view is destroyed.
    private val viewerFolders = mutableSetOf<File>()
    private val decodedGainmaps = mutableMapOf<Path, Boolean>()

    init {
        lifecycleOwner.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) {
                viewerFolders.forEach { it.deleteRecursively() }
                viewerFolders.clear()
            }
        })
    }

    private fun discard(folder: File?) {
        folder ?: return
        viewerFolders -= folder
        folder.deleteRecursively()
    }

    override val hasStableIds: Boolean
        get() = true

    override fun getItemId(position: Int): Long = getItem(position).hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ImageViewerItemBinding.inflate(parent.context.layoutInflater, parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val path = getItem(position)
        val binding = holder.binding
        holder.loadJob?.cancel()
        discard(holder.cacheCopy)
        holder.cacheCopy = null
        // The path the view is showing. A late read must not paint the previous file into this holder.
        binding.root.tag = path
        binding.image.setOnPhotoTapListener { view, _, _ -> listener(view) }
        binding.largeImage.setOnClickListener(listener)
        binding.editedImage.setOnPhotoTapListener { view, _, _ -> listener(view) }
        binding.editedImage.isVisible = false
        binding.editedImage.alpha = 1f
        binding.editedImage.setImageDrawable(null) // the rendered edit (up to ~16 MB) of the previous picture
        binding.editedChip.isVisible = false
        if (editedChipBottomMargin >= 0) {
            binding.editedChip.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = editedChipBottomMargin }
        }
        loadImage(holder, path)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)

        holder.loadJob?.cancel()
        holder.loadJob = null
        val binding = holder.binding
        binding.root.tag = null
        binding.image.dispose()
        binding.editedImage.dispose()
        binding.editedImage.setImageDrawable(null)
        binding.largeImage.recycle()
        discard(holder.cacheCopy)
        holder.cacheCopy = null
    }

    fun hasGainmap(path: Path): Boolean = decodedGainmaps[path] == true

    private fun loadImage(holder: ViewHolder, path: Path) {
        val binding = holder.binding
        binding.progress.fadeInUnsafe(true)
        binding.errorText.fadeOutUnsafe()
        binding.image.isVisible = false
        binding.largeImage.isVisible = false
        holder.loadJob = lifecycleOwner.lifecycleScope.launch {
            val imageInfo = try {
                withContext(Dispatchers.IO) { path.loadImageInfo(binding.root.context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                if (binding.root.tag == path) showError(binding, e)
                return@launch
            }
            if (binding.root.tag != path) return@launch
            loadImageWithInfo(holder, binding, path, imageInfo)
            imageInfo.recipe?.let { recipe -> loadEdited(binding, path, recipe) }
        }
    }

    private fun Path.loadImageInfo(context: Context): ImageInfo {
        val attributes = readAttributes(BasicFileAttributes::class.java)
        val mimeType = AndroidFileTypeDetector.getMimeType(this, attributes).asMimeType()
        val fallbackFormat = newInputStream().use { input ->
            val header = ByteArray(FORMAT_PROBE_BYTES)
            var size = 0
            while (size < header.size) {
                val read = input.read(header, size, header.size - size)
                if (read < 0) break
                size += read
            }
            probeFallbackImageFormat(header.copyOf(size))
        }
        if (mimeType == MimeType.IMAGE_SVG_XML) {
            val (width, height) = svgBounds()
            return ImageInfo(attributes, width, height, mimeType, fallbackFormat)
        }
        val bitmapOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        newInputStream().use { BitmapFactory.decodeStream(it, null, bitmapOptions) }
        val recipe = if (runCatching { toFile().isFile }.getOrDefault(false)) {
            runCatching { EditRecipeStore(File(context.applicationInfo.dataDir, "no_backup/image-edit-recipes").toPath()).load(toFile().toPath())?.recipe?.takeIf { it.operations.isNotEmpty() } }.getOrNull()
        } else null
        return ImageInfo(
            attributes, bitmapOptions.outWidth, bitmapOptions.outHeight,
            bitmapOptions.outMimeType?.asMimeTypeOrNull() ?: mimeType,
            fallbackFormat, recipe
        )
    }

    private suspend fun loadEdited(binding: ImageViewerItemBinding, path: Path, recipe: EditRecipe) {
        val file = path.toFile()
        // A recipe that cannot be applied (unreadable picture, recipe beyond the limits) leaves the original on screen.
        val rendered = try { withContext(Dispatchers.Default) {
            // The shared loader already applies the orientation and knows the fallback formats (HEIC on a phone
            // without a platform decoder, AVIF, JPEG XL), which plain BitmapFactory does not.
            val source = decodePictureOriented(binding.root.context.applicationContext, file, EDITED_PREVIEW_EDGE)
            try {
                BitmapRecipeRenderer.render(
                    source, recipe, ImageSize(source.width, source.height),
                    lutResolver = LutStore(File(binding.root.context.applicationInfo.dataDir, "no_backup/image-edit-luts")) // noBackupFilesDir would touch the disk on the main thread
                )
            } finally { source.recycle() }
        } } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            return
        }
        if (binding.root.tag != path) { rendered.recycle(); return }
        binding.editedImage.setImageBitmap(rendered)
        binding.editedImage.isVisible = true
        binding.editedChip.isVisible = true
        val handler = Handler(Looper.getMainLooper())
        // Held, the edit turns see-through so the original shows; it stays the touch target, so lifting the finger
        // always brings the edit back. PhotoView's own handler still gets every event: zoom and the tap still work.
        val showOriginal = Runnable { binding.editedImage.alpha = 0f; binding.editedChip.isVisible = false }
        val attacher = binding.editedImage.attacher
        val slop = android.view.ViewConfiguration.get(binding.root.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        val showEdit = {
            handler.removeCallbacks(showOriginal)
            binding.editedImage.alpha = 1f
            binding.editedChip.isVisible = true
        }
        binding.editedImage.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    handler.postDelayed(showOriginal, 250)
                }
                // A moving finger pans and a second one zooms: no before/after then.
                MotionEvent.ACTION_MOVE ->
                    if (kotlin.math.hypot(event.x - downX, event.y - downY) > slop) showEdit()
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> showEdit()
            }
            attacher.onTouch(view, event)
        }
    }

    /** BitmapFactory does not report SVG size. Read it so a small icon is not scaled up to the cap. */
    private fun Path.svgBounds(): Pair<Int, Int> = try {
        val svg = newInputStream().source().buffer().use { SVG.getFromInputStream(it.inputStream()) }
        val width = svg.documentWidth
        val height = svg.documentHeight
        if (width > 0f && height > 0f) {
            width.roundToInt() to height.roundToInt()
        } else {
            val box = svg.documentViewBox
            if (box != null && box.width() > 0f && box.height() > 0f) {
                box.width().roundToInt() to box.height().roundToInt()
            } else {
                0 to 0
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        0 to 0
    }

    private fun loadImageWithInfo(
        holder: ViewHolder,
        binding: ImageViewerItemBinding,
        path: Path,
        imageInfo: ImageInfo
    ) {
        if (!imageInfo.shouldUseLargeImageView) {
            binding.image.apply {
                isVisible = true
                load(path to imageInfo.attributes) {
                    val cap = coilEdgeCapPx(
                        imageInfo.width, imageInfo.height, imageInfo.mimeType.value,
                        imageInfo.fallbackFormat != null
                    )
                    // Decode ordinary photos for the visible viewport instead of allocating a full-resolution
                    // bitmap up front. Very large images use the tiled viewer above; fallback formats stay capped.
                    if (cap == null) {
                        size(ViewSizeResolver(binding.image))
                    } else {
                        size(Size(cap, cap))
                    }
                    // Coil 2.7 requests Config.HARDWARE by default. On Android 14 that can silently
                    // lose an A8 gain map, so JPEGs use a software Bitmap while the View remains
                    // hardware accelerated. Size.ORIGINAL avoids decoder sampling on this path.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        && imageInfo.mimeType.value == "image/jpeg") {
                        allowHardware(false)
                    }
                    fadeIn(context.shortAnimTime)
                    listener(
                        onSuccess = { _, result ->
                            if (binding.root.tag == path) {
                                binding.progress.fadeOutUnsafe()
                                val hasGainmap = Build.VERSION.SDK_INT >=
                                    Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                                    && (result.drawable as? BitmapDrawable)?.bitmap?.hasGainmap() == true
                                decodedGainmaps[path] = hasGainmap
                                gainmapListener(path, hasGainmap)
                            }
                        },
                        onError = { _, result ->
                            if (binding.root.tag == path) showError(binding, result.throwable)
                        }
                    )
                }
            }
        } else {
            binding.largeImage.apply {
                setDoubleTapZoomDuration(300)
                orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                // Otherwise OnImageEventListener.onReady() is never called.
                isVisible = true
                alpha = 0f
                setOnImageEventListener(object : DefaultOnImageEventListener() {
                    override fun onReady() {
                        if (binding.root.tag != path) return
                        setDoubleTapZoomScale(binding.largeImage.cropScale)
                        binding.progress.fadeOutUnsafe()
                        binding.largeImage.fadeInUnsafe(true)
                    }

                    override fun onImageLoadError(e: Exception) {
                        if (binding.root.tag != path) return
                        e.printStackTrace()
                        showError(binding, e)
                    }
                })
                if (path.isArchivePath) {
                    // The provider refuses archive entries: show a copy instead. It lives in a folder that is not
                    // shareable and is deleted with the holder, on cancellation and when the viewer closes.
                    holder.loadJob = lifecycleOwner.lifecycleScope.launch {
                        val folder = newViewerFolder(context)
                        viewerFolders += folder
                        val copy = try {
                            withContext(Dispatchers.IO) { path.copyTo(folder) }
                        } catch (e: Exception) {
                            discard(folder)
                            if (e is CancellationException) throw e
                            e.printStackTrace()
                            if (binding.root.tag == path) showError(binding, e)
                            return@launch
                        }
                        if (binding.root.tag != path) {
                            discard(folder)
                            return@launch
                        }
                        holder.cacheCopy = folder
                        setImageRestoringSavedState(ImageSource.uri(Uri.fromFile(copy)))
                    }
                } else {
                    setImageRestoringSavedState(ImageSource.uri(path.fileProviderUri))
                }
            }
        }
    }

    private val ImageInfo.shouldUseLargeImageView: Boolean
        get() = shouldUseLargeImageView(width, height, mimeType.value, fallbackFormat != null)

    private val SubsamplingScaleImageView.cropScale: Float
        get() {
            val viewWidth = (width - paddingLeft - paddingRight)
            val viewHeight = (height - paddingTop - paddingBottom)
            val orientation = appliedOrientation
            val rotated90Or270 = orientation == SubsamplingScaleImageView.ORIENTATION_90
                || orientation == SubsamplingScaleImageView.ORIENTATION_270
            val imageWidth = if (rotated90Or270) sHeight else sWidth
            val imageHeight = if (rotated90Or270) sWidth else sHeight
            return max(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
        }

    private fun showError(binding: ImageViewerItemBinding, throwable: Throwable) {
        binding.progress.fadeOutUnsafe()
        binding.errorText.text = throwable.toString()
        binding.errorText.fadeInUnsafe(true)
        binding.image.isVisible = false
        binding.largeImage.isVisible = false
    }

    /** A new folder name in the viewer's own cache (not the open cache, which the file provider serves); stale ones are swept. */
    private fun newViewerFolder(context: Context): File {
        val cache = File(context.cacheDir, VIEWER_CACHE_DIRECTORY)
        deleteStaleCacheEntries(cache, System.currentTimeMillis(), OPEN_CACHE_MAX_AGE_MILLIS)
        return File(cache, UUID.randomUUID().toString())
    }

    private fun Path.copyTo(folder: File): File {
        try {
            folder.mkdirs()
            val name = fileName.toString().replace('/', '_').ifEmpty { "image" }
            val copy = File(folder, name)
            copy.outputStream().use { output -> newInputStream().use { it.copyTo(output) } }
            return copy
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw e
        }
    }

    class ViewHolder(val binding: ImageViewerItemBinding) : RecyclerView.ViewHolder(binding.root) {
        var loadJob: Job? = null
        var cacheCopy: File? = null
    }

    private class ImageInfo(
        val attributes: BasicFileAttributes,
        val width: Int,
        val height: Int,
        val mimeType: MimeType,
        val fallbackFormat: FallbackImageFormat?,
        val recipe: EditRecipe? = null
    )
}

// @see android.graphics.RecordingCanvas#MAX_BITMAP_SIZE
internal const val MAX_BITMAP_BYTES = 100 * 1024 * 1024

/** SVG and images with no measured size are decoded at most this long on each edge, not at Size.ORIGINAL. */
internal const val UNKNOWN_IMAGE_EDGE_CAP_PX = 4096

internal fun shouldUseLargeImageView(
    width: Int,
    height: Int,
    mimeType: String,
    hasCoilFallback: Boolean = false
): Boolean {
    // See BitmapFactory.cpp encodedFormatToString(). GIF stays in Coil. SVG has no tiled decoder.
    if (hasCoilFallback || mimeType == "image/gif" || mimeType == "image/svg+xml") return false
    if (width <= 0 || height <= 0) return false
    // 4 bytes per pixel for ARGB_8888. Int overflows around 23 170 px square and then looks small.
    if (width.toLong() * height * 4 > MAX_BITMAP_BYTES) return true
    if (width > 2048 || height > 2048) {
        val ratio = width.toFloat() / height
        if (ratio < 0.5f || ratio > 2f) return true
    }
    return false
}

/**
 * Null means Coil's Size.ORIGINAL. SVG is capped only when an edge is already larger than the cap;
 * a smaller target would scale the icon up (Coil's SvgDecoder uses the requested size as the bitmap).
 */
internal fun coilEdgeCapPx(
    width: Int,
    height: Int,
    mimeType: String,
    hasCoilFallback: Boolean = false
): Int? {
    // The bounds come from BitmapFactory, which may not read these formats: never trust them for the native decoders.
    if (hasCoilFallback) return FALLBACK_IMAGE_EDGE_CAP_PX
    if (mimeType == "image/svg+xml") {
        val longEdge = max(width, height)
        return if (longEdge > UNKNOWN_IMAGE_EDGE_CAP_PX) UNKNOWN_IMAGE_EDGE_CAP_PX else null
    }
    return if (width <= 0 || height <= 0) UNKNOWN_IMAGE_EDGE_CAP_PX else null
}

private const val VIEWER_CACHE_DIRECTORY = "image_viewer_cache"
private const val FORMAT_PROBE_BYTES = 64
internal const val FALLBACK_IMAGE_EDGE_CAP_PX = 4096
private const val EDITED_PREVIEW_EDGE = 2048
