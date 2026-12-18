/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.database.Cursor
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.databinding.ImageEditorFragmentBinding
import me.zhanghai.android.files.editor.image.ai.ImageAiModel
import me.zhanghai.android.files.editor.image.ai.ImageAiModels
import me.zhanghai.android.files.editor.image.ai.withImageAiModel
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import kotlin.math.abs
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java8.nio.file.Paths

class ImageEditorFragment : Fragment() {
    private val model by viewModels<ImageEditorViewModel>()
    private lateinit var binding: ImageEditorFragmentBinding
    private lateinit var cropOverlay: CropOverlayView
    private lateinit var localOverlay: LocalMaskOverlayView
    private lateinit var clippingOverlay: ClippingOverlayView
    private lateinit var cutoutOverlay: ClippingOverlayView
    private lateinit var histogramView: HistogramView
    private var clippingVisible = false
    private var tool = Tool.LIGHT
    private var adjustment = Adjustment.EXPOSURE
    private var hslRange = 0
    private var gradingBand = 0
    private var curveChannel = 0
    private var exportDialog: Dialog? = null
    private var showingOriginal = false
    private var selectedLutId: String? = null
    private var renderedLookSignature: List<String> = emptyList()
    private var selectedLocalIndex = -1
    private var localBrushSize = .15f
    private var localBrushSoftness = .5f
    private var localBrushErase = false
    private var localMaskVisible = true
    private var healBrushSize = .08f
    private var aiMode = AiMode.TAP
    private var aiBestQuality = false
    private var aiSaveButton: View? = null
    private val openLut = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        val name = displayName(uri) ?: return@registerForActivityResult showToast(R.string.image_editor_lut_import_error)
        if (!name.endsWith(".cube", ignoreCase = true)) {
            showToast(R.string.image_editor_lut_import_error)
            return@registerForActivityResult
        }
        model.importLut(uri, name) { if (!it) showToast(R.string.image_editor_lut_import_error) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        ImageEditorFragmentBinding.inflate(inflater, container, false).also { binding = it }.root

    // Backgrounded editors get killed: keep unsaved edits so that they are back on return (the saved sidecar is untouched).
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Heavy brush masks make a draft of several hundred KB, past the Binder limit (TransactionTooLargeException).
        model.draftJson()?.let { draft ->
            if (draft.length <= MAX_DRAFT_CHARS) outState.putString(STATE_DRAFT, draft)
            else android.util.Log.w(TAG, "Unsaved edit of ${draft.length} chars not kept for process death")
        }
        outState.putBoolean(STATE_LEAVE_DIALOG, leaveDialog?.isShowing == true)
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        val source = File(requireArguments().getString(ARG_PATH)!!)
        applyPanelPosition()
        binding.previewContainer.doOnLayout { preview ->
            model.initialize(source, maxOf(1, preview.width, preview.height), state?.getString(STATE_DRAFT))
        }
        // "Save changes?" was open before a rotation: ask again.
        if (state?.getBoolean(STATE_LEAVE_DIALOG) == true && model.uiState.value.dirty) leave()
        // No visible title: it would be cut short between the actions on phones; TalkBack still reads the window title.
        requireActivity().title = getString(R.string.image_editor_title)
        binding.toolbar.title = null
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
        binding.toolbar.setNavigationOnClickListener { leave() }
        binding.toolbar.inflateMenu(R.menu.image_editor)
        binding.toolbar.menu.findItem(R.id.action_panel_bottom)?.apply {
            // Only wide landscape windows have a side panel to choose against.
            isVisible = binding.workArea != null
            isChecked = panelAtBottom
        }
        binding.toolbar.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.action_compare -> setShowingOriginal(!showingOriginal)
                R.id.action_undo -> model.undo()
                R.id.action_redo -> model.redo()
                R.id.action_save -> saveAndLeave()
                R.id.action_reset -> model.reset()
                R.id.action_export -> {
                    exportOptionsDialog = showImageExportDialog(
                        requireContext(), R.string.image_editor_export_copy, model::export
                    )
                }
                R.id.action_panel_bottom -> {
                    it.isChecked = !it.isChecked
                    defaultSharedPreferences.edit { putBoolean(KEY_PANEL_BOTTOM, it.isChecked) }
                    applyPanelPosition()
                }
                R.id.action_copy_image_settings -> {
                    showToast(
                        if (EditRecipeClipboard.copy(model.uiState.value.recipe)) {
                            R.string.image_recipe_copied
                        } else {
                            R.string.image_recipe_copy_error
                        }
                    )
                }
            }
            true
        }
        applySystemBarInsets()
        clippingOverlay = ClippingOverlayView(requireContext()).apply { visibility = View.GONE }
        binding.previewContainer.addView(clippingOverlay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        cutoutOverlay = ClippingOverlayView(requireContext()).apply {
            visibility = View.GONE
            contentDescription = getString(R.string.image_editor_ai_tap_hint)
            var down = PointF()
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> down = PointF(event.x, event.y)
                    MotionEvent.ACTION_UP -> {
                        val bounds = imageBounds
                        // A tap, not a drag, on the picture itself.
                        if (aiMode == AiMode.TAP && !bounds.isEmpty && bounds.contains(event.x, event.y) &&
                            kotlin.math.hypot(event.x - down.x, event.y - down.y) < dp(16)) {
                            val x = (event.x - bounds.left) / bounds.width()
                            val y = (event.y - bounds.top) / bounds.height()
                            view.performClick()
                            withImageAiModel(ImageAiModel.MOBILE_SAM, R.string.image_editor_ai_tap) {
                                model.cutoutTap(x, y)
                            }
                        }
                    }
                }
                aiMode == AiMode.TAP
            }
        }
        binding.previewContainer.addView(cutoutOverlay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        cropOverlay = CropOverlayView(requireContext()).apply { visibility = View.GONE }
        binding.previewContainer.addView(cropOverlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        localOverlay = LocalMaskOverlayView(requireContext()).apply { visibility = View.GONE }
        localOverlay.onBrushPointBudgetReached = {
            showToast(R.string.image_editor_brush_point_budget_reached)
        }
        binding.previewContainer.addView(localOverlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        histogramView = HistogramView(requireContext()).apply {
            contentDescription = getString(R.string.image_editor_histogram)
            stateDescription = getString(R.string.image_editor_state_off)
            setOnClickListener {
                clippingVisible = !clippingVisible
                stateDescription = getString(
                    if (clippingVisible) R.string.image_editor_state_on else R.string.image_editor_state_off
                )
                updateClippingVisibility()
            }
        }
        binding.histogramControl.addView(histogramView, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        binding.autoButton.setOnClickListener {
            model.autoAdjust()
            configureRuler()
        }
        localOverlay.onPanZoom = { scale, focusX, focusY, dx, dy ->
            val preview = binding.preview
            val matrix = android.graphics.Matrix(preview.imageMatrix)
            if (preview.scaleType != android.widget.ImageView.ScaleType.MATRIX) {
                preview.scaleType = android.widget.ImageView.ScaleType.MATRIX
                preview.imageMatrix = matrix
            }
            matrix.postScale(scale, scale, focusX - preview.left, focusY - preview.top)
            matrix.postTranslate(dx, dy)
            preview.imageMatrix = matrix
            updateCropBounds()
        }
        binding.preview.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateCropBounds() }
        buildTools()
        binding.toolScroll.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updateToolWidths()
        }
        binding.toolScroll.post { updateToolWidths() }
        binding.controls.addOnLayoutChangeListener { controls, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
            // 840 dp holds every chip of the widest tool in one row on a tablet; phones stay full width.
            val width = if (controls.width > dp(840)) dp(840) else ViewGroup.LayoutParams.MATCH_PARENT
            binding.controls.children.forEach { child ->
                (child.layoutParams as? LinearLayout.LayoutParams)?.let { layoutParams ->
                    layoutParams.width = width
                    layoutParams.gravity = Gravity.CENTER_HORIZONTAL
                    child.layoutParams = layoutParams
                }
            }
        }
        showTool(Tool.LIGHT)
        configureRulerButtons()
        configureOriginalHold()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
        })
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.uiState.collect(::render)
            }
        }
    }

    /** Edge to edge like the other screens: the bar below the status bar, the panel above the buttons. */
    /** True while the panel stands beside a tall enough picture: rows wrap there instead of scrolling sideways. */
    private val isSidePanel: Boolean
        get() = binding.workArea != null && !panelAtBottom &&
            sidePanelHasRoom(resources.configuration.screenHeightDp)

    private val panelAtBottom: Boolean
        get() = defaultSharedPreferences.getBoolean(KEY_PANEL_BOTTOM, false)

    /**
     * Wide landscape windows can hold the panel beside the picture or below it; the owner's default is below, like
     * on the phone. The panel's own padding carries the navigation bar inset, so it is kept across the swap.
     */
    private fun applyPanelPosition() {
        val workArea = binding.workArea ?: return
        val bottom = panelAtBottom
        val controls = binding.controls
        val padding = intArrayOf(controls.paddingLeft, controls.paddingTop, controls.paddingRight, controls.paddingBottom)
        workArea.orientation = if (bottom) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        binding.previewContainer.layoutParams = if (bottom) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        } else {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        controls.layoutParams = if (bottom) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        } else {
            LinearLayout.LayoutParams(
                resources.getDimensionPixelSize(R.dimen.image_editor_side_panel_width),
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        controls.gravity = Gravity.NO_GRAVITY
        controls.setBackgroundResource(
            if (bottom) R.drawable.image_editor_panel_background else R.drawable.image_editor_panel_background_side
        )
        controls.setPadding(padding[0], padding[1], padding[2], padding[3])
        arrangeSidePanel(workArea, !bottom)
        binding.toolRow.post { updateToolWidths() }
    }

    private var toolRail: ScrollView? = null
    private var panelTitle: TextView? = null

    /**
     * The side panel reads like a desktop editor's: the tools stand as a rail at the right edge, the panel carries the
     * tool's name as its title, and the adjustment chips wrap into lines so none is cut off. The bottom panel keeps the
     * scrolling rows. The rows move between their containers; their ids and listeners stay the same.
     */
    private fun arrangeSidePanel(workArea: LinearLayout, side: Boolean) {
        val toolRow = binding.toolRow
        val choiceRow = binding.choiceRow
        val controls = binding.controls
        (toolRow.parent as? ViewGroup)?.removeView(toolRow)
        (choiceRow.parent as? ViewGroup)?.removeView(choiceRow)
        if (side) {
            val rail = toolRail ?: ScrollView(requireContext()).apply {
                isVerticalScrollBarEnabled = false
                setBackgroundResource(R.drawable.image_editor_panel_background_side)
                contentDescription = getString(R.string.image_editor_tools)
            }.also { toolRail = it }
            toolRow.orientation = LinearLayout.VERTICAL
            toolRow.setPadding(dp(4), dp(8), dp(4), dp(8))
            rail.addView(toolRow, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            if (rail.parent == null) {
                workArea.addView(rail, LinearLayout.LayoutParams(dp(88), LinearLayout.LayoutParams.MATCH_PARENT))
            }
            binding.toolScroll.isVisible = false
        } else {
            toolRail?.let { (it.parent as? ViewGroup)?.removeView(it) }
            toolRow.orientation = LinearLayout.HORIZONTAL
            toolRow.setPadding(dp(8), 0, dp(8), 0)
            binding.toolScroll.addView(toolRow, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            binding.toolScroll.isVisible = true
        }
        // A landscape phone keeps the rail but is too low for the title, wrapped chips and the upright wheel: the
        // wheel got no height at all (A15, 15.12.2026). It keeps the scrolling chip row and the flat wheel.
        if (isSidePanel) {
            val title = panelTitle ?: TextView(requireContext()).apply {
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
                setTextColor(requireContext().getColorByAttr(android.R.attr.textColorPrimary))
                setPadding(dp(16), dp(16), dp(16), dp(8))
                isFocusable = false
            }.also { panelTitle = it }
            title.text = getString(tool.label)
            if (title.parent == null) controls.addView(title, 0, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            choiceRow.isSingleLine = false
            controls.addView(choiceRow, controls.indexOfChild(binding.choiceScroll), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(16); marginEnd = dp(16) })
            binding.choiceScroll.isVisible = false
            // The wheel stands upright and fills the panel's height: + above, − below, like a desktop jog wheel.
            arrangeRuler(upright = true)
        } else {
            panelTitle?.let { (it.parent as? ViewGroup)?.removeView(it) }
            choiceRow.isSingleLine = true
            binding.choiceScroll.addView(choiceRow, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            binding.choiceScroll.isVisible = true
            arrangeRuler(upright = false)
        }
    }

    private fun arrangeRuler(upright: Boolean) {
        val row = binding.rulerRow
        row.removeAllViews()
        row.orientation = if (upright) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        row.gravity = if (upright) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        binding.ruler.vertical = upright
        val button = dp(48)
        if (upright) {
            row.addView(binding.plus, LinearLayout.LayoutParams(button, button))
            row.addView(binding.ruler, LinearLayout.LayoutParams(dp(88), 0, 1f).apply {
                topMargin = dp(8); bottomMargin = dp(8)
            })
            row.addView(binding.minus, LinearLayout.LayoutParams(button, button))
            row.layoutParams = (row.layoutParams as LinearLayout.LayoutParams).apply {
                height = 0; weight = 1f
            }
            row.setPadding(0, dp(8), 0, dp(16))
        } else {
            row.addView(binding.minus, LinearLayout.LayoutParams(button, button))
            row.addView(binding.ruler, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(8); marginEnd = dp(8)
            })
            row.addView(binding.plus, LinearLayout.LayoutParams(button, button))
            row.layoutParams = (row.layoutParams as LinearLayout.LayoutParams).apply {
                height = dp(72); weight = 0f
            }
            row.setPadding(dp(8), 0, dp(8), 0)
        }
    }

    private fun applySystemBarInsets() {
        val panelPaddingBottom = binding.controls.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.appBar.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            val navigation = windowInsets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.controls.updatePadding(
                left = navigation.left, right = navigation.right,
                bottom = panelPaddingBottom + navigation.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun buildTools() {
        val foreground = AppCompatResources.getColorStateList(requireContext(), R.color.image_editor_tool_foreground)
        Tool.entries.forEach { item ->
            val button = MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                tag = item
                text = getString(item.label)
                isAllCaps = false
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                letterSpacing = 0f
                icon = AppCompatResources.getDrawable(requireContext(), item.icon)
                iconGravity = MaterialButton.ICON_GRAVITY_TOP
                iconPadding = dp(4)
                insetTop = 0
                insetBottom = 0
                minWidth = dp(64)
                minHeight = dp(72)
                cornerRadius = dp(16)
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setTextColor(foreground)
                iconTint = foreground
                backgroundTintList =
                    AppCompatResources.getColorStateList(requireContext(), R.color.image_editor_tool_background)
                setOnClickListener { showTool(item) }
            }
            binding.toolRow.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun updateToolWidths() {
        val row = binding.toolRow
        if (row.orientation == LinearLayout.VERTICAL) {
            // The rail: every tool as wide as the rail, one under the other.
            row.children.forEach { button ->
                button.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
            }
            return
        }
        val viewportWidth = binding.toolScroll.width
        if (viewportWidth <= 0) return
        val horizontalPadding = row.paddingStart + row.paddingEnd
        val labelWidth = row.children.filterIsInstance<MaterialButton>().maxOfOrNull { button ->
            button.paint.measureText(button.text.toString()).toInt() + button.paddingStart +
                button.paddingEnd + dp(4)
        } ?: 0
        val width = maxOf(
            dp(64), labelWidth, (viewportWidth - horizontalPadding) / Tool.entries.size
        )
        val rowWidth = width * Tool.entries.size + horizontalPadding
        val rowLayoutParams = row.layoutParams
        if (rowLayoutParams.width != rowWidth) {
            rowLayoutParams.width = rowWidth
            row.layoutParams = rowLayoutParams
        }
        row.children.forEach { button ->
            val layoutParams = button.layoutParams as LinearLayout.LayoutParams
            if (layoutParams.width != width || layoutParams.weight != 0f) {
                layoutParams.width = width
                layoutParams.weight = 0f
                button.layoutParams = layoutParams
            }
        }
    }

    private fun showTool(selected: Tool) {
        tool = selected
        // A cut-out belongs to its tool; leaving it frees the model.
        if (selected != Tool.AI) model.clearCutout()
        // Pinch-zoom exists in Local and Heal only; every other tool shows the whole picture again.
        if (selected != Tool.LOCAL && selected != Tool.HEAL) {
            binding.preview.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        binding.toolRow.children.forEach { it.isSelected = it.tag == selected }
        panelTitle?.text = getString(selected.label)
        binding.valueText.isVisible = selected != Tool.CURVES
        binding.autoButton.isVisible = selected == Tool.LIGHT
        binding.histogramControl.isVisible = selected == Tool.LIGHT || selected == Tool.CURVES
        model.setCropping(selected == Tool.CROP)
        model.setLookPreviewsActive(selected == Tool.LOOKS)
        cropOverlay.isVisible = selected == Tool.CROP && model.uiState.value.preview != null
        localOverlay.isVisible = brushOverlayActive && model.uiState.value.preview != null
        updateClippingVisibility()
        binding.specialControl.removeAllViews()
        binding.specialControl.isVisible = selected == Tool.CURVES || selected == Tool.HSL || selected == Tool.GRADING ||
            selected == Tool.CROP || selected == Tool.LOOKS || selected == Tool.LOCAL || selected == Tool.AI
        when (selected) {
            Tool.CROP -> showCropControls()
            Tool.LIGHT -> showAdjustments(listOf(
                Adjustment.EXPOSURE, Adjustment.CONTRAST, Adjustment.HIGHLIGHTS, Adjustment.SHADOWS,
                Adjustment.WHITES, Adjustment.BLACKS, Adjustment.LEVELS
            ))
            Tool.EFFECTS -> showAdjustments(listOf(
                Adjustment.CLARITY, Adjustment.TEXTURE, Adjustment.DEHAZE, Adjustment.VIGNETTE,
                Adjustment.VIGNETTE_MIDPOINT, Adjustment.VIGNETTE_FEATHER, Adjustment.GRAIN, Adjustment.GRAIN_SIZE
            ))
            Tool.DETAIL -> showAdjustments(listOf(
                Adjustment.SHARPEN, Adjustment.SHARPEN_RADIUS, Adjustment.SHARPEN_MASKING, Adjustment.NOISE_LUMINANCE,
                Adjustment.NOISE_COLOR
            ))
            Tool.COLOR -> showAdjustments(listOf(Adjustment.TEMPERATURE, Adjustment.TINT, Adjustment.SATURATION, Adjustment.VIBRANCE))
            Tool.HEAL -> showHealControls()
            Tool.LOCAL -> showLocalControls()
            Tool.CURVES -> showCurves()
            Tool.HSL -> showHsl()
            Tool.GRADING -> showGrading()
            Tool.LOOKS -> showLooks()
            Tool.AI -> showAiControls()
        }
    }

    private val brushOverlayActive
        get() = tool == Tool.LOCAL || tool == Tool.HEAL || (tool == Tool.AI && aiMode == AiMode.ERASE)

    private fun updateCutoutVisibility() {
        cutoutOverlay.isVisible = tool == Tool.AI && (aiMode == AiMode.TAP || aiMode == AiMode.SUBJECT) &&
            !showingOriginal && model.uiState.value.preview != null
    }

    /**
     * The AI tool: cut-out by tap or of the main subject, object eraser and upscaling. Each writes a new file next to
     * the original (see [ImageEditorViewModel.saveCutout]); models are downloaded on first use.
     */
    private fun showAiControls() {
        binding.choiceRow.removeAllViews()
        binding.specialControl.removeAllViews()
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        binding.rulerRow.isVisible = false
        binding.valueText.isVisible = false
        aiSaveButton = null
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            // Loading the runtime and reading the model folder stay off the main thread.
            val (supported, ramBytes, downloaded) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Triple(ImageAiModels.is64Bit, ImageAiModels.ramBytes(context), ImageAiModels.downloadedBytes(context))
            }
            if (tool != Tool.AI) return@launch
            buildAiControls(supported, ramBytes, downloaded)
        }
    }

    private fun buildAiControls(supported: Boolean, ramBytes: Long, downloaded: Long) {
        binding.specialControl.removeAllViews()
        val panel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(4))
        }
        binding.specialControl.addView(panel, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        fun hint(text: Int) = panel.addView(TextView(requireContext()).apply {
            setText(text)
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurfaceVariant, android.R.attr.textColorSecondary))
            setPadding(0, dp(4), 0, dp(4))
        })
        if (!supported) {
            hint(R.string.image_editor_ai_unsupported)
            return
        }
        choicesText(AiMode.entries.map { getString(it.label) }, aiMode.ordinal) { index ->
            aiMode = AiMode.entries[index]
            model.clearCutout()
            showAiControls()
            if (aiMode == AiMode.SUBJECT) findSubject(ramBytes)
        }
        val buttons = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun button(label: Int, filled: Boolean = false, onClick: () -> Unit) = MaterialButton(
            requireContext(), null,
            if (filled) com.google.android.material.R.attr.materialButtonStyle
            else com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            setText(label)
            isAllCaps = false
            setOnClickListener { onClick() }
            buttons.addView(this, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) })
        }
        when (aiMode) {
            AiMode.TAP, AiMode.SUBJECT -> {
                if (aiMode == AiMode.TAP) {
                    hint(R.string.image_editor_ai_tap_hint)
                } else {
                    hint(R.string.image_editor_ai_subject_hint)
                    if (ImageAiModel.autoCutout(ramBytes, true) != ImageAiModel.BIREFNET_LITE) {
                        hint(R.string.image_editor_ai_subject_small)
                    }
                }
                aiSaveButton = button(R.string.image_editor_ai_save_cutout, filled = true) { model.saveCutout() }
                    .apply { isEnabled = model.hasCutout }
                button(R.string.image_editor_ai_clear) { model.clearCutout() }
            }
            AiMode.ERASE -> {
                hint(R.string.image_editor_ai_erase_hint)
                showAiBrush()
                button(R.string.image_editor_ai_erase_run, filled = true) {
                    val eraser = if (aiBestQuality) ImageAiModel.LAMA else ImageAiModel.MI_GAN
                    if (model.eraseStrokes.strokes.isNotEmpty()) {
                        withImageAiModel(eraser, R.string.image_editor_ai_erase) { model.erase(eraser) }
                    }
                }
                button(R.string.image_editor_ai_clear) {
                    model.eraseStrokes = BrushMask()
                    localOverlay.mask = model.eraseStrokes
                }
                if (ImageAiModel.LAMA.fits(ramBytes, true)) {
                    buttons.addView(com.google.android.material.materialswitch.MaterialSwitch(requireContext()).apply {
                        setText(R.string.image_editor_ai_quality)
                        isChecked = aiBestQuality
                        setOnCheckedChangeListener { _, checked -> aiBestQuality = checked }
                    })
                } else {
                    aiBestQuality = false
                    hint(R.string.image_editor_ai_quality_needs_ram)
                }
            }
            AiMode.UPSCALE -> {
                hint(R.string.image_editor_ai_upscale_hint)
                button(R.string.image_editor_ai_upscale_run, filled = true) {
                    withImageAiModel(ImageAiModel.REAL_ESRGAN, R.string.image_editor_ai_upscale) { model.upscale() }
                }
            }
        }
        panel.addView(HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            addView(buttons)
        })
        if (downloaded > 0) {
            panel.addView(MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.image_editor_ai_remove_models,
                    android.text.format.Formatter.formatShortFileSize(requireContext(), downloaded))
                isAllCaps = false
                setOnClickListener { confirmRemoveAiModels(downloaded) }
            })
        }
        localOverlay.isVisible = brushOverlayActive && model.uiState.value.preview != null
        updateCutoutVisibility()
    }

    private fun findSubject(ramBytes: Long) {
        val auto = ImageAiModel.autoCutout(ramBytes, true)
        withImageAiModel(auto, R.string.image_editor_ai_subject) { model.cutoutAuto(auto) }
    }

    /** The eraser paints like Heal: same brush, same size ruler, but the strokes stay out of the recipe. */
    private fun showAiBrush() {
        binding.rulerRow.isVisible = true
        binding.valueText.isVisible = true
        adjustment = Adjustment.BRUSH_SIZE
        binding.ruler.minimum = .01f
        binding.ruler.maximum = MAX_HEAL_SIZE
        binding.ruler.step = .01f
        binding.ruler.neutral = healBrushSize
        binding.ruler.valueLabel = { formatValue(it) }
        binding.ruler.contentDescription = getString(R.string.image_editor_brush_size)
        binding.ruler.isEnabled = true
        binding.valueText.alpha = 1f
        binding.ruler.value = healBrushSize
        binding.ruler.onValueChanged = { value, _ ->
            healBrushSize = value.coerceIn(.01f, MAX_HEAL_SIZE)
            localOverlay.brushSize = healBrushSize
            updateValueText()
        }
        localOverlay.mask = model.eraseStrokes
        localOverlay.showMask = true
        localOverlay.brushSize = healBrushSize
        localOverlay.brushSoftness = .5f
        localOverlay.brushErase = false
        localOverlay.maximumBrushStrokes = MAX_HEAL_STROKES
        localOverlay.onBrushStrokeLimitReached = { showToast(R.string.image_editor_heal_limit_reached) }
        localOverlay.brushPointBudget = MAX_BRUSH_POINTS_TOTAL
        localOverlay.contentDescription = getString(R.string.image_editor_ai_erase_hint)
        localOverlay.onMaskChanged = { mask, _ -> model.eraseStrokes = mask as BrushMask }
        updateValueText()
    }

    private fun confirmRemoveAiModels(bytes: Long) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ai_remove_title)
            .setMessage(getString(R.string.ai_remove_text, android.text.format.Formatter.formatShortFileSize(requireContext(), bytes)))
            .setNegativeButton(R.string.image_editor_cancel, null)
            .setPositiveButton(R.string.ai_remove_confirm) { _, _ ->
                model.clearCutout()
                val context = requireContext().applicationContext
                viewLifecycleOwner.lifecycleScope.launch {
                    ImageAiModels.removeAll(context)
                    showToast(R.string.ai_removed)
                    if (tool == Tool.AI) showAiControls()
                }
            }
            .show()
    }

    private fun showHealControls() {
        binding.choiceRow.removeAllViews()
        binding.specialControl.removeAllViews()
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        binding.rulerRow.isVisible = true
        binding.ruler.isVisible = true
        adjustment = Adjustment.BRUSH_SIZE
        binding.ruler.minimum = .01f
        binding.ruler.maximum = MAX_HEAL_SIZE
        binding.ruler.step = .01f
        binding.ruler.neutral = healBrushSize
        binding.ruler.valueLabel = { formatValue(it) }
        binding.ruler.contentDescription = getString(R.string.image_editor_brush_size)
        // Coming from Looks with "None", the ruler was disabled; the brush size always works.
        binding.ruler.isEnabled = true
        binding.valueText.alpha = 1f
        binding.ruler.value = healBrushSize
        binding.ruler.onValueChanged = { value, _ ->
            healBrushSize = value.coerceIn(.01f, MAX_HEAL_SIZE)
            localOverlay.brushSize = healBrushSize
            updateValueText()
        }
        binding.minus.contentDescription = getString(
            R.string.image_editor_decrease, getString(R.string.image_editor_brush_size)
        )
        binding.plus.contentDescription = getString(
            R.string.image_editor_increase, getString(R.string.image_editor_brush_size)
        )
        syncHealOverlay()
        updateValueText()
    }

    private fun syncHealOverlay() {
        val heal = current<HealOperation>()
        val index = model.uiState.value.recipe.operations.indexOfFirst { it is HealOperation }
        localOverlay.mask = BrushMask(heal?.strokes.orEmpty())
        localOverlay.showMask = false
        localOverlay.brushSize = healBrushSize
        localOverlay.brushSoftness = .5f
        localOverlay.brushErase = false
        localOverlay.maximumBrushStrokes = MAX_HEAL_STROKES
        localOverlay.onBrushStrokeLimitReached = {
            showToast(R.string.image_editor_heal_limit_reached)
        }
        localOverlay.brushPointBudget = remainingBrushPointBudget(
            model.uiState.value.recipe.operations, index
        )
        localOverlay.contentDescription = getString(R.string.image_editor_heal_description)
        localOverlay.onMaskChanged = { mask, _ ->
            model.updateHeal(HealOperation((mask as BrushMask).strokes))
        }
    }

    private fun showLocalControls() {
        val locals = model.uiState.value.recipe.operations.withIndex()
            .filter { it.value is LocalAdjustmentOperation }
        shownLocalTypes = locals.map { (it.value as LocalAdjustmentOperation).mask::class }
        if (locals.none { it.index == selectedLocalIndex }) selectedLocalIndex = locals.firstOrNull()?.index ?: -1
        binding.rulerRow.isVisible = selectedLocalIndex >= 0
        binding.valueText.isVisible = selectedLocalIndex >= 0
        binding.choiceRow.removeAllViews()
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        binding.specialControl.removeAllViews()
        val panel = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        val contextRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
        }
        val pinList = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        locals.forEachIndexed { displayIndex, indexed ->
            val operation = indexed.value as LocalAdjustmentOperation
            val kind = localMaskKind(operation.mask)
            pinList.addView(localPinButton(
                displayIndex + 1, kind, operation.mask, indexed.index == selectedLocalIndex
            ).apply {
                // A hidden layer stays in the row, faded, and says so.
                if (!operation.visible) {
                    alpha = .5f
                    stateDescription = getString(R.string.image_editor_layer_hidden)
                }
                setOnClickListener {
                    selectedLocalIndex = indexed.index
                    showLocalControls()
                }
                setOnLongClickListener {
                    localAt(indexed.index)?.let { showLocalOptions(this, indexed.index, it) }
                    true
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        if (locals.isEmpty()) {
            // Nothing to pin yet: the three mask types stand in the middle, one tap each.
            contextRow.gravity = Gravity.CENTER
            listOf(
                Triple(MENU_LINEAR, R.string.image_editor_linear_gradient, R.drawable.image_editor_gradient_icon_24dp),
                Triple(MENU_RADIAL, R.string.image_editor_radial_gradient, R.drawable.image_editor_radial_icon_24dp),
                Triple(MENU_BRUSH, R.string.image_editor_brush, R.drawable.image_editor_brush_icon_24dp),
                Triple(MENU_WHOLE, R.string.image_editor_whole_picture, R.drawable.image_editor_whole_picture_icon_24dp)
            ).forEach { (kind, label, icon) ->
                contextRow.addView(maskTypeButton(kind, label, icon), LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginStart = dp(4); marginEnd = dp(4) })
            }
        } else {
            val addButton = iconButton(
                R.drawable.image_editor_add_icon_24dp, R.string.image_editor_add_local, outlined = true
            ).apply {
                isEnabled = locals.size < MAX_LOCAL_ADJUSTMENTS
                alpha = if (isEnabled) 1f else .38f
                setOnClickListener { showAddLocalMenu(this) }
            }
            pinList.addView(addButton, LinearLayout.LayoutParams(dp(48), dp(48)))
            contextRow.addView(HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                addView(pinList)
            }, LinearLayout.LayoutParams(0, dp(56), 1f))
        }

        val local = currentLocal()
        if (local != null) {
            contextRow.addView(contextDivider())
            if (local.mask !is WholePictureMask) contextRow.addView(maskVisibilityButton())
            if (local.mask is BrushMask) contextRow.addView(brushModeButtons())
            contextRow.addView(iconButton(
                R.drawable.image_editor_more_vert_icon_24dp,
                R.string.image_editor_more_local_options
            ).apply {
                setOnClickListener {
                    currentLocal()?.let { showLocalOptions(this, selectedLocalIndex, it) }
                }
            })
        }
        panel.addView(contextRow, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            if (locals.isEmpty()) ViewGroup.LayoutParams.WRAP_CONTENT else dp(56)
        ))
        binding.specialControl.addView(panel, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (local == null) {
            panel.addView(TextView(requireContext()).apply {
                text = getString(R.string.image_editor_add_local_hint)
                setTextColor(MaterialColors.getColor(
                    this, com.google.android.material.R.attr.colorOnSurfaceVariant,
                    requireContext().getColorByAttr(android.R.attr.textColorSecondary)
                ))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(4), dp(16), dp(8))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            localOverlay.mask = null
            return
        }
        adjustment = Adjustment.EXPOSURE
        val adjustmentChoices = listOf(
            Adjustment.EXPOSURE, Adjustment.CONTRAST, Adjustment.TEMPERATURE, Adjustment.TINT,
            Adjustment.SATURATION, Adjustment.VIBRANCE
        ).toMutableList()
        if (local.mask is BrushMask) adjustmentChoices += listOf(Adjustment.BRUSH_SIZE, Adjustment.BRUSH_SOFTNESS)
        if (local.mask is RadialGradientMask) adjustmentChoices += Adjustment.GRADIENT_FEATHER
        adjustmentChoices += Adjustment.OPACITY
        val adjustmentRow = ChipGroup(requireContext()).apply {
            isSingleLine = !isSidePanel
            isSingleSelection = true
            isSelectionRequired = true
        }
        addChoices(adjustmentRow, adjustmentChoices.map { getString(it.label) }) { index ->
            adjustment = adjustmentChoices[index]; configureRuler()
        }
        if (isSidePanel) {
            panel.addView(adjustmentRow, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        } else {
            panel.addView(HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                addView(adjustmentRow)
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        }
        syncLocalOverlay(local)
        configureRuler()
    }

    private fun localMaskKind(mask: Mask): Int = when (mask) {
        is LinearGradientMask -> R.string.image_editor_linear_gradient
        is RadialGradientMask -> R.string.image_editor_radial_gradient
        is BrushMask -> R.string.image_editor_brush
        WholePictureMask -> R.string.image_editor_whole_picture
    }

    private fun localMaskIcon(mask: Mask): Int = when (mask) {
        is LinearGradientMask -> R.drawable.image_editor_gradient_icon_24dp
        is RadialGradientMask -> R.drawable.image_editor_radial_icon_24dp
        is BrushMask -> R.drawable.image_editor_brush_icon_24dp
        WholePictureMask -> R.drawable.image_editor_whole_picture_icon_24dp
    }

    private fun localPinButton(number: Int, kind: Int, mask: Mask, selected: Boolean) =
        MaterialButton(
            requireContext(), null, com.google.android.material.R.attr.materialIconButtonFilledTonalStyle
        ).apply {
            text = number.toString()
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            icon = AppCompatResources.getDrawable(requireContext(), localMaskIcon(mask))
            iconSize = dp(18)
            iconPadding = dp(2)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            insetTop = dp(4)
            insetBottom = dp(4)
            insetLeft = dp(4)
            insetRight = dp(4)
            minWidth = 0
            minHeight = 0
            cornerRadius = dp(20)
            backgroundTintList = ColorStateList.valueOf(themedColor(
                if (selected) com.google.android.material.R.attr.colorSecondaryContainer
                else com.google.android.material.R.attr.colorSurfaceContainerHigh,
                android.R.attr.colorBackground
            ))
            val foreground = themedColor(
                if (selected) com.google.android.material.R.attr.colorOnSecondaryContainer
                else com.google.android.material.R.attr.colorOnSurfaceVariant,
                android.R.attr.textColorSecondary
            )
            setTextColor(foreground)
            iconTint = ColorStateList.valueOf(foreground)
            strokeColor = ColorStateList.valueOf(themedColor(
                androidx.appcompat.R.attr.colorPrimary, android.R.attr.colorPrimary
            ))
            strokeWidth = if (selected) dp(2) else 0
            isSelected = selected
            contentDescription = getString(
                if (selected) R.string.image_editor_local_pin_selected
                else R.string.image_editor_local_pin,
                number, getString(kind)
            )
            TooltipCompat.setTooltipText(this, contentDescription)
        }

    private fun showAddLocalMenu(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_LINEAR, 0, R.string.image_editor_linear_gradient)
                .setIcon(R.drawable.image_editor_gradient_icon_24dp)
            menu.add(0, MENU_RADIAL, 1, R.string.image_editor_radial_gradient)
                .setIcon(R.drawable.image_editor_radial_icon_24dp)
            menu.add(0, MENU_BRUSH, 2, R.string.image_editor_brush)
                .setIcon(R.drawable.image_editor_brush_icon_24dp)
            menu.add(0, MENU_WHOLE, 3, R.string.image_editor_whole_picture)
                .setIcon(R.drawable.image_editor_whole_picture_icon_24dp)
            setForceShowIcon(true)
            setOnMenuItemClickListener { item ->
                if (item.itemId !in MENU_LINEAR..MENU_BRUSH && item.itemId != MENU_WHOLE) {
                    return@setOnMenuItemClickListener false
                }
                addLocal(item.itemId)
                true
            }
            show()
        }
    }

    private fun addLocal(kind: Int) {
        val mask = when (kind) {
            MENU_LINEAR -> LinearGradientMask(MaskPoint(.25f, .5f), MaskPoint(.75f, .5f))
            MENU_RADIAL -> RadialGradientMask(MaskPoint(.5f, .5f), .35f, .35f, feather = .5f)
            MENU_WHOLE -> WholePictureMask
            else -> BrushMask()
        }
        selectedLocalIndex = model.addLocal(LocalAdjustmentOperation(mask, listOf(ExposureOperation(0f))))
        showLocalControls()
    }

    /** One labelled tonal button per mask type; the empty area state offers them directly. */
    private fun maskTypeButton(kind: Int, labelRes: Int, iconRes: Int) = MaterialButton(requireContext()).apply {
        text = getString(labelRes)
        icon = AppCompatResources.getDrawable(requireContext(), iconRes)
        // Icon above the name: three equal tiles fit any panel width, names wrap only between words.
        iconGravity = MaterialButton.ICON_GRAVITY_TOP
        iconPadding = dp(4)
        isAllCaps = false
        maxLines = 2
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        insetTop = 0
        insetBottom = 0
        minHeight = dp(72)
        cornerRadius = dp(16)
        setPadding(dp(4), dp(8), dp(4), dp(8))
        backgroundTintList = ColorStateList.valueOf(themedColor(
            com.google.android.material.R.attr.colorSecondaryContainer, android.R.attr.colorBackground
        ))
        val onContainer = themedColor(
            com.google.android.material.R.attr.colorOnSecondaryContainer, android.R.attr.textColorPrimary
        )
        setTextColor(onContainer)
        iconTint = ColorStateList.valueOf(onContainer)
        setOnClickListener { addLocal(kind) }
    }

    private fun showLocalOptions(anchor: View, index: Int, local: LocalAdjustmentOperation) {
        PopupMenu(requireContext(), anchor).apply {
            when (val mask = local.mask) {
                is LinearGradientMask -> menu.add(0, MENU_INVERT, 0, R.string.image_editor_invert)
                    .setCheckable(true).setChecked(mask.invert)
                    .setIcon(R.drawable.image_editor_invert_icon_24dp)
                is RadialGradientMask -> menu.add(0, MENU_INVERT, 0, R.string.image_editor_invert)
                    .setCheckable(true).setChecked(mask.invert)
                    .setIcon(R.drawable.image_editor_invert_icon_24dp)
                is BrushMask, WholePictureMask -> Unit
            }
            val layers = model.uiState.value.recipe.operations.indices
                .filter { model.uiState.value.recipe.operations[it] is LocalAdjustmentOperation }
            menu.add(0, MENU_LAYER_VISIBLE, 1, if (local.visible) R.string.image_editor_layer_hide else R.string.image_editor_layer_show)
                .setIcon(if (local.visible) R.drawable.image_editor_visibility_off_icon_24dp else R.drawable.image_editor_visibility_icon_24dp)
            menu.add(0, MENU_LAYER_UP, 2, R.string.image_editor_layer_up)
                .setIcon(R.drawable.image_editor_layer_up_icon_24dp).isEnabled = index != layers.last()
            menu.add(0, MENU_LAYER_DOWN, 3, R.string.image_editor_layer_down)
                .setIcon(R.drawable.image_editor_layer_down_icon_24dp).isEnabled = index != layers.first()
            menu.add(0, MENU_DELETE, 4, R.string.image_editor_delete_local)
                .setIcon(R.drawable.delete_icon_control_normal_24dp)
            setForceShowIcon(true)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_INVERT -> {
                        val mask = when (val currentMask = local.mask) {
                            is LinearGradientMask -> currentMask.copy(invert = !currentMask.invert)
                            is RadialGradientMask -> currentMask.copy(invert = !currentMask.invert)
                            is BrushMask, WholePictureMask -> return@setOnMenuItemClickListener false
                        }
                        model.updateLocal(index, local.copy(mask = mask))
                        true
                    }
                    MENU_LAYER_VISIBLE -> {
                        model.updateLocal(index, local.copy(visible = !local.visible))
                        showLocalControls()
                        true
                    }
                    MENU_LAYER_UP, MENU_LAYER_DOWN -> {
                        selectedLocalIndex = model.moveLocal(index, if (item.itemId == MENU_LAYER_UP) 1 else -1)
                        showLocalControls()
                        true
                    }
                    MENU_DELETE -> {
                        selectedLocalIndex = -1
                        model.removeLocal(index)
                        showLocalControls()
                        Snackbar.make(
                            binding.root, R.string.image_editor_local_deleted, Snackbar.LENGTH_LONG
                        ).setAction(R.string.image_editor_undo) { model.undo() }.show()
                        true
                    }
                    else -> false
                }
            }
            show()
        }
    }

    private fun maskVisibilityButton() = iconButton(
        if (localMaskVisible) R.drawable.image_editor_visibility_icon_24dp
        else R.drawable.image_editor_visibility_off_icon_24dp,
        R.string.image_editor_show_mask
    ).apply {
        isCheckable = true
        isChecked = localMaskVisible
        updateToggleStyle(this, localMaskVisible)
        setOnClickListener {
            localMaskVisible = isChecked
            localOverlay.showMask = isChecked
            setIconResource(if (isChecked) {
                R.drawable.image_editor_visibility_icon_24dp
            } else {
                R.drawable.image_editor_visibility_off_icon_24dp
            })
            updateToggleStyle(this, isChecked)
        }
    }

    private fun brushModeButtons(): MaterialButtonToggleGroup {
        val group = MaterialButtonToggleGroup(requireContext()).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val paint = iconButton(
            R.drawable.image_editor_brush_icon_24dp, R.string.image_editor_paint
        ).apply { id = View.generateViewId(); isCheckable = true }
        val erase = iconButton(
            R.drawable.image_editor_eraser_icon_24dp, R.string.image_editor_erase
        ).apply { id = View.generateViewId(); isCheckable = true }
        group.addView(paint, ViewGroup.LayoutParams(dp(48), dp(48)))
        group.addView(erase, ViewGroup.LayoutParams(dp(48), dp(48)))
        group.check(if (localBrushErase) erase.id else paint.id)
        updateToggleStyle(paint, !localBrushErase)
        updateToggleStyle(erase, localBrushErase)
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            localBrushErase = checkedId == erase.id
            localOverlay.brushErase = localBrushErase
            updateToggleStyle(paint, !localBrushErase)
            updateToggleStyle(erase, localBrushErase)
        }
        group.layoutParams = LinearLayout.LayoutParams(dp(96), dp(48))
        return group
    }

    private fun iconButton(iconRes: Int, labelRes: Int, outlined: Boolean = false) =
        MaterialButton(requireContext(), null, if (outlined) {
            com.google.android.material.R.attr.materialIconButtonOutlinedStyle
        } else {
            com.google.android.material.R.attr.materialIconButtonStyle
        }).apply {
            icon = AppCompatResources.getDrawable(requireContext(), iconRes)
            iconSize = dp(24)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = 0
            text = null
            minWidth = 0
            minHeight = 0
            insetTop = dp(4)
            insetBottom = dp(4)
            insetLeft = dp(4)
            insetRight = dp(4)
            cornerRadius = dp(20)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            iconTint = ColorStateList.valueOf(themedColor(
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                android.R.attr.textColorSecondary
            ))
            if (outlined) {
                strokeWidth = dp(1)
                strokeColor = ColorStateList.valueOf(themedColor(
                    com.google.android.material.R.attr.colorOutline,
                    android.R.attr.textColorSecondary
                ))
            }
            contentDescription = getString(labelRes)
            TooltipCompat.setTooltipText(this, getString(labelRes))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }

    private fun updateToggleStyle(button: MaterialButton, checked: Boolean) {
        button.backgroundTintList = ColorStateList.valueOf(if (checked) {
            themedColor(
                com.google.android.material.R.attr.colorSecondaryContainer,
                android.R.attr.colorBackground
            )
        } else Color.TRANSPARENT)
        button.iconTint = ColorStateList.valueOf(themedColor(
            if (checked) com.google.android.material.R.attr.colorOnSecondaryContainer
            else com.google.android.material.R.attr.colorOnSurfaceVariant,
            android.R.attr.textColorSecondary
        ))
        // The unchecked half keeps the group's outline, so the pair reads as one control.
        button.strokeWidth = dp(1)
        button.strokeColor = ColorStateList.valueOf(themedColor(
            com.google.android.material.R.attr.colorOutlineVariant, android.R.attr.textColorSecondary
        ))
        button.stateDescription = getString(
            if (checked) R.string.image_editor_state_on else R.string.image_editor_state_off
        )
    }

    private fun contextDivider() = View(requireContext()).apply {
        setBackgroundColor(themedColor(
            com.google.android.material.R.attr.colorOutlineVariant,
            android.R.attr.textColorSecondary
        ))
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(32)).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        }
    }

    private fun themedColor(attribute: Int, fallbackAttribute: Int): Int = MaterialColors.getColor(
        binding.root, attribute, requireContext().getColorByAttr(fallbackAttribute)
    )

    private fun syncLocalOverlay(local: LocalAdjustmentOperation) {
        localOverlay.mask = local.mask
        localOverlay.showMask = localMaskVisible
        localOverlay.brushSize = localBrushSize
        localOverlay.brushSoftness = localBrushSoftness
        localOverlay.brushErase = localBrushErase
        localOverlay.maximumBrushStrokes = MAX_BRUSH_STROKES
        localOverlay.onBrushStrokeLimitReached = {
            showToast(R.string.image_editor_brush_point_budget_reached)
        }
        localOverlay.contentDescription = getString(R.string.image_editor_local)
        localOverlay.brushPointBudget = remainingBrushPointBudget(
            model.uiState.value.recipe.operations, selectedLocalIndex
        )
        localOverlay.onMaskChanged = { mask, final ->
            currentLocal()?.let { updateCurrentLocal(it.copy(mask = mask), final) }
        }
    }

    private fun showLooks() {
        binding.choiceRow.removeAllViews()
        binding.rulerRow.isVisible = true
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        adjustment = Adjustment.LUT_STRENGTH
        selectedLutId = current<LutOperation>()?.lutId
        renderLookChoices(model.uiState.value.looks)
        configureRuler()
        model.prepareLookPreviews()
    }

    private fun renderLookChoices(looks: List<LookPreview>) {
        val state = model.uiState.value
        val signature = buildList {
            add("none:${System.identityHashCode(state.lookBasePreview)}:${selectedLutId == null}")
            looks.forEach {
                add("${it.lutId}:${it.title}:${System.identityHashCode(it.bitmap)}:${it.lutId == selectedLutId}")
            }
            add("save:${model.canSaveLook()}")
            state.savedLooks.forEach { add("${it.look.id}:${it.look.name}:${System.identityHashCode(it.bitmap)}") }
        }
        if (signature == renderedLookSignature && binding.specialControl.childCount > 0) return
        renderedLookSignature = signature
        binding.specialControl.removeAllViews()
        val scroll = HorizontalScrollView(requireContext()).apply {
            id = R.id.looksScroll
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        // Beside the picture the tiles wrap into a grid, like a desktop editor's preset panel.
        val row: ViewGroup = if (isSidePanel) {
            ChipGroup(requireContext()).apply {
                isSingleLine = false
                chipSpacingHorizontal = 0
                chipSpacingVertical = dp(8)
            }
        } else {
            LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        }
        fun addTile(
            label: CharSequence,
            tagValue: Any,
            bitmap: android.graphics.Bitmap?,
            placeholder: android.graphics.drawable.Drawable? = null,
            action: () -> Unit
        ) {
            val tile = LookTileView(requireContext()).apply {
                tag = tagValue
                bind(label, bitmap, placeholder)
                lookSelected = tagValue == (selectedLutId ?: NO_LOOK_TAG)
                setOnClickListener { action() }
            }
            row.addView(tile, LinearLayout.LayoutParams(dp(80), dp(100)).apply {
                marginEnd = dp(8)
            })
        }
        addTile(getString(R.string.image_editor_look_none), NO_LOOK_TAG, state.lookBasePreview) {
            selectedLutId = null
            model.clearLook()
            row.children.filterIsInstance<LookTileView>().forEach {
                it.lookSelected = it.tag == NO_LOOK_TAG
            }
            configureRuler()
        }
        // Own Looks come first, behind the tile that saves one; a long press renames or deletes them.
        addTile(
            getString(R.string.image_editor_save_look), SAVE_LOOK_TAG, null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.image_editor_save_look_icon_24dp)
        ) {
            showLookNameDialog(R.string.image_editor_save_look, "") { name ->
                model.saveLook(name) { saved ->
                    showToast(if (saved) R.string.image_editor_look_saved else R.string.image_editor_look_save_error)
                }
            }
        }
        row.children.last().apply {
            // Nothing picture-independent to keep yet (only a crop, say): the tile rests.
            isEnabled = model.canSaveLook()
            alpha = if (isEnabled) 1f else .38f
        }
        state.savedLooks.forEach { saved ->
            addTile(saved.look.name, SAVED_LOOK_TAG + saved.look.id, saved.bitmap) {
                model.applySavedLook(saved.look)
                selectedLutId = current<LutOperation>()?.lutId
                row.children.filterIsInstance<LookTileView>().forEach { child ->
                    child.lookSelected = child.tag == (selectedLutId ?: NO_LOOK_TAG)
                }
                configureRuler()
            }
            row.children.last().apply {
                setOnLongClickListener { showSavedLookMenu(this, saved.look); true }
                ViewCompat.replaceAccessibilityAction(
                    this, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                    getString(R.string.image_editor_look_options), null
                )
            }
        }
        looks.forEach { look ->
            val label = look.key?.let(::lookLabel) ?: look.title
            addTile(label, look.lutId, look.bitmap) {
                selectedLutId = look.lutId
                val strength = current<LutOperation>()?.strength ?: 1f
                model.set(LutOperation(look.lutId, strength))
                row.children.filterIsInstance<LookTileView>().forEach { child ->
                    child.lookSelected = child.tag == look.lutId
                }
                configureRuler()
            }
        }
        addTile(
            getString(R.string.image_editor_import_lut), IMPORT_LOOK_TAG, null,
            AppCompatResources.getDrawable(requireContext(), R.drawable.audio_add_icon_24dp)
        ) {
                openLut.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                })
        }
        if (isSidePanel) {
            binding.specialControl.addView(row, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            scroll.addView(row)
            binding.specialControl.addView(scroll, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun showSavedLookMenu(anchor: View, look: SavedLook) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_RENAME_LOOK, 0, R.string.rename)
            menu.add(0, MENU_DELETE_LOOK, 1, R.string.delete)
            setOnMenuItemClickListener { item ->
                if (item.itemId == MENU_RENAME_LOOK) {
                    showLookNameDialog(R.string.rename, look.name) { name ->
                        model.renameLook(look.id, name) { if (!it) showToast(R.string.image_editor_look_save_error) }
                    }
                } else {
                    MaterialAlertDialogBuilder(requireContext())
                        .setMessage(getString(R.string.image_editor_look_delete_confirm, look.name))
                        .setPositiveButton(R.string.delete) { _, _ ->
                            model.deleteLook(look.id) { if (!it) showToast(R.string.image_editor_look_save_error) }
                        }
                        .setNegativeButton(R.string.image_editor_cancel, null)
                        .show()
                }
                true
            }
        }.show()
    }

    /** Asks for a Look name; OK stays off while the name is blank. */
    private fun showLookNameDialog(title: Int, initial: String, onName: (String) -> Unit) {
        val edit = com.google.android.material.textfield.TextInputEditText(requireContext()).apply {
            setText(initial)
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_LOOK_NAME_LENGTH))
        }
        val layout = com.google.android.material.textfield.TextInputLayout(requireContext()).apply {
            hint = getString(R.string.image_editor_look_name)
            addView(edit)
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(layout)
            .setPositiveButton(R.string.save) { _, _ -> onName(edit.text.toString().trim()) }
            .setNegativeButton(R.string.image_editor_cancel, null)
            .show()
        val save = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
        save.isEnabled = initial.isNotBlank()
        edit.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) { save.isEnabled = !s.isNullOrBlank() }
        })
        edit.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun lookLabel(key: String): String = getString(when (key) {
        "warm" -> R.string.image_editor_look_warm
        "cool" -> R.string.image_editor_look_cool
        "faded" -> R.string.image_editor_look_faded
        "contrast" -> R.string.image_editor_look_contrast
        "mono" -> R.string.image_editor_look_mono
        else -> R.string.image_editor_look_film
    })

    private fun showAdjustments(items: List<Adjustment>) {
        binding.rulerRow.isVisible = true
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        choices(items.map { it.label }) { index -> adjustment = items[index]; configureRuler() }
        adjustment = items.first()
        configureRuler()
    }

    private fun showCropControls() {
        binding.rulerRow.isVisible = true
        binding.valueText.isVisible = true
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        adjustment = Adjustment.STRAIGHTEN
        current<CropOperation>()?.let { cropOverlay.crop = NormalizedCrop(it.left, it.top, it.right, it.bottom) }
        binding.choiceRow.removeAllViews()
        binding.specialControl.removeAllViews()
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val aspects = ChipGroup(requireContext()).apply {
            isSingleLine = !isSidePanel
            isSingleSelection = true
            isSelectionRequired = true
        }
        addChoices(aspects, listOf(
            getString(R.string.image_editor_free), getString(R.string.image_editor_original),
            "1:1", "4:3", "16:9", "3:2"
        )) { index ->
            val aspect = CropAspect.entries[index]
            // The crop tool's preview is turned but uncropped: ratios follow what the frame sits on.
            val state = model.uiState.value
            val bitmap = state.preview ?: state.originalPreview ?: return@addChoices
            val crop = cropForAspect(bitmap.width, bitmap.height, aspect)
            cropOverlay.crop = crop
            model.set(CropOperation(crop.left, crop.top, crop.right, crop.bottom))
        }
        if (isSidePanel) {
            row.addView(aspects, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            row.addView(HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                addView(aspects)
            }, LinearLayout.LayoutParams(0, dp(56), 1f))
        }
        row.addView(contextDivider())
        row.addView(iconButton(
            R.drawable.image_editor_rotate_90_icon_24dp, R.string.image_editor_rotate
        ).apply {
            setOnClickListener {
                val old = current<RotateOperation>() ?: RotateOperation()
                model.set(old.copy(quarterTurns = old.quarterTurns + 1))
            }
        })
        row.addView(iconButton(
            R.drawable.image_editor_flip_icon_24dp, R.string.image_editor_flip
        ).apply {
            setOnClickListener {
                val old = current<FlipOperation>() ?: FlipOperation()
                model.set(old.copy(horizontal = !old.horizontal))
            }
        })
        binding.specialControl.addView(row, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            // Beside the picture the ratio chips wrap, so the row grows with them.
            if (isSidePanel) ViewGroup.LayoutParams.WRAP_CONTENT else dp(56)
        ))
        cropOverlay.onCropChanged = { crop, final ->
            if (!final) model.beginChange()
            model.set(CropOperation(crop.left, crop.top, crop.right, crop.bottom), final)
        }
        configureRuler()
    }

    private fun showCurves() {
        binding.rulerRow.isVisible = false
        binding.specialControl.layoutParams.height = dp(256)
        binding.specialControl.removeAllViews()
        choicesText(listOf("RGB", "R", "G", "B"), curveChannel) { curveChannel = it; showCurves() }
        val operation = current<CurvesOperation>() ?: CurvesOperation()
        val view = CurveEditorView(requireContext()).apply {
            points = listOf(operation.master, operation.red, operation.green, operation.blue)[curveChannel]
            curveColor = if (curveChannel == 0) {
                requireContext().getColorByAttr(androidx.appcompat.R.attr.colorPrimary)
            } else {
                listOf(Color.WHITE, Color.RED, Color.GREEN, Color.BLUE)[curveChannel]
            }
            lineColor = requireContext().getColorByAttr(android.R.attr.textColorSecondary)
            contentDescription = getString(R.string.image_editor_curves)
            onPointsChanged = { points, final ->
                if (!final) model.beginChange()
                val old = current<CurvesOperation>() ?: CurvesOperation()
                model.set(when (curveChannel) { 0 -> old.copy(master = points); 1 -> old.copy(red = points); 2 -> old.copy(green = points); else -> old.copy(blue = points) }, final)
            }
        }
        binding.specialControl.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun showHsl() {
        binding.rulerRow.isVisible = true
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        choices(listOf(Adjustment.HUE.label, Adjustment.SATURATION.label, Adjustment.LIGHTNESS.label)) { index ->
            adjustment = listOf(Adjustment.HUE, Adjustment.SATURATION, Adjustment.LIGHTNESS)[index]
            configureRuler()
        }
        adjustment = Adjustment.HUE
        // The eight colours share the width (all visible on a 411 dp phone); only a narrower panel scrolls.
        val scroll = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            isFillViewport = true
        }
        // Beside the picture the eight colours wrap into two rows of four instead of running off the panel.
        val row: ViewGroup = if (isSidePanel) {
            ChipGroup(requireContext()).apply {
                isSingleLine = false
                chipSpacingHorizontal = 0
                chipSpacingVertical = dp(8)
            }
        } else {
            LinearLayout(requireContext()).apply { gravity = android.view.Gravity.CENTER }
        }
        HSL_COLORS.forEachIndexed { index, color ->
            val swatch = HslColorSwatchView(requireContext()).apply {
                swatchColor = color
                isSelected = index == hslRange
                contentDescription = getString(R.string.image_editor_hsl_range, index * 45)
                setOnClickListener {
                    hslRange = index
                    row.children.forEachIndexed { childIndex, child -> child.isSelected = childIndex == index }
                    configureRuler()
                }
            }
            row.addView(swatch, if (isSidePanel) {
                LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) }
            } else {
                LinearLayout.LayoutParams(dp(46), dp(48), 1f) // 46 dp holds the 23 dp selection ring
            })
        }
        if (isSidePanel) {
            binding.specialControl.addView(row, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        } else {
            scroll.addView(row)
            binding.specialControl.addView(scroll, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
            ))
        }
        configureRuler()
    }

    /** A tint per tone band: the band chips choose which tint the strength and hue steppers set. */
    private fun showGrading() {
        binding.rulerRow.isVisible = true
        binding.specialControl.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        val items = listOf(
            Adjustment.GRADING_AMOUNT, Adjustment.GRADING_HUE, Adjustment.GRADING_BALANCE, Adjustment.GRADING_BLEND
        )
        choices(items.map { it.label }) { index -> adjustment = items[index]; configureRuler() }
        adjustment = items.first()
        val bands = ChipGroup(requireContext()).apply {
            isSingleLine = !isSidePanel
            isSingleSelection = true
            isSelectionRequired = true
        }
        addChoices(bands, listOf(
            getString(R.string.image_editor_shadows), getString(R.string.image_editor_midtones),
            getString(R.string.image_editor_highlights)
        ), gradingBand) { band -> gradingBand = band; configureRuler() }
        binding.specialControl.addView(bands, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        configureRuler()
    }

    private fun choices(labels: List<Int>, selected: (Int) -> Unit) {
        choicesText(labels.map(::getString), 0, selected)
    }

    private fun choicesText(labels: List<String>, checked: Int = 0, selected: (Int) -> Unit) {
        binding.choiceRow.removeAllViews()
        addChoices(binding.choiceRow, labels, checked, selected)
    }

    private fun addChoices(
        group: ChipGroup,
        labels: List<String>,
        checked: Int = 0,
        selected: (Int) -> Unit
    ) {
        labels.forEachIndexed { index, label -> group.addView(Chip(requireContext()).apply {
            // Chip has no four-argument constructor; the filter style comes in through its drawable.
            setChipDrawable(ChipDrawable.createFromAttributes(
                requireContext(), null, 0, com.google.android.material.R.style.Widget_Material3_Chip_Filter
            ))
            id = View.generateViewId()
            text = label
            isCheckable = true
            // The 48 dp touch target comes from the Material default; only the visible height is reduced.
            setEnsureMinTouchTargetSize(true)
            chipMinHeight = dp(32).toFloat()
            setOnClickListener { selected(index); reveal() }
            if (index == checked) { isChecked = true; post { reveal() } }
        }) }
    }

    /** Scrolls the chip row so this chip is fully on screen. */
    private fun View.reveal() = requestRectangleOnScreen(Rect(0, 0, width, height))

    private fun configureRuler() {
        val spec = adjustment
        binding.ruler.isVisible = true
        binding.ruler.minimum = spec.minimum; binding.ruler.maximum = spec.maximum
        binding.ruler.step = spec.step; binding.ruler.neutral = spec.neutral
        binding.ruler.valueLabel = { formatValue(it) }
        binding.ruler.contentDescription = getString(spec.label)
        binding.ruler.value = currentValue(spec)
        val lookMissing = spec == Adjustment.LUT_STRENGTH && selectedLutId == null
        // A shape or size setting only shows on a picture that has its effect; until then it rests, dimmed.
        val effectMissing = when (spec) {
            Adjustment.VIGNETTE_MIDPOINT, Adjustment.VIGNETTE_FEATHER -> current<VignetteOperation>() == null
            Adjustment.GRAIN_SIZE -> current<GrainOperation>() == null
            Adjustment.SHARPEN_RADIUS, Adjustment.SHARPEN_MASKING -> current<SharpenOperation>() == null
            // A hue without strength would vanish again; the band's strength comes first.
            Adjustment.GRADING_HUE -> gradingValue(current<ColorGradingOperation>(), Adjustment.GRADING_AMOUNT) == 0f
            Adjustment.GRADING_BALANCE, Adjustment.GRADING_BLEND -> current<ColorGradingOperation>() == null
            else -> false
        }
        val rulerEnabled = !lookMissing && !effectMissing
        binding.ruler.isEnabled = rulerEnabled
        binding.minus.isEnabled = rulerEnabled
        binding.plus.isEnabled = rulerEnabled
        binding.valueText.alpha = if (rulerEnabled) 1f else .38f
        // With no Look chosen there is no strength to set: the row steps aside but keeps its height, so the panel
        // does not jump when a Look is picked.
        listOf(binding.rulerRow, binding.valueText).forEach { view ->
            if (view.visibility != View.GONE) view.visibility = if (lookMissing) View.INVISIBLE else View.VISIBLE
        }
        binding.minus.contentDescription = getString(R.string.image_editor_decrease, getString(spec.label))
        binding.plus.contentDescription = getString(R.string.image_editor_increase, getString(spec.label))
        updateValueText()
        binding.ruler.onValueChanged = { value, final ->
            if (!final) model.beginChange()
            setValue(spec, value, final)
            updateValueText()
        }
    }

    private fun configureRulerButtons() {
        repeatButton(binding.minus, -1)
        repeatButton(binding.plus, 1)
    }

    private fun repeatButton(button: View, direction: Int) {
        // A held button is one change: the repeats stay open and lifting the finger records a single undo step.
        // Still one step at a time, but quicker the longer it is held: from 10 to about 30 steps a second.
        val repeat = object : Runnable {
            var count = 0
            override fun run() {
                step(direction, final = false)
                repeatHandler.postDelayed(this, (100L - 3L * count++).coerceAtLeast(33L))
            }
        }
        button.setOnClickListener { step(direction) }
        button.setOnLongClickListener {
            model.beginChange(); step(direction, final = false); repeat.count = 0; heldRepeat = repeat
            repeatHandler.postDelayed(repeat, 100); true
        }
        button.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                repeatHandler.removeCallbacks(repeat)
                heldRepeat = null
                setValue(adjustment, binding.ruler.value, true)
            }
            false
        }
    }

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var heldRepeat: Runnable? = null

    private fun step(direction: Int, final: Boolean = true) {
        binding.ruler.value += direction * binding.ruler.step
        setValue(adjustment, binding.ruler.value, final)
        updateValueText()
    }

    private fun setValue(spec: Adjustment, value: Float, final: Boolean) {
        if (tool == Tool.HEAL) {
            healBrushSize = value.coerceIn(.01f, MAX_HEAL_SIZE)
            localOverlay.brushSize = healBrushSize
            binding.ruler.value = healBrushSize
            return
        }
        if (tool != Tool.LOCAL) {
            model.set(operationFor(spec, value), final)
            return
        }
        if (spec == Adjustment.BRUSH_SIZE || spec == Adjustment.BRUSH_SOFTNESS) {
            if (spec == Adjustment.BRUSH_SIZE) localBrushSize = value else localBrushSoftness = value
            localOverlay.brushSize = localBrushSize; localOverlay.brushSoftness = localBrushSoftness
            return
        }
        val local = currentLocal() ?: return
        if (spec == Adjustment.OPACITY) {
            updateCurrentLocal(local.copy(opacity = value), final)
            return
        }
        if (spec == Adjustment.GRADIENT_FEATHER) {
            val radial = local.mask as? RadialGradientMask ?: return
            updateCurrentLocal(local.copy(mask = radial.copy(feather = value)), final)
            return
        }
        val values = local.adjustments.toMutableList()
        fun replace(type: String, operation: EditOperation) {
            val index = values.indexOfLast { it.type == type }
            if (index >= 0) values[index] = operation else values += operation
        }
        when (spec) {
            Adjustment.EXPOSURE -> replace("exposure", ExposureOperation(value))
            Adjustment.CONTRAST -> replace("contrast", ContrastOperation(value))
            Adjustment.TEMPERATURE, Adjustment.TINT -> {
                val old = values.filterIsInstance<WhiteBalanceOperation>().lastOrNull() ?: WhiteBalanceOperation()
                replace("white_balance", if (spec == Adjustment.TEMPERATURE) old.copy(temperature = value) else old.copy(tint = value))
            }
            Adjustment.SATURATION, Adjustment.VIBRANCE -> {
                val old = values.filterIsInstance<VibranceSaturationOperation>().lastOrNull() ?: VibranceSaturationOperation()
                replace("vibrance_saturation", if (spec == Adjustment.SATURATION) old.copy(saturation = value) else old.copy(vibrance = value))
            }
            else -> Unit
        }
        updateCurrentLocal(local.copy(adjustments = values), final)
    }

    private fun operationFor(spec: Adjustment, value: Float): EditOperation = when (spec) {
        Adjustment.EXPOSURE -> ExposureOperation(value)
        Adjustment.CONTRAST -> ContrastOperation(value)
        Adjustment.LEVELS -> LevelsOperation(gamma = List(3) { value })
        Adjustment.TEMPERATURE -> (current<WhiteBalanceOperation>() ?: WhiteBalanceOperation()).copy(temperature = value)
        Adjustment.TINT -> (current<WhiteBalanceOperation>() ?: WhiteBalanceOperation()).copy(tint = value)
        Adjustment.SATURATION -> if (tool == Tool.HSL) hslOperation(spec, value) else (current<VibranceSaturationOperation>() ?: VibranceSaturationOperation()).copy(saturation = value)
        Adjustment.VIBRANCE -> (current<VibranceSaturationOperation>() ?: VibranceSaturationOperation()).copy(vibrance = value)
        Adjustment.STRAIGHTEN -> (current<RotateOperation>() ?: RotateOperation()).copy(angleDegrees = value)
        Adjustment.LUT_STRENGTH -> LutOperation(requireNotNull(selectedLutId), value)
        Adjustment.HIGHLIGHTS -> (current<ToneOperation>() ?: ToneOperation()).copy(highlights = value)
        Adjustment.SHADOWS -> (current<ToneOperation>() ?: ToneOperation()).copy(shadows = value)
        Adjustment.WHITES -> (current<ToneOperation>() ?: ToneOperation()).copy(whites = value)
        Adjustment.BLACKS -> (current<ToneOperation>() ?: ToneOperation()).copy(blacks = value)
        // The shape and size settings stay as they are when the strength changes, and the other way round.
        Adjustment.VIGNETTE -> (current<VignetteOperation>() ?: VignetteOperation(0f)).copy(amount = value)
        Adjustment.VIGNETTE_MIDPOINT -> (current<VignetteOperation>() ?: VignetteOperation(0f)).copy(midpoint = value)
        Adjustment.VIGNETTE_FEATHER -> (current<VignetteOperation>() ?: VignetteOperation(0f)).copy(feather = value)
        Adjustment.GRAIN -> (current<GrainOperation>() ?: GrainOperation(0f)).copy(amount = value)
        Adjustment.GRAIN_SIZE -> (current<GrainOperation>() ?: GrainOperation(0f)).copy(size = value)
        Adjustment.SHARPEN -> (current<SharpenOperation>() ?: SharpenOperation(0f)).copy(amount = value)
        Adjustment.SHARPEN_RADIUS -> (current<SharpenOperation>() ?: SharpenOperation(0f)).copy(radius = value)
        Adjustment.SHARPEN_MASKING -> (current<SharpenOperation>() ?: SharpenOperation(0f)).copy(masking = value)
        Adjustment.NOISE_LUMINANCE -> (current<NoiseReductionOperation>() ?: NoiseReductionOperation()).copy(luminance = value)
        Adjustment.NOISE_COLOR -> (current<NoiseReductionOperation>() ?: NoiseReductionOperation()).copy(color = value)
        Adjustment.CLARITY -> (current<LocalContrastOperation>() ?: LocalContrastOperation()).copy(clarity = value)
        Adjustment.TEXTURE -> (current<LocalContrastOperation>() ?: LocalContrastOperation()).copy(texture = value)
        Adjustment.DEHAZE -> (current<LocalContrastOperation>() ?: LocalContrastOperation()).copy(dehaze = value)
        Adjustment.GRADING_AMOUNT, Adjustment.GRADING_HUE, Adjustment.GRADING_BALANCE, Adjustment.GRADING_BLEND ->
            gradingOperation(spec, value)
        Adjustment.HUE, Adjustment.LIGHTNESS -> hslOperation(spec, value)
        Adjustment.BRUSH_SIZE, Adjustment.BRUSH_SOFTNESS, Adjustment.GRADIENT_FEATHER, Adjustment.OPACITY ->
            error("Mask settings are local")
    }

    private fun gradingOperation(spec: Adjustment, value: Float): ColorGradingOperation {
        val old = current<ColorGradingOperation>() ?: ColorGradingOperation()
        return when (spec) {
            Adjustment.GRADING_BALANCE -> old.copy(balance = value)
            Adjustment.GRADING_BLEND -> old.copy(blend = value)
            Adjustment.GRADING_HUE -> when (gradingBand) {
                0 -> old.copy(shadowsHue = value); 1 -> old.copy(midtonesHue = value); else -> old.copy(highlightsHue = value)
            }
            else -> when (gradingBand) {
                0 -> old.copy(shadowsAmount = value); 1 -> old.copy(midtonesAmount = value); else -> old.copy(highlightsAmount = value)
            }
        }
    }

    private fun gradingValue(operation: ColorGradingOperation?, spec: Adjustment): Float {
        val grading = operation ?: ColorGradingOperation()
        return when (spec) {
            Adjustment.GRADING_BALANCE -> grading.balance
            Adjustment.GRADING_BLEND -> grading.blend
            Adjustment.GRADING_HUE -> listOf(grading.shadowsHue, grading.midtonesHue, grading.highlightsHue)[gradingBand]
            else -> listOf(grading.shadowsAmount, grading.midtonesAmount, grading.highlightsAmount)[gradingBand]
        }
    }

    private fun hslOperation(spec: Adjustment, value: Float): HslOperation {
        val old = current<HslOperation>() ?: HslOperation()
        val ranges = old.ranges.toMutableList(); val item = ranges[hslRange]
        ranges[hslRange] = when (spec) { Adjustment.HUE -> item.copy(hueDegrees = value); Adjustment.SATURATION -> item.copy(saturation = value); else -> item.copy(lightness = value) }
        return HslOperation(ranges)
    }

    private fun currentValue(spec: Adjustment): Float {
        if (tool == Tool.HEAL || tool == Tool.AI) return healBrushSize
        if (tool == Tool.LOCAL) {
            val values = currentLocal()?.adjustments.orEmpty()
            return when (spec) {
                Adjustment.EXPOSURE -> values.filterIsInstance<ExposureOperation>().lastOrNull()?.ev ?: 0f
                Adjustment.CONTRAST -> values.filterIsInstance<ContrastOperation>().lastOrNull()?.factor ?: 1f
                Adjustment.TEMPERATURE -> values.filterIsInstance<WhiteBalanceOperation>().lastOrNull()?.temperature ?: 0f
                Adjustment.TINT -> values.filterIsInstance<WhiteBalanceOperation>().lastOrNull()?.tint ?: 0f
                Adjustment.SATURATION -> values.filterIsInstance<VibranceSaturationOperation>().lastOrNull()?.saturation ?: 0f
                Adjustment.VIBRANCE -> values.filterIsInstance<VibranceSaturationOperation>().lastOrNull()?.vibrance ?: 0f
                Adjustment.BRUSH_SIZE -> localBrushSize
                Adjustment.BRUSH_SOFTNESS -> localBrushSoftness
                Adjustment.GRADIENT_FEATHER -> (currentLocal()?.mask as? RadialGradientMask)?.feather ?: .5f
                Adjustment.OPACITY -> currentLocal()?.opacity ?: 1f
                else -> spec.neutral
            }
        }
        return when (spec) {
        Adjustment.EXPOSURE -> current<ExposureOperation>()?.ev ?: 0f
        Adjustment.CONTRAST -> current<ContrastOperation>()?.factor ?: 1f
        Adjustment.LEVELS -> current<LevelsOperation>()?.gamma?.first() ?: 1f
        Adjustment.TEMPERATURE -> current<WhiteBalanceOperation>()?.temperature ?: 0f
        Adjustment.TINT -> current<WhiteBalanceOperation>()?.tint ?: 0f
        Adjustment.SATURATION -> if (tool == Tool.HSL) current<HslOperation>()?.ranges?.get(hslRange)?.saturation ?: 0f else current<VibranceSaturationOperation>()?.saturation ?: 0f
        Adjustment.VIBRANCE -> current<VibranceSaturationOperation>()?.vibrance ?: 0f
        Adjustment.STRAIGHTEN -> current<RotateOperation>()?.angleDegrees ?: 0f
        Adjustment.LUT_STRENGTH -> current<LutOperation>()?.strength ?: 1f
        Adjustment.HIGHLIGHTS -> current<ToneOperation>()?.highlights ?: 0f
        Adjustment.SHADOWS -> current<ToneOperation>()?.shadows ?: 0f
        Adjustment.WHITES -> current<ToneOperation>()?.whites ?: 0f
        Adjustment.BLACKS -> current<ToneOperation>()?.blacks ?: 0f
        Adjustment.VIGNETTE -> current<VignetteOperation>()?.amount ?: 0f
        Adjustment.GRAIN -> current<GrainOperation>()?.amount ?: 0f
        Adjustment.SHARPEN -> current<SharpenOperation>()?.amount ?: 0f
        Adjustment.VIGNETTE_MIDPOINT -> current<VignetteOperation>()?.midpoint ?: spec.neutral
        Adjustment.VIGNETTE_FEATHER -> current<VignetteOperation>()?.feather ?: spec.neutral
        Adjustment.GRAIN_SIZE -> current<GrainOperation>()?.size ?: spec.neutral
        Adjustment.SHARPEN_RADIUS -> current<SharpenOperation>()?.radius ?: spec.neutral
        Adjustment.SHARPEN_MASKING -> current<SharpenOperation>()?.masking ?: spec.neutral
        Adjustment.NOISE_LUMINANCE -> current<NoiseReductionOperation>()?.luminance ?: 0f
        Adjustment.NOISE_COLOR -> current<NoiseReductionOperation>()?.color ?: 0f
        Adjustment.CLARITY -> current<LocalContrastOperation>()?.clarity ?: 0f
        Adjustment.TEXTURE -> current<LocalContrastOperation>()?.texture ?: 0f
        Adjustment.DEHAZE -> current<LocalContrastOperation>()?.dehaze ?: 0f
        Adjustment.GRADING_AMOUNT, Adjustment.GRADING_HUE, Adjustment.GRADING_BALANCE, Adjustment.GRADING_BLEND ->
            gradingValue(current<ColorGradingOperation>(), spec)
        Adjustment.HUE -> current<HslOperation>()?.ranges?.get(hslRange)?.hueDegrees ?: 0f
        Adjustment.LIGHTNESS -> current<HslOperation>()?.ranges?.get(hslRange)?.lightness ?: 0f
        Adjustment.BRUSH_SIZE -> localBrushSize
        Adjustment.BRUSH_SOFTNESS -> localBrushSoftness
        Adjustment.GRADIENT_FEATHER -> .5f
        Adjustment.OPACITY -> 1f
        }
    }

    private fun currentLocal(): LocalAdjustmentOperation? =
        model.uiState.value.recipe.operations.getOrNull(selectedLocalIndex) as? LocalAdjustmentOperation

    private fun localAt(index: Int): LocalAdjustmentOperation? =
        model.uiState.value.recipe.operations.getOrNull(index) as? LocalAdjustmentOperation

    private fun updateCurrentLocal(operation: LocalAdjustmentOperation, final: Boolean = true) {
        if (selectedLocalIndex >= 0) model.updateLocal(selectedLocalIndex, operation, final)
    }

    private inline fun <reified T : EditOperation> current(): T? = model.uiState.value.recipe.operations.filterIsInstance<T>().lastOrNull()

    private fun updateValueText() {
        val value = formatValue(binding.ruler.value)
        binding.valueText.text = getString(R.string.image_editor_value, getString(adjustment.label), value)
        binding.ruler.stateDescription = value
        // At an end of the range the step button in that direction rests.
        val halfStep = binding.ruler.step / 2f
        binding.minus.isEnabled = binding.ruler.isEnabled && binding.ruler.value > binding.ruler.minimum + halfStep
        binding.plus.isEnabled = binding.ruler.isEnabled && binding.ruler.value < binding.ruler.maximum - halfStep
    }

    private fun formatValue(value: Float) = when (adjustment) {
        Adjustment.STRAIGHTEN -> signedValue(value, 1) + "°"
        Adjustment.HUE -> signedValue(value, 0) + "°"
        Adjustment.LUT_STRENGTH, Adjustment.GRAIN, Adjustment.SHARPEN,
        Adjustment.BRUSH_SIZE, Adjustment.BRUSH_SOFTNESS, Adjustment.GRADIENT_FEATHER, Adjustment.OPACITY,
        Adjustment.VIGNETTE_MIDPOINT, Adjustment.VIGNETTE_FEATHER, Adjustment.SHARPEN_MASKING,
        Adjustment.NOISE_LUMINANCE, Adjustment.NOISE_COLOR, Adjustment.GRADING_AMOUNT,
        Adjustment.GRADING_BLEND -> percentValue(value * 100f)
        Adjustment.GRADING_HUE -> String.format("%.0f°", value)
        Adjustment.GRADING_BALANCE -> signedValue(value * 100f, 0)
        Adjustment.GRAIN_SIZE, Adjustment.SHARPEN_RADIUS -> String.format("%.1f", value)
        Adjustment.HIGHLIGHTS, Adjustment.SHADOWS, Adjustment.WHITES, Adjustment.BLACKS, Adjustment.VIGNETTE,
        Adjustment.CLARITY, Adjustment.TEXTURE, Adjustment.DEHAZE ->
            signedValue(value * 100f, 0)
        // Every slider moves one shown unit per step: exposure in hundredths of a stop, the others in whole points.
        Adjustment.EXPOSURE -> signedValue(value - adjustment.neutral, 2)
        else -> signedValue((value - adjustment.neutral) * 100f, 0)
    }

    /** Zero carries no sign ("0,0", not "+0,0"); every other value shows its direction. */
    private fun signedValue(value: Float, decimals: Int): String {
        val magnitude = String.format("%.${decimals}f", abs(value))
        return if (magnitude.all { it == '0' || it == ',' || it == '.' }) magnitude
            else String.format("%+.${decimals}f", value)
    }

    /** German sets a narrow space before the percent sign. */
    private fun percentValue(value: Float): String =
        String.format("%.0f", value) + if (Locale.getDefault().language == "de") "\u202F%" else "%"

    private fun configureOriginalHold() {
        val show = Runnable { setShowingOriginal(true) }
        binding.previewContainer.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> binding.previewContainer.postDelayed(show, 250)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    binding.previewContainer.removeCallbacks(show)
                    if (showingOriginal) setShowingOriginal(false)
                }
            }
            true
        }
    }

    /**
     * A zoomed preview (Local, Heal) keeps its matrix for the old bitmap size: scale it along, or a quick pass at a
     * third of the size, the uncropped crop preview or a rotation is drawn in a corner.
     */
    private fun setPreviewBitmap(bitmap: android.graphics.Bitmap?) {
        val preview = binding.preview
        val old = preview.drawable
        if (preview.scaleType == android.widget.ImageView.ScaleType.MATRIX && bitmap != null && old != null &&
            old.intrinsicWidth > 0 && old.intrinsicHeight > 0 &&
            kotlin.math.abs(old.intrinsicWidth.toFloat() / old.intrinsicHeight - bitmap.width.toFloat() / bitmap.height) > .02f) {
            // Another shape (the uncropped original, an undone crop or turn): the zoom no longer fits, show it whole.
            preview.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            preview.setImageBitmap(bitmap)
        } else if (preview.scaleType == android.widget.ImageView.ScaleType.MATRIX && bitmap != null && old != null &&
            old.intrinsicWidth > 0 && (old.intrinsicWidth != bitmap.width || old.intrinsicHeight != bitmap.height)) {
            val matrix = android.graphics.Matrix(preview.imageMatrix)
            matrix.preScale(old.intrinsicWidth / bitmap.width.toFloat(), old.intrinsicHeight / bitmap.height.toFloat())
            preview.setImageBitmap(bitmap)
            preview.imageMatrix = matrix
        } else {
            preview.setImageBitmap(bitmap)
        }
    }

    /**
     * Before/after: the toolbar button switches to the original and back (the press on the picture shows it while
     * held); the button is tinted in the accent while the original is up, so it never looks like a lost edit.
     */
    private fun setShowingOriginal(original: Boolean) {
        showingOriginal = original
        val state = model.uiState.value
        setPreviewBitmap(if (original) state.originalPreview else state.preview)
        binding.preview.contentDescription = getString(
            if (original) R.string.image_editor_original else R.string.image_editor_edited
        )
        binding.toolbar.menu.findItem(R.id.action_compare)?.let { item ->
            item.isChecked = original
            androidx.core.view.MenuItemCompat.setIconTintList(item, if (original) {
                ColorStateList.valueOf(themedColor(androidx.appcompat.R.attr.colorPrimary, android.R.attr.colorPrimary))
            } else null)
        }
        updateClippingVisibility()
        updateCutoutVisibility()
        updateCropBounds()
    }

    private fun render(state: ImageEditorUiState) {
        if (!showingOriginal && state.preview != null) {
            setPreviewBitmap(state.preview)
            binding.preview.post { updateCropBounds() }
        }
        cropOverlay.isVisible = tool == Tool.CROP && state.preview != null
        localOverlay.isVisible = brushOverlayActive && state.preview != null
        clippingOverlay.overlay = state.clippingOverlay
        cutoutOverlay.overlay = state.cutoutOverlay
        updateCutoutVisibility()
        aiSaveButton?.isEnabled = state.cutoutOverlay != null
        histogramView.histogram = state.histogram
        updateHistogramDescription(state.histogram)
        updateClippingVisibility()
        binding.loading.isVisible = state.loading || state.aiBusy
        // Nothing to compare before the first change.
        binding.toolbar.menu.findItem(R.id.action_compare)?.isEnabled = state.recipe.operations.isNotEmpty()
        if (showingOriginal && state.recipe.operations.isEmpty()) setShowingOriginal(false)
        binding.toolbar.menu.findItem(R.id.action_undo)?.isEnabled = state.canUndo
        binding.toolbar.menu.findItem(R.id.action_redo)?.isEnabled = state.canRedo
        binding.toolbar.menu.findItem(R.id.action_copy_image_settings)?.isVisible =
            state.recipe.operations.isNotEmpty()
        // Each preview render reports a missing look again: say it once per editor.
        if (state.unknownOperations && !unknownShown) { showToast(R.string.image_editor_unknown); unknownShown = true }
        if (state.savedRecipeUnreadable && !unreadableShown) {
            showToast(R.string.image_recipe_saved_unreadable); unreadableShown = true
        }
        if (tool == Tool.LOOKS && state.looks.isNotEmpty()) {
            selectedLutId = state.recipe.operations.filterIsInstance<LutOperation>().lastOrNull()?.lutId
            renderLookChoices(state.looks)
        }
        if (tool == Tool.LOCAL) {
            val local = currentLocal()
            val hasLocals = state.recipe.operations.any { it is LocalAdjustmentOperation }
            // Undo, redo or the Snackbar's undo can bring an area back or take one away while another stays selected:
            // the pins are rebuilt, or the restored area has no pin and a later delete hits the wrong one.
            val localTypes = state.recipe.operations.filterIsInstance<LocalAdjustmentOperation>().map { it.mask::class }
            if (localTypes != shownLocalTypes) {
                showLocalControls()
            } else if (local != null) {
                syncLocalOverlay(local)
                binding.ruler.value = currentValue(adjustment)
                updateValueText()
            } else if (hasLocals || selectedLocalIndex >= 0) {
                showLocalControls()
            }
        }
        if (tool == Tool.HEAL) syncHealOverlay()
        // Undo, redo and reset change the crop under the open frame: follow it, except while a corner is dragged.
        if (tool == Tool.CROP && !cropOverlay.isDragging) {
            val crop = current<CropOperation>()?.let { NormalizedCrop(it.left, it.top, it.right, it.bottom) }
                ?: NormalizedCrop(0f, 0f, 1f, 1f)
            if (cropOverlay.crop != crop) cropOverlay.crop = crop
        }
        // Undo, redo and reset change the recipe under a global ruler: follow it, or the next −/+ starts from the old
        // value. While dragging, the recipe already equals the ruler, so nothing moves.
        if (tool != Tool.LOCAL && tool != Tool.HEAL && binding.rulerRow.isVisible) {
            val value = currentValue(adjustment)
            if (kotlin.math.abs(binding.ruler.value - value) > binding.ruler.step / 2) {
                binding.ruler.value = value
                updateValueText()
            }
        }
        if (state.error) { showToast(R.string.image_editor_error); model.consumeMessages() }
        if (state.exportProgress != null) showExportProgress(state.exportProgress) else exportDialog?.dismiss().also { exportDialog = null }
        // One-time results: shown once, then cleared, or every later state change would show them again.
        state.exportedFile?.let { if (exportedDialog == null) showExported(it) }
    }

    private fun showExportProgress(progress: Float) {
        val bar = exportDialog?.findViewById<ProgressBar>(android.R.id.progress) ?: ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal).apply { id = android.R.id.progress; max = 100 }
        bar.progress = (progress * 100).toInt()
        if (exportDialog == null) exportDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(model.uiState.value.exportTitle)
            .setView(bar).setNegativeButton(R.string.image_editor_cancel) { _, _ -> model.cancelExport() }
            .setCancelable(false).show()
    }

    // Shown until it is closed: the result is cleared then, so a rotation brings the dialog back instead of losing it.
    private fun showExported(file: File) {
        exportedDialog = MaterialAlertDialogBuilder(requireContext()).setMessage(getString(R.string.image_editor_exported) + "\n" + file.parent)
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.image_editor_open) { _, _ ->
                val path = Paths.get(file.path)
                startActivity(Intent(Intent.ACTION_VIEW, path.fileProviderUri, requireContext(), ImageViewerActivity::class.java).also { ImageViewerActivity.putExtras(it, listOf(path), 0) })
            }.setOnDismissListener { exportedDialog = null; if (activity?.isChangingConfigurations != true) model.consumeMessages() }
            .show()
    }

    private var exportedDialog: Dialog? = null
    private var exportOptionsDialog: Dialog? = null
    private var shownLocalTypes: List<kotlin.reflect.KClass<*>> = emptyList()

    // A plain dialog outlives its window on rotation (WindowLeaked); the export result and progress stay and show
    // it again, "Save changes?" comes back from the saved state.
    override fun onDestroyView() {
        exportedDialog?.dismiss()
        exportOptionsDialog?.dismiss()
        exportOptionsDialog = null
        exportDialog?.dismiss()
        exportDialog = null
        leaveDialog?.dismiss()
        leaveDialog = null
        // A −/+ held while the view goes away never sees the finger lift: stop it and record its change.
        heldRepeat?.let { repeatHandler.removeCallbacks(it); heldRepeat = null; model.endChange() }
        super.onDestroyView()
    }
    private var unknownShown = false
    private var unreadableShown = false

    // The save outlives a rotation (view model scope): only the fragment that is still attached answers.

    private fun saveAndLeave() = model.save { failure ->
        val activity = activity ?: return@save
        if (!isAdded) return@save
        when (failure) {
            null -> { activity.setResult(android.app.Activity.RESULT_OK); activity.finish() }
            // The edit stays open (and in the draft): nothing is lost while the user decides.
            is java.nio.file.NoSuchFileException -> showToast(R.string.image_editor_source_missing)
            else -> showToast(R.string.image_editor_error)
        }
    }

    private fun updateCropBounds() {
        val preview = binding.preview
        val drawable = preview.drawable
        if (drawable == null || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) {
            cropOverlay.imageBounds = RectF()
            localOverlay.imageBounds = RectF()
            clippingOverlay.imageBounds = RectF()
            cutoutOverlay.imageBounds = RectF()
            return
        }
        cropOverlay.imageBounds = RectF(
            0f, 0f, drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat()
        ).also { bounds ->
            preview.imageMatrix.mapRect(bounds)
            bounds.offset(
                (preview.left + preview.paddingLeft).toFloat(),
                (preview.top + preview.paddingTop).toFloat()
            )
        }
        localOverlay.imageBounds = RectF(cropOverlay.imageBounds)
        clippingOverlay.imageBounds = RectF(cropOverlay.imageBounds)
        cutoutOverlay.imageBounds = RectF(cropOverlay.imageBounds)
    }

    private fun updateClippingVisibility() {
        clippingOverlay.isVisible = clippingVisible && !showingOriginal &&
            (tool == Tool.LIGHT || tool == Tool.CURVES) && model.uiState.value.preview != null
    }

    private fun updateHistogramDescription(histogram: Histogram?) {
        val descriptions = mutableListOf(getString(R.string.image_editor_histogram))
        histogram ?: run { histogramView.contentDescription = descriptions.single(); return }
        if (histogram.clippedHighlights >= CLIPPING_WARNING_FRACTION) descriptions += getString(
            R.string.image_editor_highlights_clipped, clippingPercent(histogram.clippedHighlights)
        )
        if (histogram.clippedShadows >= CLIPPING_WARNING_FRACTION) descriptions += getString(
            R.string.image_editor_shadows_clipped, clippingPercent(histogram.clippedShadows)
        )
        histogramView.contentDescription = descriptions.joinToString(". ")
    }

    private fun clippingPercent(fraction: Float): String =
        String.format(Locale.getDefault(), "%.1f", fraction * 100f) +
            if (Locale.getDefault().language == "de") "\u202F%" else "%"

    private var leaveDialog: Dialog? = null

    private fun leave() {
        if (!model.uiState.value.dirty) { requireActivity().finish(); return }
        leaveDialog = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.image_editor_leave_title)
            .setPositiveButton(R.string.save) { _, _ -> saveAndLeave() }
            .setNegativeButton(R.string.discard) { _, _ -> requireActivity().finish() }
            .setNeutralButton(R.string.image_editor_cancel, null).show()
    }

    private fun displayName(uri: Uri): String? {
        val cursor: Cursor = requireContext().contentResolver.query(uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null) ?: return null
        return cursor.use {
            if (!it.moveToFirst()) null else it.getString(0)
        }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val ARG_PATH = "path"
        private const val STATE_DRAFT = "draft_recipe"
        private const val STATE_LEAVE_DIALOG = "leave_dialog"
        private const val TAG = "ImageEditorFragment"
        private const val MAX_DRAFT_CHARS = 50_000
        private const val KEY_PANEL_BOTTOM = "image_editor_panel_bottom"
        private const val NO_LOOK_TAG = "no-look"
        private const val IMPORT_LOOK_TAG = "import-look"
        private const val SAVE_LOOK_TAG = "save-look"
        private const val SAVED_LOOK_TAG = "saved-look:"
        private const val MENU_RENAME_LOOK = 6
        private const val MENU_DELETE_LOOK = 7
        private const val MENU_LINEAR = 1
        private const val MENU_RADIAL = 2
        private const val MENU_BRUSH = 3
        private const val MENU_INVERT = 4
        private const val MENU_DELETE = 5
        private const val MENU_WHOLE = 8
        private const val MENU_LAYER_VISIBLE = 9
        private const val MENU_LAYER_UP = 10
        private const val MENU_LAYER_DOWN = 11
        fun newInstance(path: String) = ImageEditorFragment().apply { arguments = Bundle().apply { putString(ARG_PATH, path) } }
    }
}

private enum class Tool(val label: Int, val icon: Int) {
    CROP(R.string.image_editor_crop_tool, R.drawable.image_editor_crop_icon_24dp),
    LIGHT(R.string.image_editor_light, R.drawable.settings_video_brightness_icon_white_24dp),
    COLOR(R.string.image_editor_color, R.drawable.palette_icon_white_24dp),
    HEAL(R.string.image_editor_heal, R.drawable.image_editor_heal_icon_24dp),
    LOCAL(R.string.image_editor_local, R.drawable.image_editor_local_icon_24dp),
    CURVES(R.string.image_editor_curves, R.drawable.image_editor_curves_icon_24dp),
    HSL(R.string.image_editor_hsl, R.drawable.image_editor_hsl_icon_24dp),
    GRADING(R.string.image_editor_grading, R.drawable.image_editor_grading_icon_24dp),
    LOOKS(R.string.image_editor_looks, R.drawable.image_editor_looks_icon_24dp),
    EFFECTS(R.string.image_editor_effects, R.drawable.image_editor_effects_icon_24dp),
    DETAIL(R.string.image_editor_detail, R.drawable.image_editor_detail_icon_24dp),
    AI(R.string.image_editor_ai, R.drawable.image_editor_ai_icon_24dp)
}

private enum class AiMode(val label: Int) {
    TAP(R.string.image_editor_ai_tap),
    SUBJECT(R.string.image_editor_ai_subject),
    ERASE(R.string.image_editor_ai_erase),
    UPSCALE(R.string.image_editor_ai_upscale)
}

private enum class Adjustment(val label: Int, val minimum: Float, val maximum: Float, val step: Float, val neutral: Float) {
    EXPOSURE(R.string.image_editor_exposure, -2f, 2f, .01f, 0f), CONTRAST(R.string.image_editor_contrast, .5f, 1.5f, .01f, 1f),
    LEVELS(R.string.image_editor_levels, .5f, 2f, .01f, 1f), TEMPERATURE(R.string.image_editor_temperature, -1f, 1f, .01f, 0f),
    TINT(R.string.image_editor_tint, -1f, 1f, .01f, 0f), SATURATION(R.string.image_editor_saturation, -1f, 1f, .01f, 0f),
    VIBRANCE(R.string.image_editor_vibrance, -1f, 1f, .01f, 0f), STRAIGHTEN(R.string.image_editor_straighten, -45f, 45f, .1f, 0f),
    HUE(R.string.image_editor_hue, -180f, 180f, 1f, 0f), LIGHTNESS(R.string.image_editor_lightness, -1f, 1f, .01f, 0f),
    LUT_STRENGTH(R.string.image_editor_strength, 0f, 1f, .01f, 0f),
    HIGHLIGHTS(R.string.image_editor_highlights, -1f, 1f, .01f, 0f), SHADOWS(R.string.image_editor_shadows, -1f, 1f, .01f, 0f),
    WHITES(R.string.image_editor_whites, -1f, 1f, .01f, 0f), BLACKS(R.string.image_editor_blacks, -1f, 1f, .01f, 0f),
    VIGNETTE(R.string.image_editor_vignette, -1f, 1f, .01f, 0f), GRAIN(R.string.image_editor_grain, 0f, 1f, .01f, 0f),
    SHARPEN(R.string.image_editor_sharpen, 0f, 1f, .01f, 0f),
    VIGNETTE_MIDPOINT(R.string.image_editor_vignette_midpoint, 0f, 1f, .01f, .5f),
    VIGNETTE_FEATHER(R.string.image_editor_vignette_feather, 0f, 1f, .01f, .5f),
    GRAIN_SIZE(R.string.image_editor_grain_size, 1f, 4f, .1f, 1f),
    SHARPEN_RADIUS(R.string.image_editor_sharpen_radius, 1f, 3f, .1f, 1f),
    SHARPEN_MASKING(R.string.image_editor_sharpen_masking, 0f, 1f, .01f, 0f),
    NOISE_LUMINANCE(R.string.image_editor_noise_luminance, 0f, 1f, .01f, 0f),
    CLARITY(R.string.image_editor_clarity, -1f, 1f, .01f, 0f),
    TEXTURE(R.string.image_editor_texture, -1f, 1f, .01f, 0f),
    DEHAZE(R.string.image_editor_dehaze, -1f, 1f, .01f, 0f),
    NOISE_COLOR(R.string.image_editor_noise_color, 0f, 1f, .01f, 0f),
    GRADING_AMOUNT(R.string.image_editor_strength, 0f, 1f, .01f, 0f),
    GRADING_HUE(R.string.image_editor_hue, 0f, 360f, 1f, 0f),
    GRADING_BALANCE(R.string.image_editor_grading_balance, -1f, 1f, .01f, 0f),
    GRADING_BLEND(R.string.image_editor_grading_blend, 0f, 1f, .01f, .5f),
    BRUSH_SIZE(R.string.image_editor_brush_size, .01f, .5f, .01f, .15f),
    BRUSH_SOFTNESS(R.string.image_editor_softness, 0f, 1f, .01f, .5f),
    GRADIENT_FEATHER(R.string.image_editor_softness, 0f, 1f, .01f, .5f),
    OPACITY(R.string.image_editor_layer_opacity, 0f, 1f, .01f, 1f)
}

private val HSL_COLORS = IntArray(8) { index ->
    Color.HSVToColor(floatArrayOf(index * 45f, 0.8f, 1f))
}

/**
 * The desktop side panel (title, chips wrapped into lines, upright wheel) needs about 680 dp of window height. A
 * landscape phone (~410 dp) keeps the bottom panel's scrolling rows beside the picture.
 */
internal fun sidePanelHasRoom(screenHeightDp: Int): Boolean = screenHeightDp >= 680
