/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import me.zhanghai.android.files.app.defaultSharedPreferences

internal interface RecipeClipboardPreferences {
    fun read(): String?
    fun write(value: String): Boolean
}

internal class RecipeClipboardStore(private val preferences: RecipeClipboardPreferences) {
    @Volatile
    private var cachedRecipe: EditRecipe? = null

    fun copy(recipe: EditRecipe): Boolean {
        require(recipe.operations.isNotEmpty())
        if (!preferences.write(recipe.toJson())) return false
        cachedRecipe = recipe
        return true
    }

    fun load(): EditRecipe? {
        cachedRecipe?.let { return it }
        val json = preferences.read() ?: return null
        return EditRecipe.parse(json).recipe.also { cachedRecipe = it }
    }
}

internal object EditRecipeClipboard {
    private const val KEY = "image_edit_recipe_clipboard"

    private val store by lazy {
        RecipeClipboardStore(object : RecipeClipboardPreferences {
            override fun read(): String? = defaultSharedPreferences.getString(KEY, null)

            // apply(): "Copy settings" runs on the main thread, and a recipe with brush masks is hundreds of KB.
            override fun write(value: String): Boolean {
                defaultSharedPreferences.edit().putString(KEY, value).apply()
                return true
            }
        })
    }

    fun copy(recipe: EditRecipe): Boolean = store.copy(recipe)
    fun load(): EditRecipe? = store.load()
}

fun EditRecipe.forPaste(includeCropAndRotation: Boolean): EditRecipe =
    copy(operations = operations.filterNot { operation ->
        operation is HealOperation || (!includeCropAndRotation &&
            (operation is CropOperation || operation is RotateOperation || operation is FlipOperation))
    })

/**
 * What pasting this copied recipe onto a picture saves, given that picture's own recipe [target]: the target keeps its
 * geometry and heal unless the paste brings geometry, and every step the paste does not carry. Pasted areas replace the
 * target's and stay on the same picture content, moved from the copied picture's frame into the result's.
 * shortcut: both pictures are taken to be [size]; exact for crops, quarter turns and flips, not for a straightened copy
 * of a picture with another shape.
 */
internal fun EditRecipe.pasteOnto(target: EditRecipe, includeCropAndRotation: Boolean, size: ImageSize): EditRecipe {
    val paste = forPaste(includeCropAndRotation).operations
    val geometry = (if (includeCropAndRotation) paste else target.operations).filter { it.isGeometry() }
    fun onto(frame: List<EditOperation>, spatial: List<EditOperation>) =
        keepOnContent(frame.filter { it.isGeometry() } + spatial, geometry, size).drop(geometry.size)
    val pastedLocals = paste.filterIsInstance<LocalAdjustmentOperation>()
    val locals = if (pastedLocals.isEmpty()) {
        onto(target.operations, target.operations.filterIsInstance<LocalAdjustmentOperation>())
    } else {
        onto(operations, pastedLocals)
    }
    val heal = onto(target.operations, target.operations.filterIsInstance<HealOperation>())
    val pastedSteps = paste.filterNot { it.isGeometry() || it.isSpatial() }
    val ownSteps = target.operations.filterNot { it.isGeometry() || it.isSpatial() }
    val steps = ownSteps.map { own -> pastedSteps.lastOrNull { it.type == own.type } ?: own } +
        pastedSteps.filter { pasted -> ownSteps.none { it.type == pasted.type } }
    // A heal whose spots all left the new frame is gone, as in the editor.
    return EditRecipe((geometry + heal + steps + locals).filterNot { it is HealOperation && it.isNeutral() })
        .also { requireSafeLimits(it.operations) }
}
