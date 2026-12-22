/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import coil.Coil
import coil.ImageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import me.zhanghai.android.files.testing.idleMainUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The path "Export a copy" and the viewer's Share of the edit both take: every dialog choice reaches the file. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class ExportEditedPictureTest {
    @get:Rule val folder = TemporaryFolder()

    private val application get() = RuntimeEnvironment.getApplication()

    @Before
    fun setImageLoader() {
        Coil.setImageLoader(ImageLoader.Builder(application).allowHardware(false).build())
    }

    /** A 1200 × 800 camera JPEG with location, camera and date. */
    private fun photo(name: String) = File(folder.root, name).also { file ->
        val colors = IntArray(1200 * 800) { (0xff shl 24) or ((it % 251) shl 16) or ((it % 241) shl 8) or (it % 239) }
        file.outputStream().use { Bitmap.createBitmap(colors, 1200, 800, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_MAKE, "Ordo Camera")
            setAttribute(ExifInterface.TAG_MODEL, "A15")
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:15 10:00:00")
            setLatLong(52.52, 13.405)
            saveAttributes()
        }
    }

    private fun export(source: File, options: ImageExportOptions): File {
        // Coil hands back on the main thread: run off it and turn the looper until the export is done.
        val result = GlobalScope.async(Dispatchers.Default) {
            exportEditedPicture(
                application, source, EditRecipe(listOf(ExposureOperation(.2f))), LutStore(File(folder.root, "luts")),
                options, output = { extension -> File(folder.root, "${source.nameWithoutExtension}-bearbeitet.$extension") },
                onProgress = {}
            )
        }
        idleMainUntil { result.isCompleted }
        return runBlocking { result.await() }
    }

    @Test
    fun formatSizeAndMetadataChoicesReachTheWrittenFile() {
        data class Case(val options: ImageExportOptions, val name: String, val mimeType: String, val size: Pair<Int, Int>)
        listOf(
            Case(ImageExportOptions(ImageExportFormat.WEBP, ImageExportSize.EDGE_1080, true), "webp-bearbeitet.webp", "image/webp", 1080 to 720),
            Case(ImageExportOptions(ImageExportFormat.JPEG, ImageExportSize.ORIGINAL, false), "jpeg-bearbeitet.jpg", "image/jpeg", 1200 to 800),
            // Never upscaled: 4096 leaves the 1200 px picture as it is.
            Case(ImageExportOptions(ImageExportFormat.PNG, ImageExportSize.EDGE_4096, true), "png-bearbeitet.png", "image/png", 1200 to 800),
            // Automatic makes a JPEG of a JPEG.
            Case(ImageExportOptions(null, ImageExportSize.EDGE_2048, false), "auto-bearbeitet.jpg", "image/jpeg", 1200 to 800)
        ).forEach { case ->
            val written = export(photo("${case.name.substringBefore('-')}.jpg"), case.options)
            assertEquals(case.name, written.name)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(written.path, this) }
            assertEquals(case.name, case.mimeType, bounds.outMimeType)
            assertEquals(case.name, case.size, bounds.outWidth to bounds.outHeight)
            val exif = ExifInterface(written)
            if (case.options.stripMetadata) {
                assertNull(case.name, exif.latLong)
                assertNull(case.name, exif.getAttribute(ExifInterface.TAG_MAKE))
                assertNull(case.name, exif.getAttribute(ExifInterface.TAG_MODEL))
            } else {
                assertEquals(case.name, 52.52, exif.latLong!![0], .001)
                assertEquals(case.name, "Ordo Camera", exif.getAttribute(ExifInterface.TAG_MAKE))
            }
            // The date stays either way.
            assertEquals(case.name, "2026:12:15 10:00:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        }
    }
}
