/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Stores a sidecar beside writable local files, otherwise in an explicitly supplied app-private directory. */
class EditRecipeStore(private val privateDirectory: Path) {
    /**
     * A private recipe is named by the picture's path, size and time, so that looking it up costs a few file checks
     * instead of reading the whole picture.
     */
    fun sidecarFor(original: Path): Path {
        val sibling = original.resolveSibling(original.fileName.toString() + SUFFIX)
        val parent = original.parent
        return if (parent != null && Files.isWritable(parent)) sibling else privateDirectory.resolve(privateName(original))
    }

    /** [keepBackup] keeps the file being replaced as `<sidecar>.bak` (an edit this version could not read). */
    fun save(original: Path, recipe: EditRecipe, keepBackup: Boolean = false): Path {
        // A picture deleted while it was edited: no sidecar for nothing, and the caller learns why.
        if (!Files.isRegularFile(original)) throw NoSuchFileException(original.toString())
        val sidecar = sidecarFor(original)
        Files.createDirectories(sidecar.parent)
        if (keepBackup && Files.isRegularFile(sidecar, LinkOption.NOFOLLOW_LINKS)) {
            Files.copy(sidecar, sidecar.resolveSibling(sidecar.fileName.toString() + ".bak"),
                StandardCopyOption.REPLACE_EXISTING)
        }
        val temporary = sidecar.resolveSibling(sidecar.fileName.toString() + ".tmp")
        Files.write(temporary, recipe.toJson().toByteArray(StandardCharsets.UTF_8))
        try {
            Files.move(temporary, sidecar, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(temporary, sidecar, StandardCopyOption.REPLACE_EXISTING)
        }
        return sidecar
    }

    fun load(original: Path): LoadedRecipe? {
        val sidecar = find(original) ?: return null
        return EditRecipe.parse(readRecipeFile(sidecar))
    }

    /**
     * The saved recipe file of [original], or null. Private recipes saved by earlier versions are named by the
     * picture's whole content: while any is left, [readLegacy] reads the picture once to find it and renames it.
     */
    fun find(original: Path, readLegacy: Boolean = true): Path? {
        val sidecar = sidecarFor(original)
        if (Files.isRegularFile(sidecar)) return sidecar
        if (!readLegacy || sidecar.parent != privateDirectory || !hasLegacyRecipes()) return null
        val legacy = privateDirectory.resolve(contentHash(original) + SUFFIX)
        if (!Files.isRegularFile(legacy)) return null
        return try {
            Files.move(legacy, sidecar, StandardCopyOption.ATOMIC_MOVE)
            sidecar
        } catch (_: java.io.IOException) {
            if (Files.isRegularFile(sidecar)) sidecar else legacy
        }
    }

    private fun hasLegacyRecipes(): Boolean = try {
        Files.newDirectoryStream(privateDirectory).use { entries ->
            entries.any { LEGACY_NAME.matches(it.fileName.toString()) }
        }
    } catch (_: NoSuchFileException) {
        false
    }

    private fun privateName(original: Path): String {
        val real = original.toRealPath()
        val key = "$real\u0000${Files.size(real)}\u0000${Files.getLastModifiedTime(real).toMillis()}"
        return KEY_PREFIX + MessageDigest.getInstance("SHA-256").digest(key.toByteArray(StandardCharsets.UTF_8)).hex() + SUFFIX
    }

    private fun contentHash(original: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(original).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().hex()
    }

    companion object {
        const val SUFFIX = ".ordo-edit.json"
        private const val KEY_PREFIX = "k"
        private val LEGACY_NAME = Regex("[0-9a-f]{64}" + Regex.escape(SUFFIX))
    }
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/**
 * A recipe file may come from anywhere (a shared folder, another app): read it only when it is a small regular file and
 * not a link. Real recipes are a few kilobytes; 64 operations stay far below the limit.
 */
fun readRecipeFile(sidecar: Path): String {
    // One open without following links, and a bounded read: the file cannot grow or turn into a link after a check.
    val bytes = Files.newInputStream(sidecar, LinkOption.NOFOLLOW_LINKS).use { input ->
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            buffer.write(chunk, 0, read)
            require(buffer.size() <= MAX_RECIPE_FILE_BYTES) { "Edit recipe file too large" }
        }
        buffer.toByteArray()
    }
    return String(bytes, StandardCharsets.UTF_8)
}

// The brush budget (20,000 points, ~23 bytes each) alone writes ~460 KB: the reader must take what the editor saves.
const val MAX_RECIPE_FILE_BYTES = 1024L * 1024
