/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.analysis

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.github.mikephil.charting.animation.Easing
import com.github.mikephil.charting.components.MarkerView
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.utils.Fill
import com.github.mikephil.charting.utils.MPPointF
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import me.zhanghai.android.files.R
import me.zhanghai.android.files.ui.onFirstSight
import me.zhanghai.android.files.databinding.AnalysisOverviewBinding
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.home.HomeCategory
import me.zhanghai.android.files.home.setTintedCircleIcon
import me.zhanghai.android.files.file.bindFolderIcon
import java.text.DateFormatSymbols
import java.util.Locale

/** Draws [StorageInsights]: fixed layout, real numbers only, motion that settles quickly. */
class AnalysisDashboard(
    private val binding: AnalysisOverviewBinding,
    /** What is picked in the charts; kept by the caller, so it survives a rotation. */
    private val chart: ChartState,
    /** The picks in [chart] changed, e.g. so "back" can drop them first. */
    private val onChartChanged: () -> Unit,
    /** A page inside the analysis: a cleanup list, a file kind or a folder. */
    private val onOpen: (AnalysisPage) -> Unit,
    /** Another screen: "trash" or "system" (the app list). */
    private val onShow: (String) -> Unit,
    private val onPreview: (StorageInsights.Suggestion) -> Unit
) {
    private val context: Context = binding.root.context
    private val density = context.resources.displayMetrics.density
    private val text = MaterialColors.getColor(binding.root, android.R.attr.textColorPrimary)
    private val muted = MaterialColors.getColor(binding.root, android.R.attr.textColorSecondary)
    // One step above the outer card, so every entry reads as its own field inside it.
    private val rowSurface = MaterialColors.getColor(
        binding.root, com.google.android.material.R.attr.colorSurfaceContainerHighest,
        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurface)
    )
    // Highlights follow the user's current theme accent.
    private val accent = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
    private val glow = ColorUtils.blendARGB(
        accent, MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurface), 0.35f
    )
    private val animate = me.zhanghai.android.files.ui.Motion.any

    private fun color(res: Int) = ContextCompat.getColor(context, res)
    private fun size(bytes: Long) = bytes.asFileSize().formatHumanReadable(context)
    private fun dp(value: Int) = (value * density).toInt()

    private lateinit var insights: StorageInsights
    private var root = ""
    private var parts: List<AnalysisChart.Part> = emptyList()
    private val kindRows = HashMap<String, View>()
    private var mapItems: List<TreemapView.Item> = emptyList()

    /** [fromScan] is true when the scan view is about to turn into the ring, which then needs no entrance of its own. */
    fun bind(insights: StorageInsights, folders: List<FolderSize>, root: String, fromScan: Boolean = false) {
        this.insights = insights
        this.root = root
        arrange(folders.count { it.size > 0 })
        val cards = listOf(
            binding.usageCard to { bindUsage(insights) }, binding.filesCard to { bindFiles(fromScan) },
            binding.cleanupCard to { bindCleanup(insights) }, binding.suggestionCard to { bindSuggestions(insights) },
            binding.folderCard to { bindFolders(folders, root, insights.own) },
            binding.growthCard to { bindGrowth(insights) }
        )
        val pass = ++passes
        if (!animate) return cards.forEach { it.second() }
        // One card per frame after the first two: all six at once is a frame the eye can see, just when the scan's
        // ring takes off. The first two go together because that ring needs to know where it lands.
        cards.forEach { it.first.alpha = 0f }
        fun step(index: Int) {
            if (pass != passes || index >= cards.size) return
            val (card, fill) = cards[index]
            fill()
            if (card.visibility == View.VISIBLE) card.rise(60L * index)
            if (index == 0) step(1) else binding.root.postOnAnimation { step(index + 1) }
        }
        step(0)
    }

    // A newer bind takes over from one that is still filling its cards.
    private var passes = 0

    /**
     * Wide screens use their whole width like the home screen: two columns of cards, a gutter (21 dp) to the edge and
     * between. Where a card is wide enough, its chart stands next to its rows instead of above them.
     */
    private fun arrange(folderCount: Int) {
        val width = context.resources.displayMetrics.widthPixels / density
        if (width < WIDE_DP) return
        binding.columnB.isVisible(true)
        val beside = (width - 2 * 21 - 21) / 2 - 2 * 21 >= BESIDE_DP
        // Roughly how tall each column gets, in dp, to give the last card to the shorter one.
        val kinds = insights.usage.count { it.first != StorageInsights.KIND_SYSTEM && it.second > 0 }
        val rows = minOf(folderCount, 7)
        val map = insights.tiles.size > 1
        val left = 300 + 60 + if (beside) maxOf(280, kinds * 80) else 268 + kinds * 80
        val right = 110 + insights.cleanup.count { it.second > 0 } * 80 +
            (if (insights.suggestions.isEmpty()) 0 else 60 + insights.suggestions.size * 80) +
            60 + if (beside) maxOf(if (map) 380 else 0, rows * 80) else (if (map) 304 else 0) + rows * 80
        val second = listOf(binding.cleanupCard, binding.suggestionCard, binding.folderCard) +
            listOfNotNull(binding.growthCard.takeIf { right < left })
        for (card in second) {
            if (card.parent === binding.columnB) continue
            (card.parent as ViewGroup).removeView(card)
            binding.columnB.addView(card)
        }
        if (right >= left && binding.growthCard.parent !== binding.columnA) {
            binding.columnB.removeView(binding.growthCard)
            binding.columnA.addView(binding.growthCard)
        }
        for (card in listOf(binding.usageCard, binding.filesCard, binding.cleanupCard, binding.suggestionCard,
            binding.folderCard, binding.growthCard)) {
            (card.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = dp(21)
        }
        binding.filesChart.layoutParams = if (beside) {
            binding.filesBody.orientation = LinearLayout.HORIZONTAL
            binding.filesList.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(21) }
            LinearLayout.LayoutParams(dp(233), dp(233))
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(233)).apply { topMargin = dp(8) }
        }
        if (beside) {
            binding.folderBody.orientation = LinearLayout.HORIZONTAL
            binding.folderMapBlock.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            binding.folderMap.layoutParams.height = dp(233)
            binding.folderList.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(21); topMargin = dp(5) }
        }
    }

    private fun kindLabel(kind: String) = kindLabel(context, kind)


    // ---- Usage: your files, system and free as one bar -----------------------------------------

    private fun bindUsage(insights: StorageInsights) {
        val total = insights.total
        val system = insights.usage.toMap()[StorageInsights.KIND_SYSTEM] ?: 0L
        val mine = accent
        val gray = color(R.color.chart_system)
        val label = context.getString(R.string.analysis_usage_center_label)
        val final = StorageInsights.share(insights.used, total)
        val percent = java.text.NumberFormat.getPercentInstance()
        val ratio = if (total > 0) insights.used.toDouble() / total else 0.0
        // The number counts up with the bar, which waits until it is on screen.
        binding.usageBar.onProgress = { progress ->
            binding.usageHero.text = hero(if (progress >= 1f) final else percent.format(ratio * progress), label)
        }
        binding.usageHero.contentDescription = "$final $label"
        binding.usageBar.setParts(listOf(mine to insights.own, gray to system), total)
        binding.usageSubtitle.text = context.getString(R.string.analysis_usage_subtitle, size(insights.used), size(total))
        binding.usageLegend.removeAllViews()
        // Each part says in plain words what it is; the first two lead to where it can be looked at.
        listOf(
            Triple(mine, R.string.analysis_kind_mine, insights.own) to R.string.analysis_usage_mine_hint,
            Triple(gray, R.string.analysis_kind_system, system) to R.string.analysis_usage_system_hint,
            Triple(null, R.string.analysis_kind_free, insights.free) to R.string.analysis_usage_free_hint
        ).forEachIndexed { i, (part, hint) ->
            val (dot, name, bytes) = part
            val label = context.getString(name)
            val row = analysisRow(swatch(dot), label, size(bytes), StorageInsights.share(bytes, total),
                context.getString(hint), action = context.getString(R.string.analysis_view),
                reserveAction = true, onClick = when (name) {
                    R.string.analysis_kind_mine -> ({
                        binding.overviewScroll.smoothScrollTo(0, binding.filesCard.top - dp(8))
                    })
                    R.string.analysis_kind_system -> ({ onShow("system") })
                    else -> null
                })
            binding.usageLegend.addView(row)
            row.rise(250L + 45L * i)
        }
    }

    private fun hero(value: String, label: String): SpannableString =
        SpannableString("$value $label").apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(text), 0, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RelativeSizeSpan(0.42f), value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(muted), value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

    private fun swatch(dot: Int?) = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (dot != null) setColor(dot) else setStroke(dp(2), muted)
        }
    }

    private fun icon(@DrawableRes drawable: Int, @ColorRes tint: Int, folderPath: String? = null) = ImageView(context).apply {
        setBackgroundResource(R.drawable.home_icon_circle)
        setPadding(dp(3), dp(3), dp(3), dp(3))
        setTintedCircleIcon(drawable, tint)
        if (drawable == R.drawable.directory_icon_white_24dp) {
            bindFolderIcon(folderPath?.let { java8.nio.file.Paths.get(it) }, themeTint = imageTintList)
        }
    }

    /** One stable grid for every analysis entry: dot, name with hint, value, share and action, centred in the row. */
    private fun analysisRow(
        leading: View,
        name: String,
        value: String = "",
        share: String = "",
        hint: String? = null,
        action: String? = null,
        reserveAction: Boolean = false,
        onClick: (() -> Unit)? = null
    ): MaterialCardView = MaterialCardView(context).apply {
        radius = dp(13).toFloat()
        cardElevation = 0f
        setCardBackgroundColor(rowSurface)
        // Tone, not outline: a frame around every entry inside a framed card read as clutter.
        strokeWidth = 0
        minimumHeight = dp(56)
        contentDescription = listOfNotNull(name, hint, value.takeIf { it.isNotEmpty() },
            share.takeIf { it.isNotEmpty() }, action.takeIf { onClick != null }).joinToString()
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPaddingRelative(dp(13), dp(8), dp(8), dp(8))
            addView(FrameLayout(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                addView(leading.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                    FrameLayout.LayoutParams(dp(if (leading is ImageView) 24 else 13),
                        dp(if (leading is ImageView) 24 else 13), Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(rowName(name, hint != null))
                if (hint != null) addView(rowHint(hint))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            // Value above its share in one right-aligned column: the name keeps the width it needs for whole words.
            // At least 80 dp keeps the figures aligned; "1.234 Ordner" or 150 % text may take more instead of "…".
            if (value.isNotEmpty()) addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                minimumWidth = dp(80)
                addView(rowFigure(value, primary = true))
                if (share.isNotEmpty()) addView(rowFigure(share, primary = false).apply {
                    TextViewCompat.setTextAppearance(
                        this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall
                    )
                    setTextColor(muted)
                    fontFeatureSettings = "tnum"
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
            if (reserveAction || onClick != null) addView(ImageView(context).apply {
                if (onClick != null) {
                    setImageResource(R.drawable.arrow_end_icon_white_24dp)
                    imageTintList = ColorStateList.valueOf(muted)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(5) })
        })
        if (onClick != null) {
            isClickable = true
            isFocusable = true
            stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(
                context, R.animator.ordo_row_press
            )
            setOnClickListener { onClick() }
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(8) }
    }

    private fun rowName(value: String, hasHint: Boolean) = label(value, primary = true).apply {
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
        fitLongestWord()
        // Whole words only, up to two lines: a name is never cut mid-word and never hidden behind an ellipsis early.
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun rowHint(value: String) = label(value, primary = false).apply {
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun rowFigure(value: String, primary: Boolean) = label(value, primary).apply {
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
        fontFeatureSettings = "tnum"
        gravity = Gravity.END
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    /**
     * Android splits a word that is wider than its line character by character ("Dokument|e"). The name shrinks in
     * 1-sp steps, down to 13 sp, until its longest word fits its width, so words only ever break between each other.
     */
    private fun TextView.fitLongestWord() {
        val largest = textSize
        val smallest = 13 * context.resources.displayMetrics.scaledDensity
        addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
            val textView = view as TextView
            val available = (right - left - textView.totalPaddingLeft - textView.totalPaddingRight).toFloat()
            if (available <= 0f) return@addOnLayoutChangeListener
            val longest = textView.text.split(' ', '\n').maxByOrNull { it.length } ?: return@addOnLayoutChangeListener
            var size = largest
            val paint = android.text.TextPaint(textView.paint)
            while (size > smallest) {
                paint.textSize = size
                if (paint.measureText(longest) <= available) break
                size -= context.resources.displayMetrics.scaledDensity
            }
            if (size != textView.textSize) textView.post {
                textView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size.coerceAtLeast(smallest))
            }
        }
    }

    private fun label(value: String, primary: Boolean) = TextView(context).apply {
        text = value
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        TextViewCompat.setTextAppearance(
            this, com.google.android.material.R.style.TextAppearance_MaterialComponents_Body2
        )
        setTextColor(if (primary) this@AnalysisDashboard.text else muted)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun meterRow(
        @DrawableRes icon: Int,
        @ColorRes tint: Int,
        name: String,
        bytes: Long,
        whole: Long,
        folderPath: String? = null,
        onClick: () -> Unit
    ): MaterialCardView {
        val share = StorageInsights.share(bytes, whole)
        return analysisRow(icon(icon, tint, folderPath), name, size(bytes), share,
            action = context.getString(R.string.analysis_view), reserveAction = true, onClick = onClick)
    }

    // ---- Your files by type --------------------------------------------------------------------

    private fun bindFiles(fromScan: Boolean) {
        val own = insights.own
        val kinds = insights.usage.filter { it.first != StorageInsights.KIND_SYSTEM && it.second > 0 }
        binding.filesCard.isVisible(kinds.isNotEmpty())
        binding.filesList.removeAllViews()
        kindRows.clear()
        // The rows are the ring's legend: same colour, the name and the real numbers, largest first.
        kinds.sortedByDescending { it.second }.forEachIndexed { i, (kind, bytes) ->
            val row = meterRow(kindIcon(kind), kindColor(kind), kindLabel(kind), bytes, own) {
                onOpen(AnalysisPage.Kind(kind))
            }
            binding.filesList.addView(row)
            row.rise(200L + 40L * i)
            kindRows[kind] = row
        }
        binding.filesChart.onSelect = { slice ->
            chart.kind = slice?.key
            showPick()
            onChartChanged()
        }
        binding.filesChart.onOpen = { slice ->
            if (slice.key == AnalysisChart.OTHERS) drill(true) else onOpen(AnalysisPage.Kind(slice.key))
        }
        binding.filesChart.onCenterClick = { if (chart.drilled) drill(false) }
        showRing(entrance = !fromScan)
        // The scan's ring is on its way here; this one waits for it.
        if (fromScan) binding.filesChart.await()
    }

    // The merged small types open up into a ring of their own, and the centre leads back.
    private fun drill(into: Boolean) {
        chart.drilled = into
        chart.kind = null
        showRing(entrance = true)
        onChartChanged()
    }

    private fun showRing(entrance: Boolean) {
        val kinds = insights.usage.filter { it.first != StorageInsights.KIND_SYSTEM }
        val all = AnalysisChart.slices(kinds)
        val small = all.firstOrNull { it.key == AnalysisChart.OTHERS }
        if (small == null) chart.drilled = false
        parts = if (chart.drilled) AnalysisChart.slices(kinds.filter { it.first in small!!.members }, minShare = 0.0) else all
        if (parts.none { it.key == chart.kind }) chart.kind = null
        binding.filesChart.setSlices(parts.map { part ->
            DonutView.Slice(part.key, part.value,
                (part.members.ifEmpty { listOf(part.key) }).map { color(kindColor(it)) }.toIntArray(),
                "${partLabel(part)}, ${size(part.value)}, ${StorageInsights.share(part.value, insights.own)}")
        }, entrance)
        binding.filesChart.select(chart.kind)
        showPick()
    }

    private fun partLabel(part: AnalysisChart.Part) =
        if (part.key == AnalysisChart.OTHERS) context.resources.getQuantityString(R.plurals.analysis_chart_small_types,
            part.members.size, part.members.size)
        else kindLabel(part.key)

    // The centre names what is picked, and its rows stay bright while the others step back.
    private fun showPick() {
        val part = parts.firstOrNull { it.key == chart.kind }
        val share = part?.let { StorageInsights.share(it.value, insights.own) }
        binding.filesChart.setCenter(when {
            part != null -> DonutView.Center(partLabel(part), size(part.value), "$share · " + context.getString(
                if (part.key == AnalysisChart.OTHERS) R.string.analysis_chart_show_each else R.string.analysis_view) + " ›")
            chart.drilled -> DonutView.Center(
                context.resources.getQuantityString(R.plurals.analysis_chart_small_types, parts.size, parts.size),
                size(parts.sumOf { it.value }), "‹ " + context.getString(R.string.analysis_chart_all_types))
            else -> DonutView.Center(context.resources.getQuantityString(R.plurals.analysis_file_count,
                insights.fileCount, insights.fileCount), size(insights.own))
        })
        val bright = when {
            part != null -> part.members.ifEmpty { listOf(part.key) }
            chart.drilled -> parts.map { it.key }
            else -> null
        }
        for ((kind, row) in kindRows) {
            row.animate().cancel()
            row.translationY = 0f   // the cancel may stop a rise halfway
            val alpha = if (bright == null || kind in bright) 1f else 0.4f
            if (animate && row.isShown) row.animate().alpha(alpha).setStartDelay(0).setDuration(160).start() else row.alpha = alpha
        }
    }

    /**
     * The ring as the scan view's slots: degrees and colours per file type in [StorageInsights.KINDS] order, then
     * the merged small types. With this the scan's ring can end as exactly this one.
     */
    fun ringSlots(): Pair<FloatArray, Array<IntArray>> {
        val keys = StorageInsights.KINDS + AnalysisChart.OTHERS
        val sweeps = FloatArray(keys.size)
        val colors = Array(keys.size) { intArrayOf(color(kindColor(keys[it]))) }
        parts.forEachIndexed { i, part ->
            val slot = keys.indexOf(part.key)
            sweeps[slot] = binding.filesChart.drawnSweeps[i]
            colors[slot] = binding.filesChart.drawnColors[i]
        }
        return sweeps to colors
    }

    /** Drops what is picked in the charts, the newest pick first; false when there was nothing. */
    fun clearPick(): Boolean {
        when {
            chart.tile != null -> {
                chart.tile = null
                binding.folderMap.select(null)
                showTile()
            }
            chart.kind != null -> {
                chart.kind = null
                binding.filesChart.select(null)
                showPick()
            }
            chart.drilled -> drill(false)
            else -> return false
        }
        onChartChanged()
        return true
    }

    // ---- Cleanup -----------------------------------------------------------------------------

    private fun bindCleanup(insights: StorageInsights) {
        val colors = mapOf("duplicates" to R.color.chart_cleanup_duplicates, "apks" to R.color.chart_cleanup_apks,
            "thumbnails" to R.color.chart_cleanup_thumbnails, "trash" to R.color.chart_cleanup_trash)
        // Empty folders free no space: their row counts them instead.
        val empty = StorageInsights.EMPTY_FOLDERS
        val items = insights.cleanup.filter { it.second > 0 || it.first == empty && insights.emptyFolders > 0 }
        val (safe, review) = items.partition { it.first in StorageInsights.SAFE }
        binding.cleanupHeadline.text = context.getString(
            when {
                items.isEmpty() -> R.string.analysis_cleanup_none
                safe.isEmpty() -> R.string.analysis_cleanup_safe_none
                else -> R.string.analysis_cleanup_headline
            }, size(insights.cleanupTotal)
        )
        // Only the safe parts make up the bar; a duplicate APK counts in two rows, so it is a guide, not a sum.
        binding.cleanupBar.isVisible(safe.isNotEmpty())
        binding.cleanupBar.setParts(safe.map { color(colors.getValue(it.first)) to it.second }, insights.cleanupTotal)
        binding.cleanupList.removeAllViews()
        var delay = 300L
        fun addRow(type: String, bytes: Long) {
            val name = context.getString(cleanupLabel(type))
            val value = if (type == empty) context.resources.getQuantityString(R.plurals.analysis_folder_count,
                insights.emptyFolders, insights.emptyFolders) else size(bytes)
            val hint = if (type == "thumbnails") context.getString(R.string.analysis_cleanup_thumbnails_hint) else null
            val row = analysisRow(
                swatch(colors[type]?.let(::color)), name, value, hint = hint,
                action = context.getString(R.string.analysis_view), reserveAction = true
            ) { if (type == "trash") onShow(type) else onOpen(AnalysisPage.Cleanup(type)) }
            binding.cleanupList.addView(row.apply { rise(delay) })
            delay += 50L
        }
        safe.forEach { (type, bytes) -> addRow(type, bytes) }
        if (review.isNotEmpty()) {
            binding.cleanupList.addView(label(context.getString(R.string.analysis_cleanup_review), primary = false).apply {
                TextViewCompat.setTextAppearance(
                    this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge
                )
                setPadding(0, dp(13), 0, dp(5))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                rise(delay)
            })
            review.forEach { (type, bytes) -> addRow(type, bytes) }
        }
    }

    private fun View.isVisible(visible: Boolean) {
        visibility = if (visible) View.VISIBLE else View.GONE
    }

    // ---- Suggestions -------------------------------------------------------------------------

    private fun bindSuggestions(insights: StorageInsights) {
        binding.suggestionCard.isVisible(insights.suggestions.isNotEmpty())
        binding.suggestionList.removeAllViews()
        insights.suggestions.forEach { suggestion ->
            val title = context.getString(
                if (suggestion.id == "old_downloads") R.string.analysis_suggestion_old_downloads
                else R.string.analysis_suggestion_download_apks
            )
            val detail = context.resources.getQuantityString(R.plurals.analysis_suggestion_detail, suggestion.count,
                suggestion.count, size(suggestion.bytes))
            binding.suggestionList.addView(analysisRow(
                icon(R.drawable.delete_icon_white_24dp, R.color.home_analysis), title, size(suggestion.bytes),
                hint = detail, action = context.getString(R.string.analysis_preview), reserveAction = true
            ) { onPreview(suggestion) })
        }
    }

    // ---- Biggest folders ---------------------------------------------------------------------

    private fun bindFolders(folders: List<FolderSize>, root: String, own: Long) {
        val sorted = folders.filter { it.size > 0 }.sortedByDescending { it.size }
        val top = sorted.take(6)
        val rest = sorted.drop(6)
        binding.folderCard.isVisible(top.isNotEmpty())
        binding.folderList.removeAllViews()
        top.forEachIndexed { i, folder ->
            val name = folder.path.removePrefix("$root/")
            val kind = StorageInsights.folderKind(name)
            val row = meterRow(
                if (kind == "apps") R.drawable.android_icon_white_24dp else R.drawable.directory_icon_white_24dp,
                if (kind == "hidden") R.color.chart_system else R.color.home_analysis,
                folderLabel(context, name), folder.size, own, folder.path
            ) { onOpen(AnalysisPage.Folder(folder.path)) }
            binding.folderList.addView(row)
            row.rise(200L + 40L * i)
        }
        if (rest.isNotEmpty()) {
            val row = meterRow(
                R.drawable.directory_icon_white_24dp, R.color.chart_system,
                context.resources.getQuantityString(R.plurals.analysis_treemap_more, rest.size, rest.size),
                rest.sumOf { it.size }, own
            ) { onOpen(AnalysisPage.Cleanup("folders")) }
            binding.folderList.addView(row)
            row.rise(200L + 40L * top.size)
        }
        bindMap(own)
    }

    // The map goes deeper than the rows: it shows where inside the big folders the space is.
    private fun bindMap(own: Long) {
        val tiles = insights.tiles
        // One tile alone is no picture; the rows say it better.
        val show = tiles.size > 1
        binding.folderMap.isVisible(show)
        binding.folderPick.isVisible(show)
        if (!show) {
            chart.tile = null
            return
        }
        val areas = AnalysisChart.extents(tiles.map { it.size }, 1f, AnalysisChart.MIN_TILE_AREA)
        mapItems = tiles.mapIndexed { i, tile ->
            val share = StorageInsights.share(tile.size, own)
            TreemapView.Item(tile.path, tileLabel(tile, short = true), size(tile.size), areas[i],
                tile.size.toFloat() / own.coerceAtLeast(1), "${tileLabel(tile, short = false)}, ${size(tile.size)}, $share")
        }
        if (mapItems.none { it.key == chart.tile }) chart.tile = null
        binding.folderMap.setItems(mapItems, entrance = true)
        binding.folderMap.onSelect = { item ->
            chart.tile = item?.key
            showTile()
            onChartChanged()
        }
        binding.folderMap.onOpen = { openTile(it.key) }
        binding.folderMap.select(chart.tile)
        showTile()
    }

    /** A tile's name: the folder alone on the tile ([short]), the way to it below the map and for TalkBack. */
    private fun tileLabel(tile: AnalysisChart.Tile, short: Boolean): String {
        if (tile.path.isEmpty()) {
            return context.resources.getQuantityString(R.plurals.analysis_treemap_more, tile.count, tile.count)
        }
        val path = tile.path.removePrefix(root).trim('/')
        if (path.isEmpty()) return context.getString(R.string.analysis_tile_loose)
        val name = if ('/' in path) path.substringAfterLast('/') else folderLabel(context, path)
        val label = if (short) name else path.replace("/", " › ")
        return if (tile.direct) context.getString(R.string.analysis_tile_direct, label) else label
    }

    private fun openTile(key: String) =
        onOpen(if (key.isEmpty()) AnalysisPage.Cleanup("folders") else AnalysisPage.Folder(key))

    // Below the map: what the marked tile is, as a row that opens it; a hint while nothing is marked.
    private fun showTile() {
        val index = mapItems.indexOfFirst { it.key == chart.tile }
        binding.folderPick.removeAllViews()
        if (index < 0) {
            // A hint, not an entry: plain secondary text, so it does not pose as a field.
            binding.folderPick.addView(label(context.getString(R.string.analysis_map_hint), primary = false).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            })
            return
        }
        val tile = insights.tiles[index]
        val row = analysisRow(
            swatch(accent), tileLabel(tile, short = false), size(tile.size),
            StorageInsights.share(tile.size, insights.own), action = context.getString(R.string.analysis_view),
            reserveAction = true
        ) { openTile(tile.path) }
        binding.folderPick.addView(row)
    }

    // ---- Growth ------------------------------------------------------------------------------

    private fun bindGrowth(insights: StorageInsights) {
        val chart = binding.growthChart
        val months = insights.months
        val names = DateFormatSymbols.getInstance(Locale.getDefault()).shortMonths
        val labels = months.map { names[it.first.substring(5).toInt() - 1].take(3) }
        val set = BarDataSet(months.mapIndexed { i, (_, bytes) -> BarEntry(i.toFloat(), bytes / 1e6f) }, "").apply {
            barCornerRadius = 7f
            isDrawValuesEnabled = false
            // A tapped month dims a little under its marker.
            highlightAlpha = 70
            highlightColor = text
            // Older months recede, the current one carries the accent: one hue, change over time.
            fills = months.indices.map { i ->
                if (i == months.lastIndex) Fill(glow, accent)
                else Fill(withAlpha(accent, 140), withAlpha(accent, 40))
            }.toMutableList()
        }
        chart.apply {
            description.isEnabled = false
            legend.isEnabled = false
            isScaleEnabled = false
            isDragEnabled = false
            isDoubleTapToZoomEnabled = false
            isHighlightPerTapEnabled = true
            isHighlightPerDragEnabled = false
            marker = GrowthMarker(context) { index ->
                val (year, month) = months[index].first.split("-")
                "${DateFormatSymbols.getInstance(Locale.getDefault()).months[month.toInt() - 1]} $year · ${size(months[index].second)}"
            }.also { it.chartView = this }
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                isDrawGridLinesEnabled = false
                isDrawAxisLineEnabled = false
                textColor = muted
                textSize = 12f
                granularity = 1f
                labelCount = months.size
                valueFormatter = IndexAxisValueFormatter(labels)
            }
            axisLeft.apply {
                isDrawAxisLineEnabled = false
                gridColor = withAlpha(muted, 40)
                textColor = muted
                textSize = 12f
                axisMinimum = 0f
                labelCount = 4
                valueFormatter = com.github.mikephil.charting.formatter.IAxisValueFormatter { value, _ ->
                    (value * 1e6).toLong().asFileSize().formatHumanReadable(context)
                }
            }
            axisRight.isEnabled = false
            data = BarData(set).apply { barWidth = 0.55f }
            contentDescription = months.zip(labels).joinToString { (m, l) -> "$l ${size(m.second)}" }
        }
        chart.invalidate()
        // Twelve short month names do not fit a phone's width: keep every n-th, counted back from this month.
        chart.doOnLayout {
            chart.notifyDataSetChanged()
            // The renderer's own paint: it holds the label size in pixels once the data is set.
            val paint = chart.rendererXAxis.paintAxisLabels
            val widest = labels.maxOfOrNull { paint.measureText(it) } ?: 0f
            val slot = chart.viewPortHandler.contentWidth / months.size.coerceAtLeast(1)
            val step = monthLabelStep(widest + paint.textSize / 2, slot)
            chart.xAxis.valueFormatter = IndexAxisValueFormatter(
                labels.mapIndexed { i, label -> if ((months.lastIndex - i) % step == 0) label else "" }
            )
            chart.invalidate()
        }
        if (animate) chart.onFirstSight { chart.animateY(1000, Easing.EaseOutCubic) }
        // The average of the full months gives this month something to be compared with.
        binding.growthSubtitle.text = context.getString(R.string.analysis_growth_subtitle,
            size(months.dropLast(1).sumOf { it.second } / (months.size - 1).coerceAtLeast(1)), size(months.last().second))
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    // ---- Motion ------------------------------------------------------------------------------

    private fun View.rise(delay: Long) {
        if (!animate) return
        alpha = 0f
        translationY = 21 * density
        animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(420)
            .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f)).start()
    }

    /** A month's name and size above the bar that was tapped. */
    private class GrowthMarker(context: Context, private val text: (Int) -> String) :
        MarkerView(context, R.layout.analysis_growth_marker) {
        private val label = findViewById<TextView>(R.id.markerText)

        override fun refreshContent(e: Entry<*>, highlight: Highlight) {
            label.text = text(e.x.toInt())
            super.refreshContent(e, highlight)
        }

        // Centred over the bar, a little above its top.
        override var offset: MPPointF
            get() = MPPointF(-width / 2f, -height - 5 * resources.displayMetrics.density)
            set(_) {}
    }

    companion object {
        /** From this width in dp on, the overview has two columns. */
        const val WIDE_DP = 840

        /** A chart stands next to its rows when the inside of its card is at least this wide, in dp. */
        const val BESIDE_DP = 560

        /** The icon of a file type: the one of the matching home category, so a type has one sign everywhere. */
        fun kindIcon(kind: String): Int = when (kind) {
            "image" -> HomeCategory.IMAGES
            "audio" -> HomeCategory.AUDIO
            "document" -> HomeCategory.DOCUMENTS
            "video" -> HomeCategory.VIDEOS
            "apps" -> HomeCategory.APKS
            else -> null
        }?.iconRes ?: R.drawable.file_icon_white_24dp

        /** A type's icon in its colour on a tinted circle, for the top bar of its page. */
        fun kindBadge(context: Context, kind: String): android.graphics.drawable.Drawable {
            val density = context.resources.displayMetrics.density
            val color = ContextCompat.getColor(context, kindColor(kind))
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(color, 0x26))
            }
            val icon = ContextCompat.getDrawable(context, kindIcon(kind))!!.mutate().apply { setTint(color) }
            val pad = (5 * density).toInt()
            return android.graphics.drawable.LayerDrawable(arrayOf(circle, icon)).apply {
                setLayerInset(1, pad, pad, pad, pad)
                setLayerSize(0, (34 * density).toInt(), (34 * density).toInt())
                setLayerSize(1, (24 * density).toInt(), (24 * density).toInt())
            }
        }

        /** The colour of a file type in the ring, its legend rows and the scan view. */
        fun kindColor(kind: String): Int = when (kind) {
            "image" -> R.color.chart_kind_image
            "audio" -> R.color.chart_kind_audio
            "document" -> R.color.chart_kind_document
            "video" -> R.color.chart_kind_video
            "apps" -> R.color.chart_kind_apps
            else -> R.color.chart_kind_other
        }

        fun kindLabel(context: Context, kind: String): String = context.getString(
            when (kind) {
                "image" -> R.string.analysis_kind_image
                "audio" -> R.string.analysis_kind_audio
                "document" -> R.string.analysis_kind_document
                "video" -> R.string.analysis_kind_video
                "apps" -> R.string.analysis_kind_apps
                else -> R.string.analysis_kind_other
            }
        )

        /** The name of a cleanup list; the same words on the overview row and as the title of its page. */
        fun cleanupLabel(type: String): Int = when (type) {
            "duplicates" -> R.string.analysis_cleanup_duplicates
            "large" -> R.string.analysis_cleanup_large
            "old" -> R.string.analysis_cleanup_old
            "apks" -> R.string.analysis_cleanup_apks
            "trash" -> R.string.analysis_cleanup_trash
            "thumbnails" -> R.string.analysis_cleanup_thumbnails
            StorageInsights.EMPTY_FOLDERS -> R.string.analysis_cleanup_empty_folders
            else -> R.string.analysis_tab_folders
        }

        /** A top-level folder's name, with what it holds when the name alone says little ("Android", ".cache"). */
        fun folderLabel(context: Context, name: String): String = when (StorageInsights.folderKind(name)) {
            "apps" -> context.getString(R.string.analysis_folder_apps, name)
            "hidden" -> context.getString(R.string.analysis_folder_hidden, name)
            else -> name
        }
    }
}

/** Every how many months a label is drawn so that labels of [labelWidth] (with their gap) never touch in [slotWidth]. */
internal fun monthLabelStep(labelWidth: Float, slotWidth: Float): Int =
    if (slotWidth <= 0f) 1 else kotlin.math.ceil(labelWidth / slotWidth).toInt().coerceAtLeast(1)
