/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.os.Environment
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.google.android.material.tabs.TabLayout
import com.google.android.material.button.MaterialButton
import java.io.File
import java.net.URI
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.fastscroll.PopupTextProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.coil.RecipeThumbnailTransformation
import me.zhanghai.android.files.coil.recipeThumbnailCacheKey
import me.zhanghai.android.files.databinding.GalleryAlbumItemBinding
import me.zhanghai.android.files.databinding.GalleryFragmentBinding
import me.zhanghai.android.files.databinding.GalleryHeaderItemBinding
import me.zhanghai.android.files.databinding.GalleryImageItemBinding
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.filelist.ShowRequestAllFilesAccessRationaleDialogFragment
import me.zhanghai.android.files.filelist.ShowRequestStoragePermissionRationaleDialogFragment
import me.zhanghai.android.files.home.HomeCategory
import me.zhanghai.android.files.ui.ScrollingViewOnApplyWindowInsetsListener
import me.zhanghai.android.files.ui.ThemedFastScroller
import me.zhanghai.android.files.ui.FixQueryChangeSearchView
import me.zhanghai.android.files.ui.applyPillColors
import me.zhanghai.android.files.util.createManageAppAllFilesAccessPermissionIntent
import me.zhanghai.android.files.util.supportsExternalStorageManager
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.editor.image.EditRecipeClipboard
import me.zhanghai.android.files.editor.image.ImageRecipeChanges
import me.zhanghai.android.files.editor.image.showRecipePasteDialog
import me.zhanghai.android.files.filejob.RecipeBatchTarget

class GalleryFragment : Fragment(), ShowRequestAllFilesAccessRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionRationaleDialogFragment.Listener {
    private val viewModel by activityViewModels<GalleryViewModel>()
    private var _binding: GalleryFragmentBinding? = null
    private val binding get() = _binding!!
    private val selectedImages = linkedMapOf<String, GalleryImage>()
    private var dragSelecting = false
    private val selectionBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = clearSelection()
    }
    private val adapter = GalleryAdapter(::onImageClick, ::onImageLongClick)
    private val albumAdapter = GalleryAlbumAdapter(::openAlbum)
    private lateinit var layoutManager: GridLayoutManager
    private var hasAccess = false
    private var latestState = GalleryState()
    private var displayedItemCount = 0
    private val albumKey: GalleryAlbumKey? by lazy {
        if (arguments?.getBoolean(ARG_IS_ALBUM) != true) null else GalleryAlbumKey(
            arguments?.getString(ARG_BUCKET_ID).orEmpty(),
            arguments?.getString(ARG_RELATIVE_PATH).orEmpty(),
            arguments?.getString(ARG_VOLUME_NAME).orEmpty()
        )
    }

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updatePermissionAndReload() }
    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { updatePermissionAndReload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = GalleryFragmentBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        activity.title = arguments?.getString(ARG_ALBUM_NAME) ?: getString(R.string.home_category_images)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, selectionBackCallback)

        binding.tabs.isVisible = albumKey == null
        if (albumKey == null) {
            binding.tabs.addTab(binding.tabs.newTab().setText(R.string.gallery_timeline))
            binding.tabs.addTab(binding.tabs.newTab().setText(R.string.gallery_albums))
            binding.tabs.applyPillColors()
            binding.tabs.getTabAt(viewModel.tabPosition)?.select()
            binding.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    viewModel.tabPosition = tab.position
                    render(latestState, scrollToTop = true)
                }

                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = binding.recyclerView.scrollToPosition(0)
            })
        }

        layoutManager = GridLayoutManager(activity, galleryColumns(resources.configuration.screenWidthDp)).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (binding.recyclerView.adapter === adapter && adapter.isHeader(position)) spanCount else 1
            }
        }
        binding.recyclerView.layoutManager = layoutManager
        // The timeline fills a moment after the view (grouped off the main thread): keep the scroll position until then.
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        binding.recyclerView.adapter = adapter
        setupSelectionBar()
        var lastZoomAt = 0L
        val zoomDetector = ScaleGestureDetector(activity, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastZoomAt < 90) return true
                val current = layoutManager.spanCount
                val next = when {
                    detector.scaleFactor > 1.08f -> (current - 1).coerceAtLeast(2)
                    detector.scaleFactor < 0.92f -> (current + 1).coerceAtMost(8)
                    else -> current
                }
                if (next != current) {
                    layoutManager.spanCount = next
                    lastZoomAt = now
                }
                return true
            }
        })
        binding.recyclerView.setOnTouchListener { _, event -> zoomDetector.onTouchEvent(event); false }
        binding.recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean =
                dragSelecting && event.actionMasked in setOf(MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)

            override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val child = rv.findChildViewUnder(event.x, event.y) ?: return
                        val position = rv.getChildAdapterPosition(child)
                        val image = adapter.imageAt(position) ?: return
                        if (image.uri !in selectedImages) {
                            selectedImages[image.uri] = image
                            adapter.selectedUris = selectedImages.keys
                            updateSelectionBar()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragSelecting = false
                }
            }
        })
        val fastScroller = ThemedFastScroller.create(binding.recyclerView)
        binding.recyclerView.setOnApplyWindowInsetsListener(
            ScrollingViewOnApplyWindowInsetsListener(binding.recyclerView, fastScroller, true)
        )
        binding.recyclerView.doOnLayout { recyclerView ->
            val widthDp = (recyclerView.width / recyclerView.resources.displayMetrics.density).toInt()
            val columns = if (binding.recyclerView.adapter === adapter) {
                galleryColumns(widthDp)
            } else {
                albumColumns(widthDp)
            }
            if (columns != layoutManager.spanCount) layoutManager.spanCount = columns
        }
        binding.swipeRefreshLayout.setOnRefreshListener { viewModel.reload() }
        binding.permissionButton.setOnClickListener { requestStorageAccess() }
        viewModel.state.observe(viewLifecycleOwner) { state ->
            latestState = state
            render(state)
            binding.swipeRefreshLayout.isRefreshing = state.isLoading && hasAccess
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ImageRecipeChanges.updates.collect { viewModel.reload() }
        }
        updatePermission()
    }

    override fun onStart() {
        super.onStart()
        updatePermission()
        viewModel.watchChanges(hasAccess)
        if (hasAccess && viewModel.state.value?.isLoading == false) viewModel.reload()
    }

    override fun onStop() {
        viewModel.watchChanges(false)
        super.onStop()
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.gallery, menu)
        val item = menu.findItem(R.id.action_search)
        val searchView = item.actionView as FixQueryChangeSearchView
        searchView.queryHint = getString(R.string.gallery_search_hint)
        searchView.maxWidth = Int.MAX_VALUE
        item.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean = true

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                viewModel.query = ""
                render(latestState)
                return true
            }
        })
        if (viewModel.query.isNotEmpty()) {
            item.expandActionView()
            searchView.setQuery(viewModel.query, false)
            searchView.clearFocus()
        }
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                searchView.clearFocus()
                return true
            }

            override fun onQueryTextChange(query: String): Boolean {
                if (!searchView.shouldIgnoreQueryChange && query != viewModel.query) {
                    viewModel.query = query
                    render(latestState, scrollToTop = true)
                }
                return true
            }
        })
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> {
            if (selectedImages.isNotEmpty()) {
                clearSelection()
            } else if (albumKey != null) {
                parentFragmentManager.popBackStack()
            } else {
                requireActivity().finish()
            }
            true
        }
        R.id.action_show_as_list -> {
            startActivity(FileListActivity.createCategoryIntent(HomeCategory.IMAGES))
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun updatePermission() {
        hasAccess = hasStorageAccess()
        viewModel.state.value?.let { render(it) }
    }

    private fun updatePermissionAndReload() {
        val hadAccess = hasAccess
        updatePermission()
        if (hasAccess) {
            if (!hadAccess) viewModel.reload()
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                viewModel.watchChanges(true)
            }
        }
    }

    private fun updateEmptyState(state: GalleryState) {
        val showPermission = !hasAccess
        val showEmpty = !state.isLoading && displayedItemCount == 0
        binding.recyclerView.isVisible = hasAccess
        binding.emptyView.isVisible = showPermission || showEmpty || state.error
        binding.permissionButton.isVisible = showPermission
        binding.emptyText.setText(
            when {
                showPermission -> R.string.gallery_permission_message
                state.error -> R.string.gallery_load_error
                viewModel.query.isNotBlank() -> R.string.gallery_no_results
                else -> R.string.gallery_empty
            }
        )
    }

    private fun hasStorageAccess(): Boolean =
        if (Environment::class.supportsExternalStorageManager()) Environment.isExternalStorageManager()
        else requireContext().checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestStorageAccess() {
        if (Environment::class.supportsExternalStorageManager()) {
            ShowRequestAllFilesAccessRationaleDialogFragment.show(this)
        } else {
            ShowRequestStoragePermissionRationaleDialogFragment.show(this)
        }
    }

    override fun onShowRequestAllFilesAccessRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            allFilesAccessLauncher.launch(
                Environment::class.createManageAppAllFilesAccessPermissionIntent(requireContext().packageName)
            )
        }
    }

    override fun onShowRequestStoragePermissionRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            storagePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    private fun openImage(image: GalleryImage) {
        val images = adapter.timeline
        var position = images.indexOf(image)
        if (position < 0) return
        var window = images
        if (window.size > IMAGE_VIEWER_PATH_LIMIT) {
            val start = (position - IMAGE_VIEWER_PATH_LIMIT / 2)
                .coerceIn(0, window.size - IMAGE_VIEWER_PATH_LIMIT)
            window = window.subList(start, start + IMAGE_VIEWER_PATH_LIMIT)
            position -= start
        }
        val uri = Uri.parse(image.uri)
        val intent = Intent(Intent.ACTION_VIEW, uri, requireContext(), ImageViewerActivity::class.java)
            .setDataAndType(uri, image.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ImageViewerActivity.putExtras(
            intent,
            window.map { image -> image.filePath?.let { Paths.get(it) } ?: Paths.get(URI.create(image.uri)) },
            position
        )
        startActivity(intent)
    }

    private fun onImageClick(image: GalleryImage) {
        if (selectedImages.isEmpty()) openImage(image) else toggleImageSelected(image)
    }

    private fun onImageLongClick(image: GalleryImage): Boolean {
        dragSelecting = true
        toggleImageSelected(image)
        return true
    }

    private fun toggleImageSelected(image: GalleryImage) {
        if (selectedImages.remove(image.uri) == null) selectedImages[image.uri] = image
        adapter.selectedUris = selectedImages.keys
        updateSelectionBar()
    }

    private fun setupSelectionBar() {
        val bar = binding.root.findViewById<View>(R.id.selectionBar)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateGalleryBottomPadding() }
        bar.findViewById<MaterialButton>(R.id.selectionMoveButton).isVisible = false
        bar.findViewById<MaterialButton>(R.id.selectionShareButton).isVisible = false
        bar.findViewById<MaterialButton>(R.id.selectionDeleteButton).isVisible = false
        bar.findViewById<MaterialButton>(R.id.selectionBlipButton).isVisible = false
        bar.findViewById<MaterialButton>(R.id.selectionCopyButton).apply {
            setText(R.string.image_recipe_paste)
            setIconResource(R.drawable.edit_icon)
            setOnClickListener { pasteToSelection() }
        }
        bar.findViewById<MaterialButton>(R.id.selectionMoreButton).apply {
            setText(android.R.string.cancel)
            setIconResource(R.drawable.close_icon_white_24dp)
            setOnClickListener { clearSelection() }
        }
    }

    private fun updateSelectionBar() {
        val bar = binding.root.findViewById<View>(R.id.selectionBar)
        val selected = selectedImages.isNotEmpty()
        selectionBackCallback.isEnabled = selected
        bar.isVisible = selected
        updateGalleryBottomPadding()
        val pasteButton = bar.findViewById<MaterialButton>(R.id.selectionCopyButton)
        pasteButton.isVisible = selected && EditRecipeClipboard.load() != null
        requireActivity().title = if (selected) {
            getString(R.string.file_list_select_title_format, selectedImages.size)
        } else {
            arguments?.getString(ARG_ALBUM_NAME) ?: getString(R.string.home_category_images)
        }
    }

    private fun updateGalleryBottomPadding() {
        val bar = binding.root.findViewById<View>(R.id.selectionBar)
        val basePadding = resources.getDimensionPixelSize(R.dimen.list_vertical_padding)
        binding.recyclerView.updatePadding(bottom = basePadding + if (bar.isVisible) bar.height else 0)
    }

    private fun pasteToSelection() {
        val recipe = EditRecipeClipboard.load() ?: return
        val targets = selectedImages.values.map { image ->
            RecipeBatchTarget(image.name, image.filePath?.let { File(it) })
        }
        showRecipePasteDialog(targets, recipe, showExportChoice = true, onStarted = ::clearSelection)
    }

    private fun clearSelection() {
        selectedImages.clear()
        adapter.selectedUris = emptySet()
        updateSelectionBar()
    }

    private var renderJob: Job? = null

    private fun openAlbum(album: GalleryAlbum) {
        viewModel.query = ""
        parentFragmentManager.commit {
            replace(android.R.id.content, newAlbumFragment(album))
            addToBackStack(null)
        }
    }

    private fun render(state: GalleryState, scrollToTop: Boolean = false) {
        if (_binding == null) return
        val query = viewModel.query
        val showTimeline = albumKey != null || query.isNotBlank() || viewModel.tabPosition == TAB_TIMELINE
        renderJob?.cancel()
        if (!showTimeline) {
            albumAdapter.albums = state.albums
            if (binding.recyclerView.adapter !== albumAdapter) binding.recyclerView.adapter = albumAdapter
            displayedItemCount = state.albums.size
            finishRender(state, showTimeline, scrollToTop)
            return
        }
        // Filtering and grouping tens of thousands of photos per keystroke would stutter on the main thread.
        renderJob = viewLifecycleOwner.lifecycleScope.launch {
            val (sections, count) = withContext(Dispatchers.Default) {
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val baseImages = albumKey?.let { key -> state.images.filter { it.albumKey == key } } ?: state.images
                val filtered = filterGalleryImages(baseImages, query, today, zone)
                groupGalleryImages(filtered, today, zone) to filtered.size
            }
            if (_binding == null) return@launch
            adapter.sections = sections
            adapter.selectedUris = selectedImages.keys
            if (binding.recyclerView.adapter !== adapter) binding.recyclerView.adapter = adapter
            displayedItemCount = count
            finishRender(state, showTimeline, scrollToTop)
        }
    }

    private fun finishRender(state: GalleryState, showTimeline: Boolean, scrollToTop: Boolean) {
        val widthDp = (binding.recyclerView.width / resources.displayMetrics.density).toInt()
            .takeIf { it > 0 } ?: resources.configuration.screenWidthDp
        layoutManager.spanCount = if (showTimeline) galleryColumns(widthDp) else albumColumns(widthDp)
        updateEmptyState(state)
        if (scrollToTop && displayedItemCount > 0) binding.recyclerView.scrollToPosition(0)
    }

    override fun onDestroyView() {
        dragSelecting = false
        selectedImages.clear()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val IMAGE_VIEWER_PATH_LIMIT = 200
        private const val TAB_TIMELINE = 0
        private const val ARG_IS_ALBUM = "isAlbum"
        private const val ARG_BUCKET_ID = "bucketId"
        private const val ARG_RELATIVE_PATH = "relativePath"
        private const val ARG_VOLUME_NAME = "volumeName"
        private const val ARG_ALBUM_NAME = "albumName"

        private fun newAlbumFragment(album: GalleryAlbum) = GalleryFragment().apply {
            arguments = Bundle().apply {
                putBoolean(ARG_IS_ALBUM, true)
                putString(ARG_BUCKET_ID, album.key.bucketId)
                putString(ARG_RELATIVE_PATH, album.key.relativePath)
                putString(ARG_VOLUME_NAME, album.key.volumeName)
                putString(ARG_ALBUM_NAME, album.name)
            }
        }
    }
}

internal fun galleryColumns(widthDp: Int): Int = (widthDp / 112).coerceIn(3, 12)
internal fun albumColumns(widthDp: Int): Int = (widthDp / 160).coerceIn(2, 8)

private val GalleryImage.albumKey: GalleryAlbumKey
    get() = GalleryAlbumKey(bucketId, relativePath, volumeName)

private sealed class GalleryRow {
    abstract val monthText: String
    data class Header(val title: String, override val monthText: String) : GalleryRow()
    data class Image(
        val image: GalleryImage,
        val sectionTitle: String,
        override val monthText: String
    ) : GalleryRow()
}

private class GalleryAdapter(
    private val onClick: (GalleryImage) -> Unit,
    private val onLongClick: (GalleryImage) -> Boolean
) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>(), PopupTextProvider {
    var selectedUris: Set<String> = emptySet()
        set(value) {
            field = value.toSet()
            notifyDataSetChanged()
        }
    var sections: List<GallerySection> = emptyList()
        set(value) {
            field = value
            rows = value.flatMap { section ->
                val title = sectionTitle(section)
                val month = section.month.format(monthFormatter)
                listOf(GalleryRow.Header(title, month)) +
                    section.images.map { GalleryRow.Image(it, title, month) }
            }
            timeline = value.flatMap { it.images }
            notifyDataSetChanged()
        }
    var timeline: List<GalleryImage> = emptyList()
        private set
    private var rows: List<GalleryRow> = emptyList()
    private val locale = application.resources.configuration.locales[0]
    // The locale's own order and punctuation ("Donnerstag, 10. Dezember", "Thursday, December 10").
    private val dayFormatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
    private val monthFormatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLyyyy"), locale)

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = when (val row = rows[position]) {
        is GalleryRow.Header -> -row.title.hashCode().toLong() - 1
        is GalleryRow.Image -> row.image.uri.hashCode().toLong()
    }

    override fun getItemViewType(position: Int): Int = if (isHeader(position)) HEADER else IMAGE
    fun isHeader(position: Int): Boolean = rows.getOrNull(position) is GalleryRow.Header
    override fun getItemCount(): Int = rows.size
    fun imageAt(position: Int): GalleryImage? = (rows.getOrNull(position) as? GalleryRow.Image)?.image

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == HEADER) {
            HeaderHolder(GalleryHeaderItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        } else {
            ImageHolder(GalleryImageItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is GalleryRow.Header -> (holder as HeaderHolder).bind(row)
            is GalleryRow.Image -> (holder as ImageHolder).bind(row, row.image.uri in selectedUris)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is ImageHolder) holder.binding.imageView.dispose()
    }

    override fun getPopupText(view: View, position: Int): CharSequence =
        rows.getOrNull(position)?.monthText.orEmpty()

    private fun sectionTitle(section: GallerySection): String = when (val key = section.key) {
        GallerySectionKey.Today -> sectionTitleResource(R.string.gallery_today)
        GallerySectionKey.Yesterday -> sectionTitleResource(R.string.gallery_yesterday)
        is GallerySectionKey.Day -> key.date.format(dayFormatter)
        is GallerySectionKey.Month -> key.month.format(monthFormatter)
    }

    private fun sectionTitleResource(resId: Int): String =
        application.getString(resId)

    private class HeaderHolder(private val binding: GalleryHeaderItemBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: GalleryRow.Header) {
            binding.titleText.text = row.title
        }
    }

    private inner class ImageHolder(val binding: GalleryImageItemBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: GalleryRow.Image, selected: Boolean) {
            val edited = row.image.thumbnailRecipe?.isEdited == true
            val editedLabel = if (edited) binding.root.context.getString(R.string.image_editor_edited) else null
            val selectedLabel = if (selected) binding.root.context.getString(R.string.gallery_selected) else null
            val baseDescription = listOfNotNull(row.image.name, row.sectionTitle, editedLabel, selectedLabel)
                .joinToString(", ")
            binding.root.contentDescription = baseDescription
            binding.root.setOnClickListener { onClick(row.image) }
            binding.root.setOnLongClickListener { onLongClick(row.image) }
            binding.root.isSelected = selected
            binding.selectionOverlay.isVisible = selected
            binding.editedBadge.isVisible = edited
            binding.editedBadge.contentDescription = editedLabel
            binding.imageView.loadGalleryThumbnail(row.image) {
                binding.root.contentDescription = galleryThumbnailUnavailableContentDescription(
                    binding.root.context, baseDescription
                )
            }
        }
    }

    companion object {
        private const val HEADER = 0
        private const val IMAGE = 1
    }
}

private class GalleryAlbumAdapter(private val onClick: (GalleryAlbum) -> Unit) :
    RecyclerView.Adapter<GalleryAlbumAdapter.Holder>() {
    var albums: List<GalleryAlbum> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = albums[position].key.hashCode().toLong()
    override fun getItemCount(): Int = albums.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        GalleryAlbumItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(albums[position])

    override fun onViewRecycled(holder: Holder) {
        holder.binding.imageView.dispose()
    }

    inner class Holder(val binding: GalleryAlbumItemBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(album: GalleryAlbum) {
            val context = binding.root.context
            val count = context.resources.getQuantityString(
                R.plurals.gallery_album_count, album.images.size, album.images.size
            )
            val edited = album.cover.thumbnailRecipe?.isEdited == true
            val editedLabel = if (edited) context.getString(R.string.image_editor_edited) else null
            val baseDescription = listOfNotNull(album.name, count, editedLabel).joinToString(", ")
            binding.root.contentDescription = baseDescription
            binding.root.setOnClickListener { onClick(album) }
            binding.nameText.text = album.name
            binding.countText.text = count
            binding.editedBadge.isVisible = edited
            binding.editedBadge.contentDescription = editedLabel
            binding.imageView.loadGalleryThumbnail(album.cover) {
                binding.root.contentDescription =
                    galleryThumbnailUnavailableContentDescription(context, baseDescription)
            }
        }
    }
}

private fun ImageView.loadGalleryThumbnail(image: GalleryImage, onUnavailable: () -> Unit = {}) {
    val imageContext = context
    // The modification time too: a picture rotated or overwritten in place keeps its date taken.
    val baseKey = "${image.uri}:${image.timestampMillis}:${image.dateModifiedSeconds}"
    val recipeThumbnail = image.thumbnailRecipe
    val cacheKey = recipeThumbnailCacheKey(baseKey, recipeThumbnail?.revision)
    load(Uri.parse(image.uri)) {
        crossfade(true)
        placeholder(galleryThumbnailLoadingDrawable(imageContext))
        error(galleryThumbnailErrorDrawable(imageContext))
        memoryCacheKey(cacheKey)
        diskCacheKey(cacheKey)
        recipeThumbnail?.recipe?.takeIf { it.operations.isNotEmpty() }?.let { recipe ->
            transformations(RecipeThumbnailTransformation(recipe, recipeThumbnail.revision,
                // The same folder as noBackupFilesDir, built as a path: that getter touches the disk on every bind.
                me.zhanghai.android.files.editor.image.LutStore(
                    java.io.File(imageContext.applicationInfo.dataDir, "no_backup/image-edit-luts"))))
            allowHardware(false)
        }
        listener(onError = { _, _ -> onUnavailable() })
    }
}
