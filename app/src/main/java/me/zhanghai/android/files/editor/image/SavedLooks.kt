/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A Look the user saved from an edit: the picture-independent steps of that edit, under a name. */
data class SavedLook(val id: String, val name: String, val recipe: EditRecipe, val created: Long)

/**
 * The steps of [recipe] a Look carries to another picture: everything but crop, rotation, flip, heal and local areas,
 * which belong to the picture they were drawn on, and steps this version cannot read.
 */
internal fun lookRecipe(recipe: EditRecipe): EditRecipe = EditRecipe(recipe.operations.filterNot {
    it.isGeometry() || it.isSpatial() || it is UnknownOperation
})

/** [recipe] with [look] applied: its values replace the same steps, every other step stays. */
internal fun applyLook(recipe: EditRecipe, look: EditRecipe, sourceSize: ImageSize): EditRecipe =
    ImageEditorState(recipe, sourceSize = sourceSize).apply { setAll(look.operations) }.recipe

/** One JSON file per Look in an app-private folder beside the imported LUTs. */
class SavedLookStore(private val directory: File) {
    /** Newest first; a damaged file is skipped, never fatal. */
    fun list(): List<SavedLook> = (directory.listFiles { file -> file.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { file -> runCatching { read(file) }.getOrNull() }
        .sortedWith(compareByDescending<SavedLook> { it.created }.thenBy { it.id })

    fun save(name: String, recipe: EditRecipe, now: Long = System.currentTimeMillis()): SavedLook {
        val look = SavedLook(UUID.randomUUID().toString(), cleanName(name), lookRecipe(recipe), now)
        require(look.recipe.operations.isNotEmpty()) { "A Look needs at least one step" }
        write(look)
        return look
    }

    fun rename(id: String, name: String): SavedLook {
        val look = read(file(id)).copy(name = cleanName(name))
        write(look)
        return look
    }

    fun delete(id: String) {
        file(id).delete()
    }

    private fun cleanName(name: String): String = name.trim().also {
        require(it.isNotEmpty() && it.length <= MAX_LOOK_NAME_LENGTH) { "Look name must be 1..$MAX_LOOK_NAME_LENGTH characters" }
    }

    private fun file(id: String): File {
        require(ID_REGEX.matches(id)) { "Invalid Look id" }
        return File(directory, "$id.json")
    }

    private fun read(file: File): SavedLook {
        val root = JSONObject(file.readText())
        val id = file.name.removeSuffix(".json")
        require(ID_REGEX.matches(id))
        return SavedLook(id, cleanName(root.getString("name")),
            EditRecipe.parse(root.getJSONObject("recipe").toString()).recipe, root.optLong("created"))
    }

    private fun write(look: SavedLook) {
        directory.mkdirs()
        val json = JSONObject().put("name", look.name).put("created", look.created)
            .put("recipe", JSONObject(look.recipe.toJson())).toString()
        val temporary = File.createTempFile("look-", ".tmp", directory)
        try {
            temporary.writeText(json)
            if (!temporary.renameTo(file(look.id))) throw IllegalStateException("Could not store Look")
        } finally {
            temporary.delete()
        }
    }

    private companion object {
        val ID_REGEX = Regex("[0-9a-f-]{36}")
    }
}

internal const val MAX_LOOK_NAME_LENGTH = 40
