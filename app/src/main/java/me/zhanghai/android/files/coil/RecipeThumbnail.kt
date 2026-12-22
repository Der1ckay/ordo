/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.coil

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java8.nio.file.Files
import java8.nio.file.Path
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.editor.image.BitmapRecipeRenderer
import me.zhanghai.android.files.editor.image.EditRecipe
import me.zhanghai.android.files.editor.image.EditRecipeStore
import me.zhanghai.android.files.editor.image.LutResolver
import me.zhanghai.android.files.editor.image.readRecipeFile

internal object RecipeThumbnailRequestTag

data class RecipeThumbnailRevision(val jsonHash: String, val sidecarModifiedMs: Long)

data class RecipeThumbnailInfo(
    val recipe: EditRecipe?,
    val revision: RecipeThumbnailRevision
) {
    val isEdited: Boolean
        get() = recipe?.operations?.isNotEmpty() == true
}

internal fun recipeThumbnailRevision(json: String, sidecarModifiedMs: Long): RecipeThumbnailRevision {
    val hash = MessageDigest.getInstance("SHA-256")
        .digest(json.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    return RecipeThumbnailRevision(hash, sidecarModifiedMs)
}

internal fun recipeThumbnailCacheKey(baseKey: String, revision: RecipeThumbnailRevision?): String =
    revision?.let { "$baseKey:edit-recipe:${it.jsonHash}:${it.sidecarModifiedMs}" } ?: baseKey

/**
 * Reads the sidecar beside the picture, else the private one the editor keeps for a read-only folder, as the viewer
 * does. A picture without either costs a few file checks.
 */
internal fun readRecipeThumbnail(path: Path): RecipeThumbnailInfo? {
    val adjacent = path.resolveSibling(path.fileName.toString() + EditRecipeStore.SUFFIX)
    val sidecar = if (try { Files.isRegularFile(adjacent) } catch (_: Exception) { false }) {
        java.io.File(adjacent.toString()).toPath()
    } else {
        try {
            EditRecipeStore(java.io.File(application.noBackupFilesDir, "image-edit-recipes").toPath())
                // Never the whole picture for a thumbnail: an old private recipe shows once the viewer has found it.
                .find(java.io.File(path.toString()).toPath(), readLegacy = false)
        } catch (_: Exception) {
            null
        }
    } ?: return null
    return try {
        val json = readRecipeFile(sidecar)
        val revision = recipeThumbnailRevision(json, java.nio.file.Files.getLastModifiedTime(sidecar).toMillis())
        val recipe = try {
            EditRecipe.parse(json).recipe
        } catch (_: Exception) {
            null
        }
        RecipeThumbnailInfo(recipe, revision)
    } catch (_: Exception) {
        null
    }
}

internal class RecipeThumbnailTransformation(
    private val recipe: EditRecipe,
    private val revision: RecipeThumbnailRevision,
    private val lutResolver: LutResolver
) : Transformation {
    override val cacheKey: String = "edit-recipe:${revision.jsonHash}:${revision.sidecarModifiedMs}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = try {
        BitmapRecipeRenderer.render(input, recipe, lutResolver = lutResolver)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        input
    }
}
