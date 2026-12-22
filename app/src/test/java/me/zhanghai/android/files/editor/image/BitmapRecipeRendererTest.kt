/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Full-size renders bake leading turns and flips into the bitmap; the pixels must stay those of the per-pixel path. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapRecipeRendererTest {
    @get:Rule val folder = TemporaryFolder()

    private fun bitmap(width: Int, height: Int): Bitmap {
        val colors = IntArray(width * height) { index ->
            (0xff shl 24) or ((index * 37 % 256) shl 16) or ((index * 91 % 256) shl 8) or (255 - index * 13 % 256)
        }
        return Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
            .copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun pixels(bitmap: Bitmap): IntArray =
        IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }

    /** The same recipe through the pure renderer, which turns every pixel on the fly as before the change. */
    private fun reference(bitmap: Bitmap, recipe: EditRecipe): IntArray {
        val source = pixels(bitmap)
        val linear = FloatArray(source.size * 4)
        source.forEachIndexed { index, color ->
            linear[index * 4] = srgbByteToLinear((color ushr 16) and 0xff)
            linear[index * 4 + 1] = srgbByteToLinear((color ushr 8) and 0xff)
            linear[index * 4 + 2] = srgbByteToLinear(color and 0xff)
            linear[index * 4 + 3] = ((color ushr 24) and 0xff) / 255f
        }
        val output = RecipeRenderer.render(PixelBuffer(bitmap.width, bitmap.height, linear), recipe)
        return IntArray(output.width * output.height) { index ->
            val offset = index * 4
            ((output.pixels[offset + 3].coerceIn(0f, 1f) * 255f + .5f).toInt() shl 24) or
                (linearToSrgbByte(output.pixels[offset]) shl 16) or
                (linearToSrgbByte(output.pixels[offset + 1]) shl 8) or linearToSrgbByte(output.pixels[offset + 2])
        }
    }

    @Test fun quarterTurnIsClockwiseAndExact() {
        val source = bitmap(3, 2)
        val input = pixels(source)
        val rendered = BitmapRecipeRenderer.render(source, EditRecipe(listOf(RotateOperation(quarterTurns = 1))))
        assertEquals(2, rendered.width)
        assertEquals(3, rendered.height)
        // Clockwise: output (x, y) shows source (y, height - 1 - x).
        val expected = IntArray(6) { index -> val x = index % 2; val y = index / 2; input[(1 - x) * 3 + y] }
        assertArrayEquals(expected, pixels(rendered))
        assertFalse(source.isRecycled)
    }

    @Test fun bakedGeometryMatchesThePerPixelPath() {
        val source = bitmap(9, 6)
        listOf(
            listOf(FlipOperation(horizontal = true), RotateOperation(quarterTurns = 3)),
            listOf(RotateOperation(quarterTurns = 1, angleDegrees = 7f), CropOperation(.1f, .2f, .8f, .9f)),
            listOf(FlipOperation(vertical = true), RotateOperation(2), ExposureOperation(.3f), RotateOperation(1))
        ).forEach { operations ->
            val recipe = EditRecipe(operations)
            assertArrayEquals(operations.toString(), reference(source, recipe),
                pixels(BitmapRecipeRenderer.render(source, recipe)))
        }
        assertFalse(source.isRecycled)
    }

    @Test fun exportBakesExifOrientationLikeThePerPixelPath() {
        val source = bitmap(5, 3)
        listOf(
            ExifInterface.ORIENTATION_ROTATE_90 to listOf(RotateOperation(quarterTurns = 1)),
            // ExifInterface reports TRANSPOSE as flipped and turned by 270 degrees.
            ExifInterface.ORIENTATION_TRANSPOSE to listOf(FlipOperation(horizontal = true), RotateOperation(3))
        ).forEach { (orientation, operations) ->
            val sourceFile = File(folder.root, "source-$orientation.jpg")
            sourceFile.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ExifInterface(sourceFile).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
            val outputFile = File(folder.root, "output-$orientation.png")
            val recipe = EditRecipe(listOf(ExposureOperation(.2f)))
            BitmapRecipeRenderer.export(source, recipe, sourceFile, outputFile, ImageExportFormat.PNG)
            val exported = BitmapFactory.decodeFile(outputFile.path)
            assertEquals(3, exported.width)
            assertEquals(5, exported.height)
            assertArrayEquals(reference(source, EditRecipe(operations + recipe.operations)), pixels(exported))
        }
        assertFalse(source.isRecycled)
    }

    private fun jpegWithMetadata(source: Bitmap, name: String, orientation: Int = ExifInterface.ORIENTATION_NORMAL) =
        File(folder.root, name).also { file ->
            file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_MAKE, "Ordo Camera")
                setAttribute(ExifInterface.TAG_MODEL, "A15")
                setAttribute(ExifInterface.TAG_F_NUMBER, "1.8")
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:15 10:00:00")
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                setLatLong(52.52, 13.405)
                setAttribute(ExifInterface.TAG_XMP, XMP_WITH_LOCATION)
                saveAttributes()
            }
        }

    private fun bounds(file: File) = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, this)
    }

    @Test fun everyFormatWritesItsTypeAndStripsLocationAndCamera() {
        val source = bitmap(6, 4)
        val sourceFile = jpegWithMetadata(source, "formats.jpg")
        // XMP repeats the location: it must not survive either.
        assertEquals(XMP_WITH_LOCATION, ExifInterface(sourceFile).getAttribute(ExifInterface.TAG_XMP))
        mapOf(
            ImageExportFormat.JPEG to "image/jpeg", ImageExportFormat.PNG to "image/png",
            ImageExportFormat.WEBP to "image/webp"
        ).forEach { (format, mimeType) ->
            val outputFile = File(folder.root, "stripped.${format.extension}")
            BitmapRecipeRenderer.export(source, EditRecipe(emptyList()), sourceFile, outputFile, format,
                stripMetadata = true)
            assertEquals(mimeType, bounds(outputFile).outMimeType)
            val exif = ExifInterface(outputFile)
            assertNull(format.name, exif.latLong)
            assertNull(format.name, exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
            assertNull(format.name, exif.getAttribute(ExifInterface.TAG_MAKE))
            assertNull(format.name, exif.getAttribute(ExifInterface.TAG_MODEL))
            assertNull(format.name, exif.getAttribute(ExifInterface.TAG_F_NUMBER))
            assertNull(format.name, exif.getAttribute(ExifInterface.TAG_XMP))
            assertEquals(format.name, "2026:12:15 10:00:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        }
        assertFalse(source.isRecycled)
    }

    @Test fun metadataStaysWhenTheSwitchIsOff() {
        val source = bitmap(4, 2)
        val sourceFile = jpegWithMetadata(source, "located.jpg")
        val outputFile = File(folder.root, "located.webp")

        BitmapRecipeRenderer.export(source, EditRecipe(emptyList()), sourceFile, outputFile, ImageExportFormat.WEBP,
            stripMetadata = false)

        val exif = ExifInterface(outputFile)
        val location = exif.latLong!!
        assertEquals(52.52, location[0], .001)
        assertEquals(13.405, location[1], .001)
        assertEquals("Ordo Camera", exif.getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test fun everySizeCapsTheLongEdgeOfTheWrittenFileAndNeverUpscales() {
        val source = bitmap(4100, 10)
        val sourceFile = File(folder.root, "wide.png").also { file ->
            file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        mapOf(
            ImageExportSize.ORIGINAL to (4100 to 10), ImageExportSize.EDGE_4096 to (4096 to 10),
            ImageExportSize.EDGE_2048 to (2048 to 5), ImageExportSize.EDGE_1080 to (1080 to 3)
        ).forEach { (size, expected) ->
            val outputFile = File(folder.root, "${size.name}.png")
            BitmapRecipeRenderer.export(source, EditRecipe(emptyList()), sourceFile, outputFile,
                ImageExportFormat.PNG, maxEdge = size.maxEdge)
            val written = bounds(outputFile)
            assertEquals(size.name, expected, written.outWidth to written.outHeight)
            assertEquals(size.name, expected.first.toString(),
                ExifInterface(outputFile).getAttribute(ExifInterface.TAG_IMAGE_WIDTH))
        }
        val small = File(folder.root, "small.png")
        BitmapRecipeRenderer.export(bitmap(30, 20), EditRecipe(emptyList()), sourceFile, small,
            ImageExportFormat.PNG, maxEdge = 1080)
        assertEquals(30 to 20, bounds(small).let { it.outWidth to it.outHeight })
    }

    @Test fun theLongEdgeIsThatOfTheTurnedAndCroppedPicture() {
        val source = bitmap(40, 20)
        // EXIF says the camera was turned: the copy stands upright, 20 x 40, then the crop keeps its upper half.
        val sourceFile = jpegWithMetadata(source, "turned.jpg", ExifInterface.ORIENTATION_ROTATE_90)
        val outputFile = File(folder.root, "turned-copy.jpg")

        BitmapRecipeRenderer.export(source, EditRecipe(listOf(CropOperation(0f, 0f, 1f, .5f))), sourceFile,
            outputFile, ImageExportFormat.JPEG, maxEdge = 10)

        val written = bounds(outputFile)
        assertEquals(10 to 10, written.outWidth to written.outHeight)
        assertEquals(0, ExifInterface(outputFile).rotationDegrees)
    }

    @Test fun shrinkingAveragesEverySourcePixel() {
        // A one-pixel checkerboard: skipping pixels would leave black or white, averaging gives grey everywhere.
        val colors = IntArray(64) { index -> if ((index % 8 + index / 8) % 2 == 0) 0xff000000.toInt() else -1 }
        val source = Bitmap.createBitmap(colors, 8, 8, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val sourceFile = File(folder.root, "checker.png").also { file ->
            file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val outputFile = File(folder.root, "checker-small.png")

        BitmapRecipeRenderer.export(source, EditRecipe(emptyList()), sourceFile, outputFile, ImageExportFormat.PNG,
            maxEdge = 2)

        val written = BitmapFactory.decodeFile(outputFile.path)
        assertEquals(2, written.width)
        pixels(written).forEach { color -> assertEquals(color.toString(16), 128.0, ((color shr 8) and 0xff).toDouble(), 2.0) }
    }
}

private const val XMP_WITH_LOCATION = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF " +
    "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description " +
    "xmlns:exif=\"http://ns.adobe.com/exif/1.0/\" exif:GPSLatitude=\"52,31.2N\"/></rdf:RDF></x:xmpmeta>"
