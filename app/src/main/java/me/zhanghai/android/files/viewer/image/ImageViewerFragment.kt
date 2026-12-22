/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.image

import android.app.Dialog
import android.content.Intent
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.ProgressBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.ImageViewerFragmentBinding
import me.zhanghai.android.files.editor.image.EditRecipe
import me.zhanghai.android.files.editor.image.EditRecipeClipboard
import me.zhanghai.android.files.editor.image.EditRecipeStore
import me.zhanghai.android.files.editor.image.ImageEditorActivity
import me.zhanghai.android.files.editor.image.ImageRecipeChanges
import me.zhanghai.android.files.editor.image.showImageExportDialog
import me.zhanghai.android.files.editor.image.showRecipePasteDialog
import me.zhanghai.android.files.file.isAppPrivatePath
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.RecipeBatchTarget
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.ui.DepthPageTransformer
import me.zhanghai.android.files.ui.setGlassAmount
import me.zhanghai.android.files.ui.setUpGlass
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.ParcelableListParceler
import me.zhanghai.android.files.util.ParcelableState
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.createSendImageIntent
import me.zhanghai.android.files.util.extraPathList
import me.zhanghai.android.files.util.finish
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.getStateOrNull
import me.zhanghai.android.files.util.mediumAnimTime
import me.zhanghai.android.files.util.putState
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.withChooser
import me.zhanghai.android.files.vault.VaultProvider
import me.zhanghai.android.files.viewer.trashFailedDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.WriteWith
import java.io.File
import java8.nio.file.Path
import java8.nio.file.Paths

class ImageViewerFragment : Fragment(), ConfirmDeleteDialogFragment.Listener {
    private val editImage = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && ::adapter.isInitialized) {
            adapter.notifyItemChanged(binding.viewPager.currentItem)
            loadCurrentRecipe()
            requireActivity().invalidateOptionsMenu()
        }
    }
    private val args by args<Args>()
    private val argsPaths by lazy { args.intent.extraPathList }
    private val pathsModel by viewModels<ImageViewerPathsViewModel>()
    private val editedShareModel by viewModels<EditedShareViewModel>()

    private lateinit var paths: MutableList<Path>

    /** Elapsed realtime when a vault image left the screen, or 0 while it is visible. */
    private var vaultStoppedAt = 0L

    /** True after the window was focused. A background recreate never sets this, so its onStop keeps [vaultStoppedAt]. */
    private var vaultInFront = false

    private val vaultFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
        if (hasFocus) markVaultInFront()
    }

    private lateinit var binding: ImageViewerFragmentBinding

    private var systemBarsVisible: Boolean? = null
    private var currentRecipe: EditRecipe? = null
    private var recipeLoadJob: Job? = null
    private var shareJob: Job? = null
    private var shareChoiceDialog: Dialog? = null
    private var shareOptionsDialog: Dialog? = null
    private var shareProgressDialog: Dialog? = null

    private lateinit var adapter: ImageViewerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        vaultStoppedAt = savedInstanceState?.getLong(STATE_VAULT_STOPPED_AT) ?: 0L
        // The model outlives a rotation. Its list wins over the state saved before the delete finished.
        // State is saved only after a delete, so a restore after process death often has none.
        pathsModel.ensure(restoredImageViewerPaths(savedInstanceState?.getStateOrNull<State>()?.paths, argsPaths))
        paths = pathsModel.paths.value.orEmpty().toMutableList()

        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        ImageViewerFragmentBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        if (paths.isEmpty()) {
            // TODO: Show a toast.
            finish()
            return
        }

        val activity = activity as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        // The immersive viewer is dark even when the device uses the light theme.
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            // Stable insets keep the toolbar still while transient system bars appear and disappear.
            val bars = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.appBarLayout.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            val margin = resources.getDimensionPixelSize(R.dimen.image_viewer_bar_margin)
            binding.bottomBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = margin + bars.left
                rightMargin = margin + bars.right
                bottomMargin = margin + bars.bottom
            }
            // The status bar alone: on API 24-29 systemBars() includes the caption bar, which never counts as visible.
            val visible = insets.isVisible(WindowInsetsCompat.Type.statusBars())
            if (systemBarsVisible != visible) {
                systemBarsVisible = visible
                binding.appBarLayout.animate()
                    .alpha(if (visible) 1f else 0f)
                    .translationY(if (visible) 0f else -binding.appBarLayout.bottom.toFloat())
                    .setDuration(mediumAnimTime.toLong())
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
                binding.bottomBar.animate()
                    .alpha(if (visible) 1f else 0f)
                    .translationY(if (visible) 0f else (binding.root.height - binding.bottomBar.top).toFloat())
                    .setDuration(mediumAnimTime.toLong())
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        insetsController.show(WindowInsetsCompat.Type.systemBars())
        setUpGlassBars()
        adapter = ImageViewerAdapter(
            viewLifecycleOwner,
            listener = {
                if (systemBarsVisible == false) {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                } else {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
            },
            gainmapListener = { path, hasGainmap ->
                if (paths.getOrNull(binding.viewPager.currentItem) == path) {
                    setDisplayedImageHasGainmap(hasGainmap)
                }
            }
        ).apply {
            replace(paths)
        }
        // The "Edited" chip sits just above the glass bar, wherever the bar ends up (3-button navigation, a taskbar).
        binding.bottomBar.addOnLayoutChangeListener { bar, _, _, _, _, _, _, _, _ ->
            val margin = binding.root.height - bar.top + resources.getDimensionPixelSize(R.dimen.image_viewer_bar_margin) / 2
            if (bar.top <= 0 || margin == adapter.editedChipBottomMargin) return@addOnLayoutChangeListener
            adapter.editedChipBottomMargin = margin
            (binding.viewPager.getChildAt(0) as? ViewGroup)?.children?.forEach { page ->
                page.findViewById<View>(R.id.editedChip)?.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = margin }
            }
        }
        binding.viewPager.apply {
            // 1 is the default for the old androidx.viewpager.widget.ViewPager.
            offscreenPageLimit = 1
            adapter = this@ImageViewerFragment.adapter
            // ViewPager saves its position and will restore it later.
            setCurrentItem(args.position, false)
            setPageTransformer(DepthPageTransformer)
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    updateTitle()
                    updateBottomBar()
                    setDisplayedImageHasGainmap(this@ImageViewerFragment.adapter.hasGainmap(paths[position]))
                    loadCurrentRecipe()
                }
            })
        }
        loadCurrentRecipe()
        viewLifecycleOwner.lifecycleScope.launch {
            pathsModel.paths.filterNotNull().collect { updated ->
                if (updated == paths) return@collect
                onPathsChanged(updated)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            pathsModel.deleteError.collect { error ->
                if (error.trashMove) {
                    trashFailedDialog(requireContext(), error.path, error.message) {
                        pathsModel.delete(error.path, true)
                    }.show()
                } else {
                    showToast(error.message)
                }
            }
        }
        // Started only: the share sheet opens when the viewer is in front, also after a rotation during the render.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                editedShareModel.state.collect(::onEditedShareState)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ImageRecipeChanges.updates.collect {
                if (::adapter.isInitialized) {
                    adapter.notifyItemChanged(binding.viewPager.currentItem)
                    loadCurrentRecipe()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()

        // Do not clear the leave time here. A recreate in the background also runs onStart, and
        // clearing it would let the following onStop start the two minutes over.
        if (!::paths.isInitialized || paths.none { VaultProvider.isVault(it) }) {
            vaultStoppedAt = 0L
            return
        }
        val timeout = vaultViewerTimeoutMillis(BuildConfig.DEBUG, debugVaultTimeoutOverride())
        if (vaultViewerTimedOut(vaultStoppedAt, SystemClock.elapsedRealtime(), timeout)) {
            vaultStoppedAt = 0L
            finish()
        }
    }

    override fun onResume() {
        super.onResume()

        if (!::binding.isInitialized) return
        val observer = binding.root.viewTreeObserver
        observer.removeOnWindowFocusChangeListener(vaultFocusListener)
        observer.addOnWindowFocusChangeListener(vaultFocusListener)
        if (binding.root.hasWindowFocus()) markVaultInFront()
    }

    override fun onPause() {
        if (::binding.isInitialized) {
            val observer = binding.root.viewTreeObserver
            if (observer.isAlive) observer.removeOnWindowFocusChangeListener(vaultFocusListener)
        }
        super.onPause()
    }

    override fun onStop() {
        super.onStop()

        val host = activity ?: return
        // A rotation must not count as leaving. A debug timeout of 0 would otherwise close on rotate.
        vaultStoppedAt = vaultLeaveOnStop(
            isVault = ::paths.isInitialized && paths.any { VaultProvider.isVault(it) },
            finishing = host.isFinishing,
            changingConfigurations = host.isChangingConfigurations,
            inFront = vaultInFront,
            stoppedAt = vaultStoppedAt,
            now = SystemClock.elapsedRealtime()
        )
        vaultInFront = false
    }

    private fun markVaultInFront() {
        if (activity?.isFinishing == true) return
        vaultInFront = true
        vaultStoppedAt = 0L
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)

        if (paths.isEmpty()) {
            // We did finish the activity in onActivityCreated(), however we will still be called
            // here before the activity is actually finished.
            return
        }

        updateTitle()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putLong(STATE_VAULT_STOPPED_AT, vaultStoppedAt)
        // The intent already carries the opened list. A second copy of a long list overflows the
        // binder transaction. Keep a copy only after a delete changed it.
        if (::paths.isInitialized && shouldKeepImageViewerState(argsPaths, paths)) {
            outState.putState(State(paths))
        }
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)

        // A Tresor image is not deleted or shared from here: restoring it is the way out of the vault.
        if (argsPaths.none { VaultProvider.isVault(it) }) {
            inflater.inflate(R.menu.image_viewer, menu)
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)
        menu.findItem(R.id.action_edit_image)?.isVisible = ::paths.isInitialized && paths.isNotEmpty()
            && currentPath.isLinuxPath && !currentPath.isArchivePath
        menu.findItem(R.id.action_copy_image_settings)?.isVisible = currentRecipe != null
        menu.findItem(R.id.action_paste_image_settings)?.isVisible =
            ::paths.isInitialized && paths.isNotEmpty() && currentPath.isLinuxPath &&
                !currentPath.isArchivePath && EditRecipeClipboard.load() != null
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_edit_image -> {
                editImage.launch(ImageEditorActivity.createIntent(requireContext(), currentPath))
                true
            }
            R.id.action_copy_image_settings -> {
                currentRecipe?.let { recipe ->
                    showToast(
                        if (EditRecipeClipboard.copy(recipe)) {
                            R.string.image_recipe_copied
                        } else {
                            R.string.image_recipe_copy_error
                        }
                    )
                }
                true
            }
            R.id.action_paste_image_settings -> {
                EditRecipeClipboard.load()?.let { recipe ->
                    showRecipePasteDialog(
                        listOf(RecipeBatchTarget(currentPath.fileName.toString(), currentPath.toFile())),
                        recipe,
                        showExportChoice = false
                    )
                }
                true
            }
            R.id.action_delete -> {
                confirmDelete()
                true
            }
            R.id.action_share -> {
                share()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    private fun confirmDelete() {
        ConfirmDeleteDialogFragment.show(currentPath, this)
    }

    override fun delete(path: Path, permanently: Boolean) {
        // A network file deleted on the main thread throws NetworkOnMainThreadException, which is
        // not an IOException, and the viewer died. The model deletes off the main thread and keeps
        // the list across a rotation that would cancel this view.
        pathsModel.delete(path, permanently)
    }

    private fun onPathsChanged(updated: List<Path>) {
        paths = updated.toMutableList()
        if (!::adapter.isInitialized || view == null) return
        if (paths.isEmpty()) {
            finish()
            return
        }
        adapter.replace(paths)
        // ViewPager only asynchronously sets current item to 0, which isn't a desirable behavior
        // for us and will make updateTitle() crash for index out of bounds.
        if (binding.viewPager.currentItem > paths.lastIndex) {
            binding.viewPager.currentItem = paths.lastIndex
        }
        updateTitle()
        updateBottomBar()
        loadCurrentRecipe()
        setDisplayedImageHasGainmap(adapter.hasGainmap(currentPath))
        // Work around blank screen due to ViewPager2.PageTransformer not being called (and thus the
        // next item keeps its 0 alpha) when we have offscreenPageLimit = 1.
        binding.viewPager.doOnPreDraw { binding.viewPager.requestTransform() }
    }

    /** Both bars are glass over the picture; the bottom bar carries the actions the overflow also offers. */
    private fun setUpGlassBars() {
        val barColor = requireContext().getColorByAttr(com.google.android.material.R.attr.colorSurface)
        val activity = requireActivity()
        binding.appBarLayout.setUpGlass(binding.blurTarget, barColor, activity)
        binding.appBarLayout.setGlassAmount(barColor, 1f)
        binding.bottomBar.setUpGlass(binding.blurTarget, barColor, activity)
        binding.bottomBar.setGlassAmount(barColor, 1f)
        val radius = resources.getDimension(R.dimen.image_viewer_bar_corner)
        binding.bottomBar.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        binding.bottomBar.clipToOutline = true
        // A hairline keeps the pill legible over dark picture areas.
        binding.bottomBar.foreground = GradientDrawable().apply {
            cornerRadius = radius
            setStroke(resources.getDimensionPixelSize(R.dimen.image_viewer_bar_stroke), ColorUtils.setAlphaComponent(
                requireContext().getColorByAttr(com.google.android.material.R.attr.colorOutlineVariant), 0x66
            ))
        }
        binding.editButton.setOnClickListener {
            editImage.launch(ImageEditorActivity.createIntent(requireContext(), currentPath))
        }
        binding.shareButton.setOnClickListener { share() }
        binding.deleteButton.setOnClickListener { confirmDelete() }
        updateBottomBar()
    }

    private fun updateBottomBar() {
        if (!::paths.isInitialized || paths.isEmpty() || view == null) return
        // A Tresor image is not deleted or shared from here, see onCreateOptionsMenu.
        val inVault = argsPaths.any { VaultProvider.isVault(it) }
        binding.shareButton.isVisible = !inVault
        binding.deleteButton.isVisible = !inVault
        binding.editButton.isVisible = currentPath.isLinuxPath && !currentPath.isArchivePath
        binding.bottomBar.isVisible = binding.shareButton.isVisible || binding.editButton.isVisible
    }

    private fun updateTitle() {
        val path = currentPath
        requireActivity().title = path.fileName.toString()
        val size = paths.size
        binding.toolbar.subtitle = if (size > 1) {
            getString(
                R.string.image_viewer_subtitle_format, binding.viewPager.currentItem + 1, size
            )
        } else {
            null
        }
    }

    private fun loadCurrentRecipe() {
        if (!::paths.isInitialized || paths.isEmpty() || view == null) return
        val path = currentPath
        currentRecipe = null
        requireActivity().invalidateOptionsMenu()
        recipeLoadJob?.cancel()
        if (!path.isLinuxPath || path.isArchivePath) return
        val context = requireContext()
        recipeLoadJob = viewLifecycleOwner.lifecycleScope.launch {
            val recipe = try {
                withContext(Dispatchers.IO) {
                    loadRecipe(context, path)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(e.message ?: getString(R.string.image_editor_error))
                null
            }
            if (path == currentPath) {
                currentRecipe = recipe
                requireActivity().invalidateOptionsMenu()
            }
        }
    }

    private fun loadRecipe(context: android.content.Context, path: Path): EditRecipe? =
        EditRecipeStore(File(context.noBackupFilesDir, "image-edit-recipes").toPath())
            .load(path.toFile().toPath())?.recipe?.takeIf { it.operations.isNotEmpty() }

    private fun share() {
        val path = currentPath
        if (path.isArchivePath) {
            FileJobService.share(listOf(path), listOf(MimeType.IMAGE_ANY), requireContext())
            return
        }
        if (!path.isLinuxPath) {
            shareOriginal(path)
            return
        }
        // Read again, not the recipe of the page: a paste from the overflow saves without telling this fragment.
        val context = requireContext()
        shareJob?.cancel()
        shareJob = viewLifecycleOwner.lifecycleScope.launch {
            val recipe = withContext(Dispatchers.IO) { runCatching { loadRecipe(context, path) }.getOrNull() }
            if (shareAsksForVersion(recipe)) showShareChoice(path, recipe!!) else shareOriginal(path)
        }
    }

    private fun shareOriginal(path: Path) {
        val intent = path.fileProviderUri.createSendImageIntent().withChooser()
        startActivitySafe(intent)
    }

    /** The viewer shows the edit, so the edited version comes first and is preselected. */
    private fun showShareChoice(path: Path, recipe: EditRecipe) {
        var edited = true
        shareChoiceDialog?.dismiss()
        shareChoiceDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.image_viewer_share_which)
            .setSingleChoiceItems(
                arrayOf(getString(R.string.image_editor_edited), getString(R.string.image_editor_original)), 0
            ) { _, which -> edited = which == 0 }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.share) { _, _ ->
                // Rendering reads the file directly, past the provider's checks: never for Ordo's own private files.
                if (edited && !requireContext().isAppPrivatePath(path)) {
                    // The same choices as "Export a copy".
                    shareOptionsDialog = showImageExportDialog(requireContext(), R.string.share) { options ->
                        editedShareModel.render(path.toFile(), recipe, options)
                    }
                } else shareOriginal(path)
            }
            .setOnDismissListener { shareChoiceDialog = null }
            .show()
    }

    private fun onEditedShareState(state: EditedShareViewModel.State?) {
        if (state !is EditedShareViewModel.State.Rendering) {
            shareProgressDialog?.dismiss()
            shareProgressDialog = null
        }
        when (state) {
            is EditedShareViewModel.State.Rendering -> showShareProgress(state.progress)
            is EditedShareViewModel.State.Ready -> {
                editedShareModel.consume()
                startActivitySafe(
                    Paths.get(state.file.path).fileProviderUri.createSendImageIntent().withChooser()
                )
            }
            EditedShareViewModel.State.Failed -> {
                editedShareModel.consume()
                showToast(R.string.image_viewer_share_edited_error)
            }
            null -> {}
        }
    }

    private fun showShareProgress(progress: Float) {
        val bar = shareProgressDialog?.findViewById<ProgressBar>(android.R.id.progress)
            ?: ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal)
                .apply { id = android.R.id.progress; max = 100 }
        bar.progress = (progress * 100).toInt()
        if (shareProgressDialog == null) shareProgressDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.image_viewer_share_preparing)
            .setView(bar)
            .setNegativeButton(R.string.image_editor_cancel) { _, _ -> editedShareModel.cancel() }
            .setCancelable(false)
            .show()
    }

    // A plain dialog outlives its window on rotation (WindowLeaked); a running render shows its progress again.
    override fun onDestroyView() {
        shareChoiceDialog?.dismiss()
        shareOptionsDialog?.dismiss()
        shareProgressDialog?.dismiss()
        shareProgressDialog = null
        super.onDestroyView()
    }

    private val currentPath: Path
        get() = paths[binding.viewPager.currentItem]

    private fun setDisplayedImageHasGainmap(hasGainmap: Boolean) {
        (activity as? ImageViewerActivity)?.setDisplayedImageHasGainmap(hasGainmap)
    }

    @Parcelize
    class Args(val intent: Intent, val position: Int) : ParcelableArgs

    @Parcelize
    private class State(val paths: @WriteWith<ParcelableListParceler> List<Path>) : ParcelableState
}

/** True when the open list is no longer the one the intent carried, so the saved state must keep it. */
internal fun shouldKeepImageViewerState(openedPaths: List<*>, currentPaths: List<*>): Boolean =
    currentPaths != openedPaths

/** The list saved after a delete, else the one the intent carried: state is saved only after a delete. */
internal fun <T> restoredImageViewerPaths(saved: List<T>?, opened: List<T>): List<T> = saved ?: opened
