/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.TypedArray
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.use
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.AccentPreferenceBinding
import me.zhanghai.android.files.file.FolderColor
import me.zhanghai.android.files.file.folderIconTint
import me.zhanghai.android.files.util.getColorByAttr

class FolderColorPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : Preference(context, attrs) {
    init {
        layoutResource = R.layout.accent_preference
        isSelectable = false
        summaryProvider = SummaryProvider<FolderColorPreference> { context.getString(selected.labelRes) }
    }

    private val selected: FolderColor
        get() = FolderColor.fromValue(getPersistedString(FolderColor.THEME.value))

    override fun onGetDefaultValue(a: TypedArray, index: Int): Any? = a.getString(index)

    override fun onSetInitialValue(defaultValue: Any?) {
        persistString(getPersistedString(defaultValue as? String ?: FolderColor.THEME.value))
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val binding = AccentPreferenceBinding.bind(holder.itemView)
        binding.accentPreview.visibility = View.GONE
        context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary)).use { it.getColorStateList(0) }
            ?.let { (holder.findViewById(android.R.id.title) as TextView).setTextColor(it) }
        bindFolderColorSwatches(binding.swatches, selected, false, isEnabled) { color ->
            if (color != selected && callChangeListener(color.value)) {
                persistString(color.value)
                notifyChanged()
            }
        }
    }
}

/** The global preference and per-folder dialog share exactly the same controls. */
internal fun bindFolderColorSwatches(
    row: SwatchRowsLayout,
    selected: FolderColor?,
    perFolder: Boolean,
    enabled: Boolean = true,
    onSelect: (FolderColor) -> Unit
) {
    val context = row.context
    row.removeAllViews()
    val cell = context.resources.getDimensionPixelSize(R.dimen.phi_55)
    val ringColor = context.getColorByAttr(com.google.android.material.R.attr.colorOnSurface)
    val themeTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.file_icon_grey))
    FolderColor.entries.forEach { color ->
        val chosen = color == selected
        val swatch = AccentSwatchView(
            context, context.folderIconTint(themeTint, color.value)!!.defaultColor, ringColor
        ).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = FrameLayout.LayoutParams(cell, cell, Gravity.CENTER)
            setSelectedImmediately(chosen)
        }
        row.addView(FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(cell, cell)
            addView(swatch)
            val label = if (perFolder && color == FolderColor.THEME) R.string.folder_color_default else color.labelRes
            contentDescription = context.getString(R.string.folder_color_description, context.getString(label))
            isSelected = chosen
            isEnabled = enabled
            ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = host.isSelected
                }
            })
            setBackgroundResource(R.drawable.selectable_item_background_oval)
            setOnClickListener {
                for (index in 0 until row.childCount) {
                    val child = row.getChildAt(index) as FrameLayout
                    child.isSelected = child == this
                    (child.getChildAt(0) as AccentSwatchView).setSelectedImmediately(child.isSelected)
                }
                onSelect(color)
            }
        })
    }
}
