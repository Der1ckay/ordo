/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.KeyCharacterMap
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.graphics.Rect
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.graphics.Typeface
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.LifecycleOwner
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import android.content.res.ColorStateList
import com.google.android.material.snackbar.Snackbar
import com.leinardi.android.speeddial.SpeedDialView
import eightbitlab.com.blurview.BlurView
import java.io.IOException
import java8.nio.file.Files
import java8.nio.file.Path
import java8.nio.file.Paths
import java.net.URI
import kotlin.math.roundToInt
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.R
import me.zhanghai.android.files.about.RateOrdo
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.clipboardManager
import me.zhanghai.android.files.compat.checkSelfPermissionCompat
import me.zhanghai.android.files.databinding.FileListFragmentAppBarIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentBinding
import me.zhanghai.android.files.databinding.FileListFragmentBottomBarIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentContentIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentIncludeBinding
import me.zhanghai.android.files.databinding.FileListFragmentSpeedDialIncludeBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.extension
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.foreignStartPathRejected
import me.zhanghai.android.files.file.isAppPrivatePath
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.RecipeBatchTarget
import me.zhanghai.android.files.editor.image.EditRecipeClipboard
import me.zhanghai.android.files.editor.image.ImageRecipeChanges
import me.zhanghai.android.files.editor.image.showRecipePasteDialog
import me.zhanghai.android.files.home.HomeCategory
import me.zhanghai.android.files.home.HomeActivity
import me.zhanghai.android.files.filelist.FileSortOptions.By
import me.zhanghai.android.files.filelist.FileSortOptions.Order
import me.zhanghai.android.files.fileproperties.FilePropertiesDialogFragment
import me.zhanghai.android.files.navigation.BookmarkDirectories
import me.zhanghai.android.files.navigation.BookmarkDirectory
import me.zhanghai.android.files.navigation.NavigationFragment
import me.zhanghai.android.files.navigation.NavigationRootMapLiveData
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.player.audioQueue
import me.zhanghai.android.files.player.isPlayableAudio
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.terminal.Terminal
import me.zhanghai.android.files.ui.ThemedSpeedDialView
import me.zhanghai.android.files.ui.AppBarLayoutExpandHackListener
import me.zhanghai.android.files.ui.CoordinatorAppBarLayout
import me.zhanghai.android.files.ui.DrawerLayoutOnBackPressedCallback
import me.zhanghai.android.files.ui.FixQueryChangeSearchView
import me.zhanghai.android.files.ui.OverlayToolbarActionMode
import me.zhanghai.android.files.ui.PersistentBarLayout
import me.zhanghai.android.files.ui.PersistentBarLayoutToolbarActionMode
import me.zhanghai.android.files.ui.PersistentDrawerLayout
import me.zhanghai.android.files.ui.ScrollingViewOnApplyWindowInsetsListener
import me.zhanghai.android.files.ui.SpeedDialViewOnBackPressedCallback
import me.zhanghai.android.files.ui.ThemedFastScroller
import me.zhanghai.android.files.ui.ToolbarActionMode
import me.zhanghai.android.files.ui.setUpGlass
import me.zhanghai.android.files.util.DebouncedRunnable
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.addOnBackPressedCallback
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.asFileName
import me.zhanghai.android.files.util.asFileNameOrNull
import me.zhanghai.android.files.util.checkSelfPermission
import me.zhanghai.android.files.util.copyText
import me.zhanghai.android.files.util.create
import me.zhanghai.android.files.util.createInstallPackageIntent
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.createManageAppAllFilesAccessPermissionIntent
import me.zhanghai.android.files.util.createSendStreamIntent
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.extraPathList
import me.zhanghai.android.files.util.fadeToVisibilityUnsafe
import me.zhanghai.android.files.util.getColorByAttr
import me.zhanghai.android.files.util.getDimensionDp
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.hasSw600Dp
import me.zhanghai.android.files.util.isOrientationLandscape
import me.zhanghai.android.files.util.putArgs
import me.zhanghai.android.files.util.setOnEditorConfirmActionListener
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.supportsExternalStorageManager
import me.zhanghai.android.files.util.takeIfNotEmpty
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.util.viewModels
import me.zhanghai.android.files.util.withChooser
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.databinding.MusicMiniPlayerBinding
import me.zhanghai.android.files.viewer.audio.AudioPlayerActivity
import me.zhanghai.android.files.viewer.audio.MiniPlayer
import me.zhanghai.android.files.viewer.audio.miniPlayerLift
import me.zhanghai.android.files.viewer.audio.miniPlayerListExtra
import me.zhanghai.android.files.viewer.audio.miniPlayerSideInsets
import me.zhanghai.android.files.viewer.audio.miniPlayerSpace
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import me.zhanghai.android.files.viewer.text.isTextEditorType
import me.zhanghai.android.files.viewer.text.withoutExportedTextEditor

class FileListFragment : Fragment(), BreadcrumbLayout.Listener, FileListAdapter.Listener,
    ConfirmReplaceFileDialogFragment.Listener, OpenApkDialogFragment.Listener,
    ConfirmDeleteFilesDialogFragment.Listener, CreateArchiveDialogFragment.Listener,
    BatchRenameDialogFragment.Listener,
    RenameFileDialogFragment.Listener, CreateFileDialogFragment.Listener,
    CreateDirectoryDialogFragment.Listener, NavigateToPathDialogFragment.Listener,
    NavigationFragment.Listener, ShowRequestAllFilesAccessRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionInSettingsRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionInSettingsRationaleDialogFragment.Listener {
    private var pendingTransfer: Pair<Boolean, List<Path>>? = null

    private val pickTransferTargetLauncher = registerForActivityResult(
        FileListActivity.OpenDirectoryContract(), this::onTransferTargetPicked
    )

    private val requestAllFilesAccessLauncher = registerForActivityResult(
        RequestAllFilesAccessContract(), this::onRequestAllFilesAccessResult
    )
    private val requestStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(), this::onRequestStoragePermissionResult
    )
    private val requestStoragePermissionInSettingsLauncher = registerForActivityResult(
        RequestPermissionInSettingsContract(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
        this::onRequestStoragePermissionInSettingsResult
    )
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(), this::onRequestNotificationPermissionResult
    )
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val requestNotificationPermissionInSettingsLauncher = registerForActivityResult(
        RequestPermissionInSettingsContract(android.Manifest.permission.POST_NOTIFICATIONS),
        this::onRequestNotificationPermissionInSettingsResult
    )

    private val args by args<Args>()
    private val argsPath by lazy { args.intent.extraPath }
    private val focusPath: Path? by lazy {
        args.intent.getStringExtra(FileListActivity.EXTRA_FOCUS_PATH)
            ?.let { runCatching { Paths.get(URI.create(it)) }.getOrNull() }
    }
    private var focusHandled = false

    // Whether Ordo itself started this list; the activity is exported and callingPackage can be forwarded.
    private val isOwnStart get() = args.isOwnStart

    // Only Ordo's own starts may open a category.
    private val homeCategory by lazy {
        if (!isOwnStart) {
            return@lazy null
        }
        args.intent.getStringExtra(FileListActivity.EXTRA_HOME_CATEGORY)
            ?.let { name -> HomeCategory.entries.firstOrNull { it.name == name } }
    }

    // A category is not a folder: no breadcrumbs, and opening a folder opens a new screen.
    private val isVirtualList: Boolean
        get() = homeCategory != null

    private val viewModel by viewModels { { FileListViewModel(homeCategory) } }

    private lateinit var binding: Binding

    private lateinit var navigationFragment: NavigationFragment

    private lateinit var menuBinding: MenuBinding

    private lateinit var overlayActionMode: ToolbarActionMode
    private var selectionMoreMenu: MenuBuilder? = null
    private var preserveSelectionModeOnClear = false

    private lateinit var bottomActionMode: ToolbarActionMode

    private lateinit var layoutManager: GridLayoutManager

    private lateinit var adapter: FileListAdapter

    private val debouncedSearchRunnable = DebouncedRunnable(Handler(Looper.getMainLooper()), 350) {
        if (!isResumed || !viewModel.isSearchViewExpanded) {
            return@DebouncedRunnable
        }
        val query = viewModel.searchViewQuery
        if (query.isEmpty()) {
            return@DebouncedRunnable
        }
        viewModel.search(query)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setHasOptionsMenu(true)

        // The folder picker result goes to the recreated fragment after a configuration change.
        savedInstanceState?.getStringArrayList(STATE_TRANSFER_PATHS)?.let { uris ->
            pendingTransfer = savedInstanceState.getBoolean(STATE_TRANSFER_COPY) to
                uris.map { Paths.get(URI.create(it)) }
        }
        // A rotation must not scroll back to and reselect the file the user already moved on from.
        focusHandled = savedInstanceState?.getBoolean(STATE_FOCUS_HANDLED) ?: false
    }

    private var backStopPath: Path? = null

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putString(STATE_BACK_STOP_PATH, backStopPath?.toUri()?.toString())
        outState.putBoolean(STATE_FOCUS_HANDLED, focusHandled)
        if (viewModel.hasTrail && !isVirtualList) {
            outState.putString(STATE_CURRENT_PATH, viewModel.currentPath.toUri().toString())
            viewModel.searchState.takeIf { it.isSearching }
                ?.let { outState.putString(STATE_SEARCH_QUERY, it.query) }
        }
        pendingTransfer?.let { (copy, paths) ->
            outState.putBoolean(STATE_TRANSFER_COPY, copy)
            outState.putStringArrayList(STATE_TRANSFER_PATHS, ArrayList(paths.map { it.toUri().toString() }))
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        Binding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        if (savedInstanceState == null) {
            navigationFragment = NavigationFragment()
            childFragmentManager.commit { add(R.id.navigationFragment, navigationFragment) }
            // Launched from the home screen's search field: start with the search open.
            if (isOwnStart && args.intent.getBooleanExtra(FileListActivity.EXTRA_SEARCH, false)) {
                viewModel.isSearchViewExpanded = true
            }
        } else {
            navigationFragment = childFragmentManager.findFragmentById(R.id.navigationFragment)
                as NavigationFragment
        }
        navigationFragment.listener = this
        val activity = requireActivity() as AppCompatActivity
        activity.title = getString(homeCategory?.titleRes ?: R.string.file_list_title)
        activity.setSupportActionBar(binding.toolbar)
        binding.toolbar.isBackInvokedCallbackEnabled = false // searchBackCallback
        overlayActionMode = OverlayToolbarActionMode(binding.overlayToolbar, binding.toolbar)
        bottomActionMode = PersistentBarLayoutToolbarActionMode(
            binding.persistentBarLayout, binding.bottomBarLayout, binding.bottomToolbar
        )
        val selectionBar = requireView().findViewById<BlurView>(R.id.selectionBar)
        selectionBar.setUpGlass(
            requireView().findViewById(R.id.blurTarget),
            activity.getColorByAttr(com.google.android.material.R.attr.colorSurface), activity
        )
        // The bar reaches the screen edge; only its buttons stay clear of the system bars.
        val speedDialInitialBottomMargin =
            (binding.speedDialView.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        ViewCompat.setOnApplyWindowInsetsListener(selectionBar) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = insets.left, right = insets.right, bottom = insets.bottom)
            val imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            binding.speedDialView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = speedDialInitialBottomMargin + maxOf(insets.bottom, if (isInternalStoragePath(currentPath)) imeBottom else 0)
            }
            windowInsets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.speedDialView) { view, windowInsets ->
            val systemBottom = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            ).bottom
            val imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = speedDialInitialBottomMargin + maxOf(systemBottom, if (isInternalStoragePath(currentPath)) imeBottom else 0)
            }
            windowInsets
        }
        setUpMiniPlayer(selectionBar)
        val contentLayoutInitialPaddingBottom = binding.contentLayout.paddingBottom
        binding.appBarLayout.addOnOffsetChangedListener { _, verticalOffset ->
            binding.contentLayout.updatePaddingRelative(
                bottom = contentLayoutInitialPaddingBottom +
                    binding.appBarLayout.totalScrollRange + verticalOffset
            )
        }
        binding.appBarLayout.syncBackgroundColorTo(binding.overlayToolbar)
        binding.breadcrumbLayout.setListener(this)
        if (isVirtualList) {
            binding.breadcrumbLayout.isVisible = false
            binding.speedDialView.isVisible = false
        }
        if (!(activity.hasSw600Dp && activity.isOrientationLandscape)) {
            binding.swipeRefreshLayout.setProgressViewEndTarget(
                true, binding.swipeRefreshLayout.progressViewEndOffset
            )
        }
        binding.swipeRefreshLayout.setOnRefreshListener { this.refresh() }
        layoutManager = GridLayoutManager(activity, 1)
        binding.recyclerView.layoutManager = layoutManager
        adapter = FileListAdapter(this)
        binding.recyclerView.adapter = adapter
        binding.recyclerView.addItemDecoration(
            object : RecyclerView.ItemDecoration() {
                override fun getItemOffsets(
                    outRect: Rect,
                    view: View,
                    parent: RecyclerView,
                    state: RecyclerView.State
                ) {
                    val viewType = viewModel.viewType
                    if (!(viewType.isGrid && viewType.size.isCompactGrid)) {
                        return
                    }
                    val (start, end) = FileItemSize.gridItemOffsets(
                        (view.layoutParams as GridLayoutManager.LayoutParams).spanIndex,
                        layoutManager.spanCount,
                        parent.context.dpToDimensionPixelSize(13)
                    )
                    if (parent.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                        outRect.set(end, 0, start, 0)
                    } else {
                        outRect.set(start, 0, end, 0)
                    }
                }
            }
        )
        val fastScroller = ThemedFastScroller.create(binding.recyclerView)
        miniFastScroller = fastScroller
        val scrollingInsetsListener = ScrollingViewOnApplyWindowInsetsListener(binding.recyclerView, fastScroller)
        listPaddingBottom = binding.recyclerView.paddingBottom
        binding.recyclerView.setOnApplyWindowInsetsListener { view, insets ->
            scrollingInsetsListener.onApplyWindowInsets(view, insets).also {
                listPaddingBottom = view.paddingBottom
                listInsetBottom = insets.systemWindowInsetBottom
                updateMiniPlacement()
                applyMiniListExtra()
            }
        }
        binding.speedDialView.inflate(R.menu.file_list_speed_dial)
        binding.speedDialView.setOnActionSelectedListener {
            when (it.id) {
                R.id.action_create_file -> showCreateFileDialog()
                R.id.action_create_directory -> showCreateDirectoryDialog()
            }
            // Returning false causes the speed dial to close without animation.
            //return false
            binding.speedDialView.close()
            true
        }

        val viewLifecycleOwner = viewLifecycleOwner
        if (savedInstanceState != null) {
            backStopPath = savedInstanceState.getString(STATE_BACK_STOP_PATH)
                ?.let { Paths.get(URI.create(it)) }
        }
        addOnBackPressedCallback(
            object : OnBackPressedCallback(false) {
                override fun handleOnBackPressed() {
                    viewModel.navigateUp()
                }
            }
                .also { callback ->
                    viewModel.breadcrumbLiveData.observe(viewLifecycleOwner) {
                        // Opened on a folder from elsewhere in Ordo (analysis, quick access): back walks up only
                        // to that folder, then returns to where the user came from, not to the storage root.
                        if (backStopPath == null && argsPath != null && args.intent.action == Intent.ACTION_VIEW) {
                            backStopPath = viewModel.currentPath
                        }
                        callback.isEnabled = shouldBackNavigateUp(
                            viewModel.canNavigateUpBreadcrumb, viewModel.currentPath, backStopPath
                        )
                    }
                }
        )
        addOnBackPressedCallback(searchBackCallback)
        addOnBackPressedCallback(overlayActionMode.onBackPressedCallback)
        addOnBackPressedCallback(SpeedDialViewOnBackPressedCallback(binding.speedDialView))
        binding.drawerLayout?.let {
            addOnBackPressedCallback(DrawerLayoutOnBackPressedCallback(it))
        }

        if (!viewModel.hasTrail) {
            var path = argsPath
            val intent = args.intent
            var pickOptions: PickOptions? = null
            when (val action = intent.action) {
                Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT,
                Intent.ACTION_CREATE_DOCUMENT -> {
                    val mode = if (action == Intent.ACTION_CREATE_DOCUMENT) {
                        PickOptions.Mode.CREATE_FILE
                    } else {
                        PickOptions.Mode.OPEN_FILE
                    }
                    val mimeType = intent.type?.asMimeTypeOrNull() ?: MimeType.ANY
                    val fileName = if (mode == PickOptions.Mode.CREATE_FILE) {
                        intent.getStringExtra(Intent.EXTRA_TITLE)?.asFileNameOrNull()?.value
                            ?: mimeType.extension?.let { "file.$it" } ?: "file"
                    } else {
                        null
                    }
                    val readOnly = action == Intent.ACTION_GET_CONTENT
                    val extraMimeTypes = if (mode == PickOptions.Mode.OPEN_FILE) {
                        intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
                            ?.mapNotNull { it.asMimeTypeOrNull() }?.takeIfNotEmpty()
                    } else {
                        null
                    }
                    val mimeTypes = extraMimeTypes ?: listOf(mimeType)
                    val localOnly = intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)
                    val allowMultiple = mode != PickOptions.Mode.CREATE_FILE &&
                        intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                    pickOptions =
                        PickOptions(mode, fileName, readOnly, mimeTypes, localOnly, allowMultiple)
                }
                Intent.ACTION_OPEN_DOCUMENT_TREE -> {
                    val localOnly = intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)
                    // The activity is exported, so the title extra is not trusted as-is.
                    val label = intent.getStringExtra(Intent.EXTRA_TITLE)
                        ?.filter { it >= ' ' && it != '\u007f' }
                        ?.trim()
                        ?.take(120)
                        ?.ifEmpty { null }
                    pickOptions = PickOptions(
                        PickOptions.Mode.OPEN_DIRECTORY, null, false, emptyList(), localOnly, false,
                        label
                    )
                }
                ACTION_VIEW_DOWNLOADS ->
                    path = Paths.get(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS
                        ).path
                    )
                else ->
                    if (path != null) {
                        val mimeType = intent.type?.asMimeTypeOrNull()
                        if (mimeType != null && path.isArchiveFile(mimeType)) {
                            path = path.createArchiveRootPath()
                        }
                    }
            }
            // A start folder that another app names (any action, or none) must not be private storage, /proc, or
            // a saved server.
            if (path != null && !isOwnStart && requireContext().foreignStartPathRejected(path)) {
                path = null
            }
            if (path == null) {
                path = Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat
            }
            // Process death: the trail died with the ViewModel, so come back to the folder the user was in.
            if (!isVirtualList) {
                val savedPath = savedInstanceState?.getString(STATE_CURRENT_PATH)
                if (savedPath != null) {
                    path = Paths.get(URI.create(savedPath))
                }
                savedInstanceState?.getString(STATE_SEARCH_QUERY)?.let {
                    viewModel.isSearchViewExpanded = true
                    viewModel.searchViewQuery = it
                    viewModel.search(it)
                }
            }
            viewModel.resetTo(path)
            if (pickOptions != null) {
                viewModel.pickOptions = pickOptions
            }
        }
        viewModel.currentPathLiveData.observe(viewLifecycleOwner) { onCurrentPathChanged(it) }
        viewModel.searchViewExpandedLiveData.observe(viewLifecycleOwner) {
            onSearchViewExpandedChanged(it)
        }
        viewModel.breadcrumbLiveData.observe(viewLifecycleOwner) {
            binding.breadcrumbLayout.setData(it)
        }
        viewModel.viewTypeLiveData.observe(viewLifecycleOwner) { onViewTypeChanged(it) }
        // Live data only calls observeForever() on its sources when it is active, so we have to
        // make view type live data active first (so that it can load its initial value) before we
        // register another observer that needs to get the view type.
        if (binding.persistentDrawerLayout != null) {
            Settings.FILE_LIST_PERSISTENT_DRAWER_OPEN.observe(viewLifecycleOwner) {
                onPersistentDrawerOpenChanged(it)
            }
        }
        viewModel.sortOptionsLiveData.observe(viewLifecycleOwner) { onSortOptionsChanged(it) }
        viewModel.viewSortPathSpecificLiveData.observe(viewLifecycleOwner) {
            onViewSortPathSpecificChanged(it)
        }
        viewModel.pickOptionsLiveData.observe(viewLifecycleOwner) { onPickOptionsChanged(it) }
        viewModel.selectedFilesLiveData.observe(viewLifecycleOwner) { onSelectedFilesChanged(it) }
        viewLifecycleOwner.lifecycleScope.launch {
            ImageRecipeChanges.updates.collect { refresh() }
        }
        viewModel.pasteStateLiveData.observe(viewLifecycleOwner) { onPasteStateChanged(it) }
        Settings.FILE_NAME_ELLIPSIZE.observe(viewLifecycleOwner) { onFileNameEllipsizeChanged(it) }
        viewModel.fileListLiveData.observe(viewLifecycleOwner) { onFileListChanged(it) }
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.observe(viewLifecycleOwner) {
            onShowHiddenFilesChanged(it)
        }
    }

    override fun onStart() {
        super.onStart()
        miniPlayer?.start()
    }

    override fun onStop() {
        super.onStop()
        miniPlayer?.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        miniPlayer = null
        miniBinding = null
        miniFastScroller = null
    }

    // What plays now: the bar above the system bar, the selection bar and the speed dial's button, with room for it
    // under the list's last row.
    private var miniPlayer: MiniPlayer? = null
    private var miniBinding: MusicMiniPlayerBinding? = null
    private var miniInsets = androidx.core.graphics.Insets.NONE
    private var miniBaseBottom = 0
    private var miniBaseSide = 0
    private var listPaddingBottom = 0
    private var miniListExtra = 0
    private var listInsetBottom = 0
    private var miniFastScroller: me.zhanghai.android.fastscroll.FastScroller? = null

    private fun setUpMiniPlayer(selectionBar: View) {
        val mini = MusicMiniPlayerBinding.bind(requireView().findViewById(R.id.miniPlayer))
        miniBinding = mini
        val params = mini.root.layoutParams as ViewGroup.MarginLayoutParams
        miniBaseBottom = params.bottomMargin
        miniBaseSide = resources.getDimensionPixelSize(R.dimen.screen_edge_margin)
        miniPlayer = MiniPlayer(requireContext(), viewLifecycleOwner.lifecycleScope, mini, closable = true,
            onChanged = { updateMiniPlacement() })
        ViewCompat.setOnApplyWindowInsetsListener(mini.root) { _, windowInsets ->
            miniInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            updateMiniPlacement()
            windowInsets
        }
        val onLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateMiniPlacement() }
        mini.root.addOnLayoutChangeListener(onLayout)
        selectionBar.addOnLayoutChangeListener(onLayout)
        binding.speedDialView.addOnLayoutChangeListener(onLayout)
    }

    private fun updateMiniPlacement() {
        val mini = miniBinding?.root ?: return
        val selectionBar = view?.findViewById<View>(R.id.selectionBar) ?: return
        val params = mini.layoutParams as ViewGroup.MarginLayoutParams
        val lift = miniPlayerLift(miniInsets.bottom, selectionBar.height, selectionBar.isVisible)
        // The speed dial's button sits at the end edge; the bar ends before it.
        val speedDial = binding.speedDialView
        val fabSpace = if (speedDial.isVisible && speedDial.width > 0) {
            speedDial.width + (speedDial.layoutParams as ViewGroup.MarginLayoutParams).marginEnd
        } else 0
        val (startInset, endInset) = miniPlayerSideInsets(
            miniInsets.left, miniInsets.right, mini.layoutDirection == View.LAYOUT_DIRECTION_RTL
        )
        val start = miniBaseSide + startInset
        val end = miniBaseSide + endInset + fabSpace
        val bottom = miniBaseBottom + lift
        if (params.bottomMargin != bottom || params.marginStart != start || params.marginEnd != end) {
            params.bottomMargin = bottom
            params.marginStart = start
            params.marginEnd = end
            mini.layoutParams = params
        }
        val space = miniPlayerSpace(mini.isVisible, mini.height, params.topMargin, miniBaseBottom)
        val extra = miniPlayerListExtra(space, lift, listPaddingBottom)
        if (extra != miniListExtra) {
            miniListExtra = extra
            applyMiniListExtra()
        }
    }

    private fun applyMiniListExtra() {
        binding.recyclerView.updatePadding(bottom = listPaddingBottom + miniListExtra)
        miniFastScroller?.setPadding(0, 0, 0, listInsetBottom + miniListExtra)
    }

    override fun onResume() {
        super.onResume()

        if (!viewModel.isNotificationPermissionRequested) {
            ensureStorageAccess()
        }
        if (!viewModel.isStorageAccessRequested) {
            ensureNotificationPermission()
        }
        maybeShowRateHint()
    }

    private var rateHintChecking = false

    // Once ever, and never on top of a dialog or sheet (players are their own activities, so this is not resumed).
    private fun maybeShowRateHint() {
        val dialogOpen = (parentFragmentManager.fragments + childFragmentManager.fragments)
            .any { it is androidx.fragment.app.DialogFragment && it.isAdded }
        if (dialogOpen) return
        val appContext = requireContext().applicationContext
        if (rateHintChecking) return
        rateHintChecking = true
        // The preferences are read off the main thread. The hint counts as shown only once it is on screen.
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                if (!withContext(Dispatchers.IO) { RateOrdo.isDueNow(appContext) }) return@launch
                Snackbar.make(binding.contentLayout, R.string.rate_hint_text, Snackbar.LENGTH_LONG)
                    .apply { miniBinding?.root?.takeIf { it.isVisible }?.let { anchorView = it } }
                    .setAction(R.string.rate_hint_action) { RateOrdo.openStore(requireContext()) }
                    .show()
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { RateOrdo.markShown(appContext) }
            } finally {
                rateHintChecking = false
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)

        menuBinding = MenuBinding.inflate(menu, inflater)
        setUpSearchView()
    }

    // Back closes the search here, not in the toolbar: the toolbar's own callback (PRIORITY_OVERLAY) outranked the
    // keyboard's, so a back press meant to hide the keyboard closed the search too (A15, Android 16).
    private val searchBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            collapseSearchView()
        }
    }

    private fun setUpSearchView() {
        val searchView = menuBinding.searchItem.actionView as FixQueryChangeSearchView
        // MenuItem.OnActionExpandListener.onMenuItemActionExpand() is called before SearchView
        // resets the query.
        searchView.setOnSearchClickListener {
            viewModel.isSearchViewExpanded = true
            searchView.setQuery(viewModel.searchViewQuery, false)
            debouncedSearchRunnable()
        }
        // SearchView.OnCloseListener.onClose() is not always called.
        menuBinding.searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                searchBackCallback.isEnabled = true
                return true
            }

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                searchBackCallback.isEnabled = false
                viewModel.isSearchViewExpanded = false
                viewModel.stopSearching()
                return true
            }
        })
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String): Boolean {
                debouncedSearchRunnable.cancel()
                viewModel.search(query)
                return true
            }

            override fun onQueryTextChange(query: String): Boolean {
                if (searchView.shouldIgnoreQueryChange) {
                    return false
                }
                viewModel.searchViewQuery = query
                debouncedSearchRunnable()
                return false
            }
        })
        if (viewModel.isSearchViewExpanded) {
            menuBinding.searchItem.expandActionView()
        }
    }

    private fun collapseSearchView() {
        if (this::menuBinding.isInitialized && menuBinding.searchItem.isActionViewExpanded) {
            menuBinding.searchItem.collapseActionView()
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)

        updateViewSortMenuItems()
        updateSelectAllMenuItem()
        updateShowHiddenFilesMenuItem()
        menu.findItem(R.id.action_create_shortcut)?.isVisible =
            folderShortcutAvailable(currentPath.isLinuxPath, true, Build.VERSION.SDK_INT)
        menu.findItem(R.id.action_home)?.isVisible =
            !isVirtualList && !viewModel.searchState.isSearching &&
                !isInternalStoragePath(currentPath)
        val internalStorage = isInternalStoragePath(currentPath)
        (menu as? MenuBuilder)?.setOptionalIconsVisible(internalStorage)
        menu.findItem(R.id.action_new_task)?.isVisible = !internalStorage
        menu.findItem(R.id.action_navigate_up)?.isVisible = !internalStorage
        menu.findItem(R.id.action_refresh)?.isVisible = !internalStorage
        menu.findItem(R.id.action_select_all)?.isVisible = !internalStorage
        menu.findItem(R.id.action_share)?.isVisible = !internalStorage
        if (internalStorage) {
            menu.findItem(R.id.action_navigate_to)?.setIcon(R.drawable.arrow_end_icon_white_24dp)
            menu.findItem(R.id.action_show_hidden_files)?.setIcon(R.drawable.image_editor_visibility_off_icon_24dp)
            menu.findItem(R.id.action_copy_path)?.setIcon(R.drawable.copy_icon_control_normal_24dp)
            menu.findItem(R.id.action_open_in_terminal)?.setIcon(R.drawable.file_code_icon)
            menu.findItem(R.id.action_add_bookmark)?.setIcon(R.drawable.favorite_border_icon_white_24dp)
            menu.findItem(R.id.action_create_shortcut)?.setIcon(R.drawable.shortcut_menu_icon_24dp)
        } else {
            listOf(R.id.action_navigate_to, R.id.action_show_hidden_files, R.id.action_copy_path,
                R.id.action_open_in_terminal, R.id.action_add_bookmark, R.id.action_create_shortcut)
                .forEach { menu.findItem(it)?.icon = null }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                binding.drawerLayout?.openDrawer(GravityCompat.START)
                if (binding.persistentDrawerLayout != null) {
                    Settings.FILE_LIST_PERSISTENT_DRAWER_OPEN.putValue(
                        !Settings.FILE_LIST_PERSISTENT_DRAWER_OPEN.valueCompat
                    )
                }
                true
            }
            R.id.action_home -> {
                startActivity(
                    Intent(requireContext(), HomeActivity::class.java)
                        .putExtra(HomeActivity.EXTRA_FORCE_HOME, true)
                )
                true
            }
            R.id.action_view_sort -> {
                showFileSortDialog()
                true
            }
            R.id.action_view_list -> {
                viewModel.viewType = viewModel.viewType.with(isGrid = false)
                true
            }
            R.id.action_view_grid -> {
                viewModel.viewType = viewModel.viewType.with(isGrid = true)
                true
            }
            R.id.action_size_small -> {
                viewModel.viewType = viewModel.viewType.with(size = FileItemSize.SMALL)
                true
            }
            R.id.action_size_medium -> {
                viewModel.viewType = viewModel.viewType.with(size = FileItemSize.MEDIUM)
                true
            }
            R.id.action_size_large -> {
                viewModel.viewType = viewModel.viewType.with(size = FileItemSize.LARGE)
                true
            }
            R.id.action_sort_by_name -> {
                viewModel.setSortBy(By.NAME)
                true
            }
            R.id.action_sort_by_type -> {
                viewModel.setSortBy(By.TYPE)
                true
            }
            R.id.action_sort_by_size -> {
                viewModel.setSortBy(By.SIZE)
                true
            }
            R.id.action_sort_by_last_modified -> {
                viewModel.setSortBy(By.LAST_MODIFIED)
                true
            }
            R.id.action_sort_order_ascending -> {
                viewModel.setSortOrder(
                    if (!menuBinding.sortOrderAscendingItem.isChecked) Order.ASCENDING else Order.DESCENDING
                )
                true
            }
            R.id.action_sort_directories_first -> {
                viewModel.setSortDirectoriesFirst(!menuBinding.sortDirectoriesFirstItem.isChecked)
                true
            }
            R.id.action_view_sort_path_specific -> {
                viewModel.isViewSortPathSpecific = !menuBinding.viewSortPathSpecificItem.isChecked
                true
            }
            R.id.action_new_task -> {
                newTask()
                true
            }
            R.id.action_navigate_up -> {
                navigateUp()
                true
            }
            R.id.action_navigate_to -> {
                showNavigateToPathDialog()
                true
            }
            R.id.action_refresh -> {
                refresh()
                true
            }
            R.id.action_select_all -> {
                selectAllFiles()
                true
            }
            R.id.action_search_content -> {
                Settings.FILE_LIST_SEARCH_CONTENT.putValue(!item.isChecked)
                viewModel.refreshSearch()
                updateViewSortMenuItems()
                true
            }
            R.id.action_search_regex -> {
                Settings.FILE_LIST_SEARCH_REGEX.putValue(!item.isChecked)
                viewModel.refreshSearch()
                updateViewSortMenuItems()
                true
            }
            R.id.action_show_hidden_files -> {
                setShowHiddenFiles(!menuBinding.showHiddenFilesItem.isChecked)
                true
            }
            R.id.action_share -> {
                share()
                true
            }
            R.id.action_copy_path -> {
                copyPath()
                true
            }
            R.id.action_open_in_terminal -> {
                openInTerminal()
                true
            }
            R.id.action_add_bookmark -> {
                addBookmark()
                true
            }
            R.id.action_create_shortcut -> {
                createShortcut()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (bottomActionMode.isActive) {
            val menu = bottomActionMode.menu
            menu.setQwertyMode(
                KeyCharacterMap.load(event.deviceId).keyboardType != KeyCharacterMap.NUMERIC
            )
            if (menu.performShortcut(keyCode, event, 0)) {
                return true
            }
        }
        if (overlayActionMode.isActive) {
            val menu = overlayActionMode.menu
            menu.setQwertyMode(
                KeyCharacterMap.load(event.deviceId).keyboardType != KeyCharacterMap.NUMERIC
            )
            if (menu.performShortcut(keyCode, event, 0)) {
                return true
            }
        }
        return false
    }

    private fun onPersistentDrawerOpenChanged(open: Boolean) {
        binding.persistentDrawerLayout?.let {
            if (open) {
                it.openDrawer(GravityCompat.START)
            } else {
                it.closeDrawer(GravityCompat.START)
            }
        }
        updateSpanCount()
    }

    private fun isInternalStoragePath(path: Path): Boolean {
        val storageRoot = Paths.get(Environment.getExternalStorageDirectory().path).normalize()
        return path.normalize().startsWith(storageRoot)
    }

    private fun updateInternalStorageChrome(path: Path) {
        val isInternalStorage = isInternalStoragePath(path)
        if (isInternalStorage) {
            binding.toolbar.setNavigationIcon(null as android.graphics.drawable.Drawable?)
        } else {
            binding.toolbar.setNavigationIcon(R.drawable.menu_icon_control_normal_24dp)
        }
        binding.breadcrumbLayout.setCompactPillStyle(isInternalStorage)
        binding.breadcrumbLayout.updateLayoutParams<FrameLayout.LayoutParams> {
            width = if (isInternalStorage) ViewGroup.LayoutParams.WRAP_CONTENT
                else ViewGroup.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER_HORIZONTAL
        }
        (binding.breadcrumbLayout.parent as FrameLayout).setPadding(
            0,
            if (isInternalStorage) (4 * resources.displayMetrics.density).toInt() else 0,
            0,
            if (isInternalStorage) (8 * resources.displayMetrics.density).toInt() else 0
        )
        (binding.speedDialView as ThemedSpeedDialView).setPrimaryClosedFabAccent(isInternalStorage)
    }

    private fun onCurrentPathChanged(path: Path) {
        updateInternalStorageChrome(path)
        updateOverlayToolbar()
        updateBottomToolbar()
        requireActivity().invalidateOptionsMenu()
    }

    private fun onSearchViewExpandedChanged(expanded: Boolean) {
        updateViewSortMenuItems()
    }

    private fun onFileListChanged(stateful: Stateful<List<FileItem>>) {
        val files = stateful.value
        val isSearching = viewModel.searchState.isSearching
        // A directory pick opened for one archive keeps that name. The count, and the
        // loading and error lines, must not replace it.
        val label = viewModel.pickOptions?.label
        when {
            label != null -> binding.toolbar.subtitle = label
            stateful is Failure -> binding.toolbar.setSubtitle(R.string.error)
            // A search inside a category starts loading without a list yet (files == null).
            stateful is Loading && (!isSearching || files == null) ->
                binding.toolbar.setSubtitle(R.string.loading)
            // An AI list: the count, then what was understood ("1 Datei · über 500 MB").
            else -> binding.toolbar.subtitle = getSubtitle(files!!)
        }
        val hasFiles = !files.isNullOrEmpty()
        binding.swipeRefreshLayout.isRefreshing = stateful is Loading && (hasFiles || isSearching)
        binding.progress.fadeToVisibilityUnsafe(stateful is Loading && !(hasFiles || isSearching))
        binding.errorText.fadeToVisibilityUnsafe(stateful is Failure && !hasFiles)
        val throwable = (stateful as? Failure)?.throwable
        if (throwable != null) {
            throwable.printStackTrace()
            val error = throwable.toString()
            if (hasFiles) {
                showToast(error)
            } else {
                binding.errorText.text = error
            }
        }
        binding.emptyView.fadeToVisibilityUnsafe(stateful is Success && !hasFiles)
        if (files != null) {
            updateAdapterFileList()
        } else {
            // This resets animation as well.
            adapter.clear()
        }
        if (stateful is Success) {
            viewModel.pendingState?.let { layoutManager.onRestoreInstanceState(it) }
            focusPath?.takeUnless { focusHandled }?.let { path ->
                val index = focusedFileIndex(adapter.list, path)
                if (index >= 0) {
                    val file = adapter.getItem(index)
                    focusHandled = true
                    layoutManager.scrollToPositionWithOffset(index, 0)
                    viewModel.selectFile(file, true)
                }
            }
        }
    }

    private fun getSubtitle(files: List<FileItem>): String {
        val directoryCount = files.count { it.attributes.isDirectory }
        val fileCount = files.size - directoryCount
        val directoryCountText = if (directoryCount > 0) {
            getQuantityString(
                R.plurals.file_list_subtitle_directory_count_format, directoryCount, directoryCount
            )
        } else {
            null
        }
        val fileCountText = if (fileCount > 0) {
            getQuantityString(
                R.plurals.file_list_subtitle_file_count_format, fileCount, fileCount
            )
        } else {
            null
        }
        return when {
            !directoryCountText.isNullOrEmpty() && !fileCountText.isNullOrEmpty() ->
                (directoryCountText + getString(R.string.file_list_subtitle_separator)
                    + fileCountText)
            !directoryCountText.isNullOrEmpty() -> directoryCountText
            !fileCountText.isNullOrEmpty() -> fileCountText
            else -> getString(R.string.empty)
        }
    }

    private fun onViewTypeChanged(viewType: FileViewType) {
        updateSpanCount()
        adapter.viewType = viewType
        updateViewSortMenuItems()
    }

    private fun updateSpanCount() {
        val viewType = viewModel.viewType
        layoutManager.spanCount = if (!viewType.isGrid) {
            1
        } else {
            var widthDp = resources.configuration.screenWidthDp
            val persistentDrawerLayout = binding.persistentDrawerLayout
            if (persistentDrawerLayout != null &&
                persistentDrawerLayout.isDrawerOpen(GravityCompat.START)) {
                widthDp -= getDimensionDp(R.dimen.navigation_max_width).roundToInt()
            }
            viewType.size.gridSpanCount(widthDp)
        }
        binding.recyclerView.invalidateItemDecorations()
    }

    private fun onSortOptionsChanged(sortOptions: FileSortOptions) {
        adapter.sortOptions = sortOptions
        updateViewSortMenuItems()
    }

    private fun onViewSortPathSpecificChanged(pathSpecific: Boolean) {
        updateViewSortMenuItems()
    }

    private fun showFileSortDialog() {
        if (isInternalStoragePath(currentPath)) {
            showInternalStorageSortPopup()
        } else {
            showLegacyFileSortDialog()
        }
    }

    private fun showInternalStorageSortPopup() {
        val sortAnchor = binding.toolbar.findViewById<View>(R.id.action_view_sort) ?: binding.toolbar
        val popup = androidx.appcompat.widget.PopupMenu(requireContext(), sortAnchor)
        popup.setForceShowIcon(true)
        val menu = popup.menu
        (menu as? MenuBuilder)?.setGroupDividerEnabled(true)

        for (group in 1..4) menu.setGroupCheckable(group, true, true)

        fun heading(group: Int, title: String) {
            menu.add(group, Menu.NONE, Menu.NONE, title).apply {
                isEnabled = false
                isCheckable = false
            }
        }
        fun choice(group: Int, id: Int, title: String, icon: Int, checked: Boolean) {
            menu.add(group, id, Menu.NONE, title).apply {
                setIcon(icon)
                isCheckable = true
                isChecked = checked
            }
        }
        val viewType = viewModel.viewType
        val sort = viewModel.sortOptions
        heading(1, getString(R.string.file_list_sort_group_view))
        choice(1, R.id.action_view_list, getString(R.string.file_list_action_view_list),
            R.drawable.view_list_icon_24dp, !viewType.isGrid)
        choice(1, R.id.action_view_grid, getString(R.string.file_list_action_view_grid),
            R.drawable.view_grid_icon_24dp, viewType.isGrid)
        heading(2, getString(R.string.file_list_sort_group_size))
        choice(2, R.id.action_size_small, getString(R.string.file_list_action_size_small),
            R.drawable.size_small_icon_24dp, viewType.size == FileItemSize.SMALL)
        choice(2, R.id.action_size_medium, getString(R.string.file_list_action_size_medium),
            R.drawable.size_medium_icon_24dp, viewType.size == FileItemSize.MEDIUM)
        choice(2, R.id.action_size_large, getString(R.string.file_list_action_size_large),
            R.drawable.size_large_icon_24dp, viewType.size == FileItemSize.LARGE)
        heading(3, getString(R.string.file_list_sort_group_by))
        choice(3, R.id.action_sort_by_name, getString(R.string.file_list_action_sort_by_name),
            R.drawable.sort_name_icon_24dp, sort.by == By.NAME)
        choice(3, R.id.action_sort_by_type, getString(R.string.file_list_action_sort_by_type),
            R.drawable.sort_type_icon_24dp, sort.by == By.TYPE)
        choice(3, R.id.action_sort_by_size, getString(R.string.file_list_action_sort_by_size),
            R.drawable.sort_size_icon_24dp, sort.by == By.SIZE)
        choice(3, R.id.action_sort_by_last_modified, getString(R.string.file_list_action_sort_by_last_modified),
            R.drawable.sort_modified_icon_24dp, sort.by == By.LAST_MODIFIED)
        heading(4, getString(R.string.file_list_sort_group_order))
        choice(4, R.id.action_sort_order_ascending, getString(R.string.file_list_action_sort_order_ascending),
            R.drawable.sort_ascending_icon_24dp, sort.order == Order.ASCENDING)
        choice(4, R.id.action_sort_order_descending, getString(R.string.file_list_action_sort_order_descending),
            R.drawable.sort_descending_icon_24dp, sort.order == Order.DESCENDING)
        heading(5, getString(R.string.file_list_sort_group_other))
        menu.add(5, R.id.action_sort_directories_first, Menu.NONE,
            getString(R.string.file_list_action_sort_directories_first)).apply {
            isCheckable = true
            isChecked = sort.isDirectoriesFirst
            setIcon(R.drawable.directory_icon_control_normal_24dp)
        }
        menu.add(5, R.id.action_view_sort_path_specific, Menu.NONE,
            getString(R.string.file_list_action_view_sort_path_specific)).apply {
            isCheckable = true
            isChecked = viewModel.isViewSortPathSpecific
            setIcon(R.drawable.directory_icon_control_normal_24dp)
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_view_list -> viewModel.viewType = viewModel.viewType.with(isGrid = false)
                R.id.action_view_grid -> viewModel.viewType = viewModel.viewType.with(isGrid = true)
                R.id.action_size_small -> viewModel.viewType = viewModel.viewType.with(size = FileItemSize.SMALL)
                R.id.action_size_medium -> viewModel.viewType = viewModel.viewType.with(size = FileItemSize.MEDIUM)
                R.id.action_size_large -> viewModel.viewType = viewModel.viewType.with(size = FileItemSize.LARGE)
                R.id.action_sort_by_name -> viewModel.setSortBy(By.NAME)
                R.id.action_sort_by_type -> viewModel.setSortBy(By.TYPE)
                R.id.action_sort_by_size -> viewModel.setSortBy(By.SIZE)
                R.id.action_sort_by_last_modified -> viewModel.setSortBy(By.LAST_MODIFIED)
                R.id.action_sort_order_ascending -> viewModel.setSortOrder(Order.ASCENDING)
                R.id.action_sort_order_descending -> viewModel.setSortOrder(Order.DESCENDING)
                R.id.action_sort_directories_first -> viewModel.setSortDirectoriesFirst(!sort.isDirectoriesFirst)
                R.id.action_view_sort_path_specific ->
                    viewModel.isViewSortPathSpecific = !viewModel.isViewSortPathSpecific
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    private fun showLegacyFileSortDialog() {
        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val currentViewType = viewModel.viewType
        val currentSortOptions = viewModel.sortOptions

        // Keep edits local until Apply so Cancel really cancels.
        var selectedGrid = currentViewType.isGrid
        var selectedSize = currentViewType.size
        var selectedSortBy = currentSortOptions.by
        var selectedOrder = currentSortOptions.order
        var directoriesFirst = currentSortOptions.isDirectoriesFirst
        var pathSpecific = viewModel.isViewSortPathSpecific

        val sheet = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(context.getColorByAttr(com.google.android.material.R.attr.colorSurface))
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
        }

        val handle = View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(context.getColorByAttr(com.google.android.material.R.attr.colorOutlineVariant))
                cornerRadius = dp(3).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(5)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                topMargin = dp(10)
                bottomMargin = dp(12)
            }
        }
        root.addView(handle)

        val title = TextView(context).apply {
            text = getString(R.string.file_list_action_view_sort_dialog_title)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(context.getColorByAttr(com.google.android.material.R.attr.colorOnSurface))
            setPadding(0, dp(2), 0, dp(10))
        }
        root.addView(title)

        val scrollView = ScrollView(context).apply {
            isFillViewport = false
            clipToPadding = false
            setPadding(0, 0, 0, dp(4))
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(content)
        val maxContentHeight = (resources.displayMetrics.heightPixels * 0.58f).toInt()
        root.addView(scrollView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxContentHeight.coerceAtLeast(dp(260))
        ))

        fun addHeading(label: String) {
            content.addView(TextView(context).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(context.getColorByAttr(com.google.android.material.R.attr.colorOnSurfaceVariant))
                setPadding(0, dp(10), 0, dp(7))
            })
        }

        fun addChoiceRow(
            labels: List<String>,
            selectedIndex: Int,
            icons: List<Int> = emptyList(),
            onSelected: (Int) -> Unit
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val buttons = mutableListOf<MaterialButton>()
            fun updateButtons(selected: Int) {
                buttons.forEachIndexed { index, button ->
                    val active = index == selected
                    val tint = context.getColorByAttr(
                        if (active) com.google.android.material.R.attr.colorOnSecondaryContainer
                        else com.google.android.material.R.attr.colorOnSurface
                    )
                    button.backgroundTintList = ColorStateList.valueOf(
                        context.getColorByAttr(
                            if (active) com.google.android.material.R.attr.colorSecondaryContainer
                            else com.google.android.material.R.attr.colorSurfaceVariant
                        )
                    )
                    button.setTextColor(tint)
                    button.iconTint = ColorStateList.valueOf(tint)
                    button.strokeColor = ColorStateList.valueOf(
                        context.getColorByAttr(
                            if (active) android.R.attr.colorAccent
                            else com.google.android.material.R.attr.colorOutlineVariant
                        )
                    )
                }
            }
            labels.forEachIndexed { index, label ->
                val button = MaterialButton(context).apply {
                    text = label
                    textSize = 12f
                    maxLines = 2
                    gravity = android.view.Gravity.CENTER
                    setAllCaps(false)
                    insetTop = 0
                    insetBottom = 0
                    minHeight = dp(54)
                    cornerRadius = dp(12)
                    strokeWidth = dp(1)
                    if (index < icons.size) {
                        setIconResource(icons[index])
                        iconSize = dp(18)
                        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_TOP
                        iconPadding = dp(3)
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                        if (index > 0) marginStart = dp(8)
                    }
                    setOnClickListener {
                        updateButtons(index)
                        onSelected(index)
                    }
                }
                buttons += button
                row.addView(button)
            }
            content.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(3)
                bottomMargin = dp(3)
            })
            updateButtons(selectedIndex)
        }

        fun addSwitch(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
            content.addView(SwitchMaterial(context).apply {
                text = label
                isChecked = checked
                minHeight = dp(44)
                setPadding(0, dp(1), 0, dp(1))
                setOnCheckedChangeListener { _, value -> onChanged(value) }
            })
        }

        addHeading(getString(R.string.file_list_sort_group_view))
        addChoiceRow(
            listOf(getString(R.string.file_list_action_view_list), getString(R.string.file_list_action_view_grid)),
            if (selectedGrid) 1 else 0,
            listOf(R.drawable.view_list_icon_24dp, R.drawable.view_grid_icon_24dp)
        ) { selectedGrid = it == 1 }

        addHeading(getString(R.string.file_list_sort_group_size))
        addChoiceRow(
            listOf(
                getString(R.string.file_list_action_size_small),
                getString(R.string.file_list_action_size_medium),
                getString(R.string.file_list_action_size_large)
            ),
            when (selectedSize) {
                FileItemSize.SMALL -> 0
                FileItemSize.MEDIUM -> 1
                else -> 2
            },
            listOf(
                R.drawable.size_small_icon_24dp,
                R.drawable.size_medium_icon_24dp,
                R.drawable.size_large_icon_24dp
            )
        ) {
            selectedSize = when (it) {
                0 -> FileItemSize.SMALL
                1 -> FileItemSize.MEDIUM
                else -> FileItemSize.LARGE
            }
        }

        addHeading(getString(R.string.file_list_sort_group_by))
        addChoiceRow(
            listOf(getString(R.string.file_list_action_sort_by_name), getString(R.string.file_list_action_sort_by_type)),
            if (selectedSortBy == By.NAME) 0 else if (selectedSortBy == By.TYPE) 1 else -1,
            listOf(R.drawable.sort_name_icon_24dp, R.drawable.sort_type_icon_24dp)
        ) { selectedSortBy = if (it == 0) By.NAME else By.TYPE }
        addChoiceRow(
            listOf(getString(R.string.file_list_action_sort_by_size), getString(R.string.file_list_action_sort_by_last_modified)),
            if (selectedSortBy == By.SIZE) 0 else if (selectedSortBy == By.LAST_MODIFIED) 1 else -1,
            listOf(R.drawable.sort_size_icon_24dp, R.drawable.sort_modified_icon_24dp)
        ) { selectedSortBy = if (it == 0) By.SIZE else By.LAST_MODIFIED }

        addHeading(getString(R.string.file_list_sort_group_order))
        addChoiceRow(
            listOf(
                getString(R.string.file_list_action_sort_order_ascending),
                getString(R.string.file_list_action_sort_order_descending)
            ),
            if (selectedOrder == Order.ASCENDING) 0 else 1,
            listOf(R.drawable.sort_ascending_icon_24dp, R.drawable.sort_descending_icon_24dp)
        ) { selectedOrder = if (it == 0) Order.ASCENDING else Order.DESCENDING }

        addHeading(getString(R.string.file_list_sort_group_other))
        addSwitch(getString(R.string.file_list_action_sort_directories_first), directoriesFirst) {
            directoriesFirst = it
        }
        addSwitch(getString(R.string.file_list_action_view_sort_path_specific), pathSpecific) {
            pathSpecific = it
        }

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END
            setPadding(0, dp(12), 0, 0)
        }
        footer.addView(MaterialButton(context).apply {
            text = getString(android.R.string.cancel)
            isAllCaps = false
            setOnClickListener { sheet.dismiss() }
        })
        footer.addView(MaterialButton(context).apply {
            text = getString(android.R.string.ok)
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                marginStart = dp(8)
            }
            setOnClickListener {
                viewModel.viewType = viewModel.viewType.with(isGrid = selectedGrid, size = selectedSize)
                viewModel.setSortBy(selectedSortBy)
                viewModel.setSortOrder(selectedOrder)
                viewModel.setSortDirectoriesFirst(directoriesFirst)
                viewModel.isViewSortPathSpecific = pathSpecific
                sheet.dismiss()
            }
        })
        root.addView(footer)
        sheet.setContentView(root)
        sheet.setOnShowListener {
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { bottomSheet ->
                BottomSheetBehavior.from(bottomSheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        sheet.show()
    }

    private fun updateViewSortMenuItems() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val searchViewExpanded = viewModel.isSearchViewExpanded
        menuBinding.viewSortItem.isVisible = !searchViewExpanded
        menuBinding.menu.findItem(R.id.action_search_content).apply {
            isVisible = searchViewExpanded
            isChecked = Settings.FILE_LIST_SEARCH_CONTENT.valueCompat
        }
        menuBinding.menu.findItem(R.id.action_search_regex).apply {
            isVisible = searchViewExpanded
            isChecked = Settings.FILE_LIST_SEARCH_REGEX.valueCompat
        }
        if (searchViewExpanded) {
            return
        }
        val viewType = viewModel.viewType
        menuBinding.viewListItem.isChecked = !viewType.isGrid
        menuBinding.viewGridItem.isChecked = viewType.isGrid
        menuBinding.sizeSmallItem.isChecked = viewType.size == FileItemSize.SMALL
        menuBinding.sizeMediumItem.isChecked = viewType.size == FileItemSize.MEDIUM
        menuBinding.sizeLargeItem.isChecked = viewType.size == FileItemSize.LARGE
        val sortOptions = viewModel.sortOptions
        menuBinding.sortByNameItem.isChecked = sortOptions.by == By.NAME
        menuBinding.sortByTypeItem.isChecked = sortOptions.by == By.TYPE
        menuBinding.sortBySizeItem.isChecked = sortOptions.by == By.SIZE
        menuBinding.sortByLastModifiedItem.isChecked = sortOptions.by == By.LAST_MODIFIED
        menuBinding.sortOrderAscendingItem.isChecked = sortOptions.order == Order.ASCENDING
        menuBinding.sortDirectoriesFirstItem.isChecked = sortOptions.isDirectoriesFirst
        menuBinding.viewSortPathSpecificItem.isChecked = viewModel.isViewSortPathSpecific
    }

    private fun navigateUp() {
        collapseSearchView()
        viewModel.navigateUp()
    }

    private fun showNavigateToPathDialog() {
        NavigateToPathDialogFragment.show(currentPath, this)
    }

    private fun newTask() {
        openInNewTask(currentPath)
    }

    private fun refresh() {
        viewModel.reload()
    }

    private fun setShowHiddenFiles(showHiddenFiles: Boolean) {
        Settings.FILE_LIST_SHOW_HIDDEN_FILES.putValue(showHiddenFiles)
    }

    private fun onShowHiddenFilesChanged(showHiddenFiles: Boolean) {
        updateAdapterFileList()
        updateShowHiddenFilesMenuItem()
    }

    private fun updateAdapterFileList() {
        var files = viewModel.fileListStateful.value ?: return
        if (!Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat) {
            files = files.filterNot { it.isHidden }
        }
        // An AI list keeps its own order (largest or newest first), like search results.
        adapter.replaceListAndIsSearching(files, viewModel.searchState.isSearching)
    }

    private fun updateShowHiddenFilesMenuItem() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val showHiddenFiles = Settings.FILE_LIST_SHOW_HIDDEN_FILES.valueCompat
        menuBinding.showHiddenFilesItem.isChecked = showHiddenFiles
    }

    private fun share() {
        shareFile(currentPath, MimeType.DIRECTORY)
    }

    private fun copyPath() {
        copyPath(currentPath)
    }

    private fun openInTerminal() {
        val path = currentPath
        if (path.isLinuxPath) {
            Terminal.open(path.toFile().path, requireContext())
        } else {
            // TODO
        }
    }

    override fun navigateTo(path: Path) {
        if (isVirtualList) {
            startActivity(FileListActivity.createViewIntent(path))
            requireActivity().finish()
            return
        }
        collapseSearchView()
        val state = layoutManager.onSaveInstanceState()
        viewModel.navigateTo(state!!, path)
    }

    override fun copyPath(path: Path) {
        clipboardManager.copyText(path.toUserFriendlyString(), requireContext())
    }

    override fun openInNewTask(path: Path) {
        val intent = FileListActivity.createViewIntent(path)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        startActivitySafe(intent)
    }

    private fun onPickOptionsChanged(pickOptions: PickOptions?) {
        val title = if (pickOptions == null) {
            getString(homeCategory?.titleRes ?: R.string.file_list_title)
        } else {
            val count = if (pickOptions.allowMultiple) Int.MAX_VALUE else 1
            when (pickOptions.mode) {
                PickOptions.Mode.OPEN_FILE ->
                    getQuantityString(R.plurals.file_list_title_open_file, count)
                PickOptions.Mode.CREATE_FILE -> getString(R.string.file_list_title_create_file)
                PickOptions.Mode.OPEN_DIRECTORY ->
                    getQuantityString(R.plurals.file_list_title_open_directory, count)
            }
        }
        requireActivity().title = title
        pickOptions?.label?.let { binding.toolbar.subtitle = it }
        updateSelectAllMenuItem()
        updateOverlayToolbar()
        updateBottomToolbar()
        adapter.pickOptions = pickOptions
    }

    private fun updateSelectAllMenuItem() {
        if (!this::menuBinding.isInitialized) {
            return
        }
        val pickOptions = viewModel.pickOptions
        menuBinding.selectAllItem.isVisible = pickOptions == null || pickOptions.allowMultiple
    }

    private fun pickFiles(files: FileItemSet) {
        pickPaths(files.mapTo(linkedSetOf()) { it.path })
    }

    // The provider never creates a file (see FileProvider.openLocal): another app gets the URI of a file that exists.
    private fun createDocumentAndPick(path: Path) {
        if (isOwnStart) {
            pickPaths(linkedSetOf(path))
            return
        }
        if (requireContext().isAppPrivatePath(path)) {
            showToast(R.string.file_list_pick_private)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Files.createFile(path) }
            } catch (e: IOException) {
                showToast(getString(R.string.file_job_create_error_message_format, path.fileName.toString(), e.toString()))
                return@launch
            }
            pickPaths(linkedSetOf(path))
        }
    }

    private fun pickPaths(paths: LinkedHashSet<Path>) {
        // The user can browse anywhere from a start folder: never hand private storage to another app.
        if (!isOwnStart && paths.any { requireContext().isAppPrivatePath(it) }) {
            showToast(R.string.file_list_pick_private)
            return
        }
        val intent = Intent().apply {
            val pickOptions = viewModel.pickOptions!!
            if (paths.size == 1) {
                val path = paths.single()
                data = path.fileProviderUri
                extraPath = path
            } else {
                val mimeTypes = pickOptions.mimeTypes.map { it.value }
                val items = paths.map { ClipData.Item(it.fileProviderUri) }
                clipData = ClipData::class.create(null, mimeTypes, items)
                extraPathList = paths.toList()
            }
            var flags =
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            if (!pickOptions.readOnly) {
                flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            }
            addFlags(flags)
        }
        requireActivity().run {
            setResult(Activity.RESULT_OK, intent)
            finish()
        }
    }

    private fun onSelectedFilesChanged(files: FileItemSet) {
        adapter.replaceSelectedFiles(files)
        updateOverlayToolbar()
    }

    private fun updateOverlayToolbar() {
        val files = viewModel.selectedFiles
        if (files.isEmpty()) {
            if (preserveSelectionModeOnClear && overlayActionMode.isActive) {
                adapter.isSelectionModeActive = true
                overlayActionMode.title = getString(R.string.file_list_select_title_format, 0)
                val pickOptions = viewModel.pickOptions
                overlayActionMode.menu.findItem(R.id.action_select_all)?.apply {
                    isVisible = pickOptions?.allowMultiple ?: true
                    setTitle(R.string.select_all)
                }
                updateSelectionBar(null)
                return
            }
            adapter.isSelectionModeActive = false
            updateSelectionBar(null)
            if (overlayActionMode.isActive) {
                overlayActionMode.finish()
            }
            return
        }
        adapter.isSelectionModeActive = true
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            overlayActionMode.title = getString(R.string.file_list_select_title_format, files.size)
            overlayActionMode.setMenuResource(R.menu.file_list_pick)
            val menu = overlayActionMode.menu
            val isOpen = when (pickOptions.mode) {
                PickOptions.Mode.OPEN_FILE, PickOptions.Mode.OPEN_DIRECTORY -> true
                PickOptions.Mode.CREATE_FILE -> false
            }
            menu.findItem(R.id.action_open).isVisible = isOpen
            menu.findItem(R.id.action_create).isVisible = !isOpen
            menu.findItem(R.id.action_select_all).isVisible = pickOptions.allowMultiple
        } else {
            overlayActionMode.title = getString(R.string.file_list_select_title_format, files.size)
            overlayActionMode.setMenuResource(R.menu.file_list_select)
            val menu = overlayActionMode.menu
            // The selection bar hid these last time; start from visible, the rules below decide.
            SELECTION_BAR_ACTIONS.forEach { (_, itemId) -> menu.findItem(itemId).isVisible = true }
            menu.findItem(R.id.action_folder_color).isVisible = files.all { it.canSetFolderColor }
            menu.findItem(R.id.action_blip).isVisible = isInternalStoragePath(currentPath) && files.all {
                it.path.isLinuxPath && !it.path.isArchivePath
            }
            val isAnyFileReadOnly = files.any { it.path.fileSystem.isReadOnly }
            menu.findItem(R.id.action_cut).isVisible = false
            val areAllFilesArchivePaths = files.all { it.path.isArchivePath }
            val isAnyFileArchivePath = files.any { it.path.isArchivePath }
            menu.findItem(R.id.action_move_to).isVisible =
                !isAnyFileReadOnly && !isAnyFileArchivePath
            menu.findItem(R.id.action_copy_to).isVisible = false
            // Only plain local files: a symbolic link would leave its target unprotected.
            menu.findItem(R.id.action_move_to_vault).apply {
                isVisible = !isAnyFileReadOnly &&
                    files.all { it.path.isLinuxPath && it.attributesNoFollowLinks.isRegularFile }
                setTitle(R.string.selection_lock)
            }
            menu.findItem(R.id.action_rename).isVisible = !isAnyFileReadOnly && !isAnyFileArchivePath
            menu.findItem(R.id.action_copy)
                .setIcon(
                    if (areAllFilesArchivePaths) {
                        R.drawable.extract_icon_control_normal_24dp
                    } else {
                        R.drawable.copy_icon_control_normal_24dp
                    }
                )
                .setTitle(
                    if (areAllFilesArchivePaths) {
                        R.string.file_list_select_action_extract
                    } else {
                        R.string.copy
                    }
                )
            menu.findItem(R.id.action_delete).isVisible = !isAnyFileReadOnly
            menu.findItem(R.id.action_paste_image_settings).isVisible = EditRecipeClipboard.load() != null
            val areAllFilesArchiveFiles = files.all { it.isArchiveFile }
            menu.findItem(R.id.action_extract).isVisible = areAllFilesArchiveFiles
            val isCurrentPathReadOnly = viewModel.currentPath.fileSystem.isReadOnly
            menu.findItem(R.id.action_archive).isVisible = !isCurrentPathReadOnly
        }
        updateSelectionBar(if (pickOptions == null) overlayActionMode.menu else null)
        if (!overlayActionMode.isActive) {
            binding.appBarLayout.setExpanded(true)
            pinToolbar(true)
            binding.appBarLayout.addOnOffsetChangedListener(
                AppBarLayoutExpandHackListener(binding.recyclerView)
            )
            overlayActionMode.start(object : ToolbarActionMode.Callback {
                override fun onToolbarActionModeMenuItemClicked(
                    toolbarActionMode: ToolbarActionMode,
                    item: MenuItem
                ): Boolean = onOverlayActionModeMenuItemClicked(item)

                override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                    onOverlayActionModeFinished()
                }
            })
        }
    }

    private fun styleSelectionMoreMenu(menu: MenuBuilder) {
        val context = requireContext()
        for (index in 0 until menu.size()) {
            val item = menu.getItem(index)
            val color = when (item.itemId) {
                R.id.action_blip -> android.graphics.Color.parseColor("#B56AF7")
                R.id.action_delete -> android.graphics.Color.RED
                else -> continue
            }
            item.title = android.text.SpannableString(item.title).apply {
                setSpan(
                    android.text.style.ForegroundColorSpan(color),
                    0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            item.icon?.mutate()?.setTint(color)
        }
    }

    // The main selection actions move from the top toolbar to a labeled bar at the bottom; the
    // menu stays the single source of truth for which actions apply.
    private fun updateSelectionBar(menu: Menu?) {
        val selectionBar = requireView().findViewById<ViewGroup>(R.id.selectionBar)
        if (menu == null) {
            selectionMoreMenu = null
        } else {
            val snapshot = MenuBuilder(requireContext())
            for (index in 0 until menu.size()) {
                val item = menu.getItem(index)
                if (item.isVisible && item.itemId != R.id.action_cut &&
                    item.itemId != R.id.action_copy && item.itemId != R.id.action_move_to &&
                    (item.itemId != R.id.action_share || !isInternalStoragePath(currentPath)) &&
                    item.itemId != R.id.action_select_all) {
                    snapshot.add(item.groupId, item.itemId, item.order, item.title).apply {
                        icon = item.icon ?: if (isInternalStoragePath(currentPath)) {
                            when (item.itemId) {
                                R.id.action_archive -> requireContext().getDrawable(R.drawable.archive_icon_white_24dp)
                                R.id.action_rename -> requireContext().getDrawable(R.drawable.edit_icon)
                                R.id.action_copy_to -> requireContext().getDrawable(R.drawable.copy_icon_control_normal_24dp)
                                R.id.action_folder_color -> requireContext().getDrawable(R.drawable.palette_icon_white_24dp)
                                else -> null
                            }
                        } else null
                        isEnabled = item.isEnabled
                    }
                }
            }
            snapshot.setCallback(object : MenuBuilder.Callback {
                override fun onMenuItemSelected(builder: MenuBuilder, item: MenuItem): Boolean =
                    onOverlayActionModeMenuItemClicked(item)
                override fun onMenuModeChange(builder: MenuBuilder) {}
            })
            if (isInternalStoragePath(currentPath)) styleSelectionMoreMenu(snapshot)
            selectionMoreMenu = snapshot
        }
        val isInternalStorage = isInternalStoragePath(currentPath)
        val selectionActions = if (isInternalStorage) SELECTION_BAR_ACTIONS else SELECTION_BAR_ACTIONS.take(2)
        val hasPrimaryActions = menu != null && selectionActions.any { (_, itemId) ->
            menu.findItem(itemId)?.isVisible == true
        }
        val hasMoreActions = selectionMoreMenu?.size()?.let { it > 0 } == true
        val shouldShowSelectionBar = hasPrimaryActions || hasMoreActions
        if (shouldShowSelectionBar && !selectionBar.isVisible) {
            // Slides up from the bottom edge instead of popping in.
            selectionBar.translationY = selectionBar.resources.displayMetrics.density * 72
            selectionBar.animate().translationY(0f).setDuration(220)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        selectionBar.isVisible = shouldShowSelectionBar
        binding.speedDialView.isVisible = !shouldShowSelectionBar && !isVirtualList
        updateMiniPlacement()
        if (menu == null || !shouldShowSelectionBar) {
            return
        }
        for ((buttonId, itemId) in selectionActions) {
            val item = menu.findItem(itemId)
            selectionBar.findViewById<MaterialButton>(buttonId).apply {
                isVisible = item.isVisible
                text = if (isInternalStorage) null else item.title
                contentDescription = item.title
                icon = item.icon
                if (isInternalStorage) {
                    gravity = Gravity.CENTER
                    iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                    iconPadding = 0
                }
                setOnClickListener { onOverlayActionModeMenuItemClicked(item) }
            }
            item.isVisible = false
        }
        selectionBar.findViewById<MaterialButton>(R.id.selectionMoreButton).apply {
            isVisible = hasMoreActions
            text = if (isInternalStorage) null else getString(R.string.file_list_selection_more)
            contentDescription = getString(R.string.file_list_selection_more)
            setIconResource(R.drawable.more_vertical_icon_white_24dp)
            if (isInternalStorage) {
                gravity = Gravity.CENTER
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = 0
            }
            setOnClickListener { showSelectionMoreMenu(it) }
        }
        if (!isInternalStorage) {
            selectionBar.findViewById<MaterialButton>(R.id.selectionBlipButton).apply {
                text = "Blip"
                contentDescription = "Send with Blip"
                setIconResource(R.drawable.send_icon_white_24dp)
                isVisible = viewModel.selectedFiles.all {
                    it.path.isLinuxPath && !it.path.isArchivePath
                }
                setOnClickListener { sendFilesViaBlip(viewModel.selectedFiles) }
            }
        }
        // Keep the selection count in the top bar and expose Select all as its only action.
        overlayActionMode.setMenuResource(0)
        overlayActionMode.setMenuResource(R.menu.file_list_select)
        for (index in 0 until overlayActionMode.menu.size()) {
            val item = overlayActionMode.menu.getItem(index)
            item.isVisible = item.itemId == R.id.action_select_all
        }
        overlayActionMode.menu.findItem(R.id.action_select_all).apply {
            val allSelected = adapter.areAllFilesSelected()
            setTitle(if (allSelected) R.string.unselect_all else R.string.select_all)
            if (isInternalStoragePath(currentPath)) {
                setIcon(R.drawable.select_all_internal_icon_24dp)
                icon?.mutate()?.setTint(requireContext().getColorByAttr(
                    com.google.android.material.R.attr.colorOnSurface
                ))
            } else {
                setIcon(R.drawable.select_all_icon_24dp)
                icon?.mutate()?.setTint(requireContext().getColorByAttr(
                    android.R.attr.colorAccent
                ))
            }
        }
    }

    // The toolbar's own overflow would open at the top of the screen, far from the thumb that tapped "More" at the
    // bottom. Overflow style also overlaps its anchor, so a y-offset of 0 on the button covers the selection bar on a
    // short landscape screen. Same menu and clicks, anchored to the bar, no overlap, growing upwards.
    @SuppressLint("RestrictedApi")
    private fun showSelectionMoreMenu(anchor: View) {
        val source = selectionMoreMenu ?: return
        val selectionBar = requireView().findViewById<View>(R.id.selectionBar)
        val snapshot = MenuBuilder(requireContext())
        for (index in 0 until source.size()) {
            val item = source.getItem(index)
            snapshot.add(item.groupId, item.itemId, item.order, item.title).apply {
                icon = item.icon
                isEnabled = item.isEnabled
            }
        }
        snapshot.setCallback(object : MenuBuilder.Callback {
            override fun onMenuItemSelected(builder: MenuBuilder, item: MenuItem): Boolean =
                onOverlayActionModeMenuItemClicked(item)
            override fun onMenuModeChange(builder: MenuBuilder) {}
        })
        SelectionMorePopup.show(snapshot, selectionBar, anchor)
    }

    private fun onOverlayActionModeMenuItemClicked(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_open -> {
                pickFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_new_folder -> {
                showCreateDirectoryDialog()
                true
            }
            R.id.action_create -> {
                confirmReplaceFile(viewModel.selectedFiles.single())
                true
            }
            R.id.action_cut -> {
                cutFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_copy -> {
                copyFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_folder_color -> {
                showFolderColorDialog(viewModel.selectedFiles)
                true
            }
            R.id.action_blip -> {
                sendFilesViaBlip(viewModel.selectedFiles)
                true
            }
            R.id.action_rename -> {
                val files = viewModel.selectedFiles
                if (files.size == 1) {
                    showRenameFileDialog(files.single())
                } else {
                    val inListOrder = files.sortedWith(viewModel.sortOptions.createComparator())
                    BatchRenameDialogFragment.show(fileItemSetOf(*inListOrder.toTypedArray()), this)
                }
                viewModel.selectFiles(files, false)
                true
            }
            R.id.action_copy_to -> {
                transferFilesTo(viewModel.selectedFiles, true)
                true
            }
            R.id.action_move_to -> {
                transferFilesTo(viewModel.selectedFiles, false)
                true
            }
            R.id.action_move_to_vault -> {
                confirmMoveToVault(viewModel.selectedFiles)
                true
            }
            R.id.action_delete -> {
                confirmDeleteFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_extract -> {
                extractFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_archive -> {
                showCreateArchiveDialog(viewModel.selectedFiles)
                true
            }
            R.id.action_share -> {
                shareFiles(viewModel.selectedFiles)
                true
            }
            R.id.action_paste_image_settings -> {
                val recipe = EditRecipeClipboard.load()
                if (recipe != null) {
                    val files = viewModel.selectedFiles
                    val targets = files.map { file ->
                        val path = file.path
                        RecipeBatchTarget(
                            file.name,
                            path.takeIf { it.isLinuxPath && !it.isArchivePath }?.toFile()
                        )
                    }
                    showRecipePasteDialog(targets, recipe, showExportChoice = true) {
                        viewModel.selectFiles(files, false)
                    }
                }
                true
            }
            R.id.action_select_all -> {
                selectAllFiles()
                true
            }
            else -> false
        }

    private fun onOverlayActionModeFinished() {
        pinToolbar(false)
        adapter.isSelectionModeActive = false
        viewModel.clearSelectedFiles()
    }

    // A landscape phone scrolls the toolbar away (values-land); during a selection it holds the count and Close, so
    // it stays (A15 landscape, rc1b: "2 selected" was scrolled off screen).
    private fun pinToolbar(pinned: Boolean) {
        val bar = binding.toolbar.parent as View
        val params = bar.layoutParams as AppBarLayout.LayoutParams
        params.scrollFlags = if (pinned) 0 else resources.getInteger(R.integer.file_list_toolbar_scroll_flags)
        bar.layoutParams = params
    }

    private fun confirmReplaceFile(file: FileItem, setFileName: Boolean = true) {
        if (setFileName) {
            val fileName = file.name
            binding.bottomCreateFileNameEdit.setText(fileName)
            binding.bottomCreateFileNameEdit.setSelection(
                0, fileName.asFileName().baseName.length
            )
        }
        ConfirmReplaceFileDialogFragment.show(file, this)
    }

    override fun replaceFile(file: FileItem) {
        pickFiles(fileItemSetOf(file))
    }

    private fun cutFiles(files: FileItemSet) {
        viewModel.addToPasteState(false, files)
        viewModel.selectFiles(files, false)
    }

    private fun copyFiles(files: FileItemSet) {
        viewModel.addToPasteState(true, files)
        viewModel.selectFiles(files, false)
    }

    private fun transferFilesTo(files: FileItemSet, copy: Boolean) {
        pendingTransfer = copy to makePathListForJob(files)
        viewModel.selectFiles(files, false)
        pickTransferTargetLauncher.launch(viewModel.currentPath)
    }

    private fun onTransferTargetPicked(target: Path?) {
        val (copy, paths) = pendingTransfer ?: return
        pendingTransfer = null
        target ?: return
        if (copy) {
            FileJobService.copy(paths, target, requireContext())
        } else {
            FileJobService.move(paths, target, requireContext())
        }
    }

    override fun transferFileTo(file: FileItem, copy: Boolean) {
        transferFilesTo(fileItemSetOf(file), copy)
    }

    private fun confirmDeleteFiles(files: FileItemSet) {
        ConfirmDeleteFilesDialogFragment.show(files, this)
    }

    override fun deleteFiles(files: FileItemSet, permanently: Boolean) {
        FileJobService.delete(makePathListForJob(files), requireContext(), permanently)
        viewModel.selectFiles(files, false)
    }

    private fun confirmMoveToVault(files: FileItemSet) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_move_title)
            .setMessage(
                requireContext().getQuantityString(
                    R.plurals.vault_move_message_format, files.size, files.size
                )
            )
            .setPositiveButton(R.string.vault_move_confirm_action) { _, _ ->
                FileJobService.moveToVault(makePathListForJob(files), requireContext())
                viewModel.selectFiles(files, false)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun extractFiles(files: FileItemSet) {
        copyFiles(files.mapTo(fileItemSetOf()) { it.createDummyArchiveRoot() })
        viewModel.selectFiles(files, false)
    }

    private fun showCreateArchiveDialog(files: FileItemSet) {
        CreateArchiveDialogFragment.show(files, this)
    }

    override fun archive(
        files: FileItemSet,
        name: String,
        format: Int,
        filter: Int,
        password: String?
    ) {
        val archiveFile = viewModel.currentPath.resolve(name)
        FileJobService.archive(
            makePathListForJob(files), archiveFile, format, filter, password, requireContext()
        )
        viewModel.selectFiles(files, false)
    }

    private fun shareFiles(files: FileItemSet) {
        shareFiles(files.map { it.path }, files.map { it.mimeType })
        viewModel.selectFiles(files, false)
    }

    private fun sendFilesViaBlip(files: FileItemSet) {
        if (files.isEmpty() || files.any { !it.path.isLinuxPath || it.path.isArchivePath }) return
        val intent = files.map { it.path.fileProviderUri }
            .createSendStreamIntent(files.map { it.mimeType })
            .setPackage(BLIP_PACKAGE)
        if (intent.resolveActivity(requireContext().packageManager) == null) {
            android.widget.Toast.makeText(
                requireContext(), "Blip is not installed or cannot receive these items",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        startActivitySafe(intent)
        viewModel.selectFiles(files, false)
    }

    private fun selectAllFiles() {
        if (adapter.areAllFilesSelected()) {
            // Keep the selection toolbar alive so Select All can be used again without
            // forcing the user to long-press a file just to re-enter selection mode.
            preserveSelectionModeOnClear = true
            try {
                adapter.unselectAllFiles()
            } finally {
                preserveSelectionModeOnClear = false
            }
        } else {
            adapter.selectAllFiles()
        }
    }

    private fun onPasteStateChanged(pasteState: PasteState) {
        updateBottomToolbar()
    }

    private fun updateBottomToolbar() {
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            bottomActionMode.setMenuResource(R.menu.file_list_pick_bottom)
            val menu = bottomActionMode.menu
            when (pickOptions.mode) {
                PickOptions.Mode.CREATE_FILE -> {
                    bottomActionMode.title = null
                    binding.bottomCreateFileNameEdit.isVisible = true
                    val createMenuItem = menu.findItem(R.id.action_create)
                    binding.bottomCreateFileNameEdit.setOnEditorConfirmActionListener {
                        onBottomActionModeMenuItemClicked(createMenuItem)
                    }
                    if (!viewModel.isCreateFileNameEditInitialized) {
                        val fileName = pickOptions.fileName!!
                        binding.bottomCreateFileNameEdit.setText(fileName)
                        binding.bottomCreateFileNameEdit.setSelection(
                            0, fileName.asFileName().baseName.length
                        )
                        binding.bottomCreateFileNameEdit.requestFocus()
                        viewModel.isCreateFileNameEditInitialized = true
                    }
                    menu.findItem(R.id.action_open).isVisible = false
                    menu.findItem(R.id.action_new_folder).isVisible = false
                    createMenuItem.isVisible = true
                }
                PickOptions.Mode.OPEN_DIRECTORY -> {
                    val path = viewModel.currentPath
                    val navigationRoot = NavigationRootMapLiveData.valueCompat[path]
                    val name = navigationRoot?.getName(requireContext()) ?: path.name
                    bottomActionMode.title =
                        getString(R.string.file_list_open_current_directory_format, name)
                    binding.bottomCreateFileNameEdit.isVisible = false
                    menu.findItem(R.id.action_open).apply {
                        isVisible = true
                        title = pickOptions.label ?: "Move here"
                    }
                    menu.findItem(R.id.action_new_folder).isVisible = true
                    menu.findItem(R.id.action_create).isVisible = false
                }
                else -> {
                    if (bottomActionMode.isActive) {
                        bottomActionMode.finish()
                    }
                    return
                }
            }
        } else {
            val pasteState = viewModel.pasteState
            val files = pasteState.files
            if (files.isEmpty()) {
                if (bottomActionMode.isActive) {
                    bottomActionMode.finish()
                }
                return
            }
            val areAllFilesArchivePaths = files.all { it.path.isArchivePath }
            bottomActionMode.title = getString(
                if (pasteState.copy) {
                    if (areAllFilesArchivePaths) {
                        R.string.file_list_paste_extract_title_format
                    } else {
                        R.string.file_list_paste_copy_title_format
                    }
                } else {
                    R.string.file_list_paste_move_title_format
                }, files.size
            )
            binding.bottomCreateFileNameEdit.isVisible = false
            bottomActionMode.setMenuResource(R.menu.file_list_paste)
            val isCurrentPathReadOnly = viewModel.currentPath.fileSystem.isReadOnly
            bottomActionMode.menu.findItem(R.id.action_paste)
                .setTitle(
                    when {
                        areAllFilesArchivePaths -> R.string.file_list_paste_action_extract_here
                        pasteState.copy -> R.string.file_list_paste_action_copy_here
                        else -> R.string.file_list_paste_action_move_here
                    }
                )
                .isEnabled = !isCurrentPathReadOnly
        }
        if (!bottomActionMode.isActive) {
            bottomActionMode.start(object : ToolbarActionMode.Callback {
                override fun onToolbarNavigationIconClicked(toolbarActionMode: ToolbarActionMode) {
                    onBottomToolbarNavigationIconClicked()
                }

                override fun onToolbarActionModeMenuItemClicked(
                    toolbarActionMode: ToolbarActionMode,
                    item: MenuItem
                ): Boolean = onBottomActionModeMenuItemClicked(item)

                override fun onToolbarActionModeFinished(toolbarActionMode: ToolbarActionMode) {
                    onBottomActionModeFinished()
                }
            })
        }
    }

    private fun onBottomToolbarNavigationIconClicked() {
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            requireActivity().finish()
        } else {
            bottomActionMode.finish()
        }
    }

    private fun onBottomActionModeMenuItemClicked(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_open -> {
                pickPaths(linkedSetOf(viewModel.currentPath))
                true
            }
            R.id.action_create -> {
                val fileName = binding.bottomCreateFileNameEdit.text.toString()
                if (fileName.isEmpty()) {
                    showToast(R.string.file_list_create_file_name_error_empty)
                } else if (fileName.asFileNameOrNull() == null) {
                    showToast(R.string.file_list_create_file_name_error_invalid)
                } else {
                    val file = getFileWithName(fileName)
                    if (file != null) {
                        confirmReplaceFile(file, false)
                    } else {
                        val path = viewModel.currentPath.resolve(fileName)
                        createDocumentAndPick(path)
                    }
                }
                true
            }
            R.id.action_paste -> {
                pasteFiles(currentPath)
                true
            }
            else -> false
        }

    private fun onBottomActionModeFinished() {
        val pickOptions = viewModel.pickOptions
        if (pickOptions == null) {
            viewModel.clearPasteState()
        }
    }

    private fun pasteFiles(targetDirectory: Path) {
        val pasteState = viewModel.pasteState
        if (viewModel.pasteState.copy) {
            FileJobService.copy(
                makePathListForJob(pasteState.files), targetDirectory, requireContext()
            )
        } else {
            FileJobService.move(
                makePathListForJob(pasteState.files), targetDirectory, requireContext()
            )
        }
        viewModel.clearPasteState()
    }

    private fun makePathListForJob(files: FileItemSet): List<Path> =
        files.map { it.path }.sortedBy { it.toUri() }

    private fun onFileNameEllipsizeChanged(fileNameEllipsize: TextUtils.TruncateAt) {
        adapter.nameEllipsize = fileNameEllipsize
    }

    override fun showFolderColorDialog(files: Collection<FileItem>) {
        FolderColorDialogFragment.show(files, this)
    }

    override fun clearSelectedFiles() {
        viewModel.clearSelectedFiles()
    }

    override fun selectFile(file: FileItem, selected: Boolean) {
        viewModel.selectFile(file, selected)
    }

    override fun selectFiles(files: FileItemSet, selected: Boolean) {
        viewModel.selectFiles(files, selected)
    }

    override fun openFile(file: FileItem) {
        val pickOptions = viewModel.pickOptions
        if (pickOptions != null) {
            if (file.attributes.isDirectory) {
                navigateTo(file.path)
            } else {
                when (pickOptions.mode) {
                    PickOptions.Mode.OPEN_FILE -> pickFiles(fileItemSetOf(file))
                    PickOptions.Mode.CREATE_FILE -> confirmReplaceFile(file)
                    PickOptions.Mode.OPEN_DIRECTORY -> {}
                }
            }
            return
        }
        if (file.mimeType.isApk) {
            openApk(file)
            return
        }
        if (file.isListable) {
            openListable(file.listablePath)
            return
        }
        openFileWithIntent(file, false)
    }

    private fun openApk(file: FileItem) {
        if (!file.isListable) {
            installApk(file)
            return
        }
        when (Settings.OPEN_APK_DEFAULT_ACTION.valueCompat) {
            OpenApkDefaultAction.INSTALL -> installApk(file)
            OpenApkDefaultAction.VIEW -> viewApk(file)
            OpenApkDefaultAction.ASK -> OpenApkDialogFragment.show(file, this)
        }
    }

    override fun installApk(file: FileItem) {
        val path = file.path
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (!path.isArchivePath) path.fileProviderUri else null
        } else {
            // PackageInstaller only supports file URI before N.
            if (path.isLinuxPath) Uri.fromFile(path.toFile()) else null
        }
        if (uri != null) {
            startActivitySafe(uri.createInstallPackageIntent())
        } else {
            FileJobService.installApk(path, requireContext())
        }
    }

    override fun viewApk(file: FileItem) {
        openListable(file.listablePath)
    }

    // From a home category the file list opens on top of it, so back returns to the category list.
    private fun openListable(path: Path) {
        if (isVirtualList) {
            startActivity(FileListActivity.createViewIntent(path))
        } else {
            navigateTo(path)
        }
    }

    override fun openFileWith(file: FileItem) {
        openFileWithIntent(file, true)
    }

    private fun openFileWithIntent(file: FileItem, withChooser: Boolean) {
        val path = file.path
        val mimeType = file.mimeType
        if (path.isArchivePath) {
            FileJobService.open(path, mimeType, withChooser, requireContext())
        } else {
            val intent = path.fileProviderUri.createViewIntent(mimeType)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                .apply {
                    extraPath = path
                    // Token only after the intent is explicit. The chooser and other image apps must not see it.
                    if (!withChooser && mimeType.isImage) {
                        setClass(requireContext(), ImageViewerActivity::class.java)
                    }
                    if (!withChooser && mimeType.isTextEditorType()) {
                        setClass(requireContext(), TextEditorInternalActivity::class.java)
                    }
                    maybeAddImageViewerActivityExtras(this, path, mimeType)
                    if (!withChooser) maybeAddAudioPlayerActivityExtras(this, path, mimeType)
                    if (!withChooser) maybeAddVideoPlayerActivityExtras(this, path, mimeType)
                    // PDFs open in Ordo's own viewer; "Open with" still offers every other app.
                    if (!withChooser && mimeType.value == "application/pdf") {
                        setClass(requireContext(), PdfViewerActivity::class.java)
                    } else if (!withChooser && mimeType.isPlayableAudio) {
                        setClass(requireContext(), AudioPlayerActivity::class.java)
                    } else if (!withChooser && mimeType.isVideo) {
                        setClass(requireContext(), VideoPlayerActivity::class.java)
                    }
                }
                .let {
                    if (withChooser) {
                        val initialIntents = mutableListOf(
                            EditFileActivity::class.createIntent()
                                .putArgs(EditFileActivity.Args(path, mimeType)),
                            OpenFileAsDialogActivity::class.createIntent()
                                .putArgs(OpenFileAsDialogFragment.Args(path))
                        )
                        // The system chooser shows only the first two extra entries (MAX_EXTRA_INITIAL_INTENTS):
                        // for a text file Ordo's editor takes Edit's place (Edit's own chooser offered the editor too).
                        if (mimeType.isTextEditorType()) {
                            initialIntents[0] =
                                Intent(it).setClass(requireContext(), TextEditorInternalActivity::class.java)
                        }
                        it.withChooser(*initialIntents.toTypedArray())
                            .withoutExportedTextEditor(requireContext())
                    } else {
                        it
                    }
                }
            startActivitySafe(intent)
        }
    }

    private fun maybeAddImageViewerActivityExtras(intent: Intent, path: Path, mimeType: MimeType) {
        if (!mimeType.isImage) {
            return
        }
        var paths = mutableListOf<Path>()
        // We need the ordered list from our adapter instead of the list from FileListLiveData.
        for (index in 0..<adapter.itemCount) {
            val file = adapter.getItem(index)
            val filePath = file.path
            if (file.mimeType.isImage || filePath == path) {
                paths.add(filePath)
            }
        }
        var position = paths.indexOf(path)
        if (position == -1) {
            return
        }
        // HACK: Don't send too many paths to avoid TransactionTooLargeException.
        if (paths.size > IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX) {
            val start = (position - IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX / 2)
                .coerceIn(0, paths.size - IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX)
            paths = paths.subList(start, start + IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX)
            position -= start
        }
        ImageViewerActivity.putExtras(intent, paths, position)
    }

    private fun maybeAddAudioPlayerActivityExtras(intent: Intent, path: Path, mimeType: MimeType) {
        if (!mimeType.isPlayableAudio) return
        val audioPaths = buildList {
            for (index in 0..<adapter.itemCount) {
                val file = adapter.getItem(index)
                if (file.mimeType.isPlayableAudio) add(file.path)
            }
        }
        val queue = audioQueue(audioPaths, path) ?: return
        AudioPlayerActivity.putExtras(intent, queue.paths, queue.startIndex)
    }

    // The folder's videos in the list's order, cut like the music queue; formats ExoPlayer cannot play still open
    // here and get the player's "open with another app".
    private fun maybeAddVideoPlayerActivityExtras(intent: Intent, path: Path, mimeType: MimeType) {
        if (!mimeType.isVideo) return
        val videoPaths = buildList {
            for (index in 0..<adapter.itemCount) {
                val file = adapter.getItem(index)
                if (file.mimeType.isVideo) add(file.path)
            }
        }
        val queue = audioQueue(videoPaths, path) ?: return
        VideoPlayerActivity.putExtras(intent, queue.paths, queue.startIndex)
    }

    override fun cutFile(file: FileItem) {
        cutFiles(fileItemSetOf(file))
    }

    override fun copyFile(file: FileItem) {
        copyFiles(fileItemSetOf(file))
    }

    override fun confirmDeleteFile(file: FileItem) {
        confirmDeleteFiles(fileItemSetOf(file))
    }

    override fun renameFiles(renames: List<Pair<FileItem, String>>) {
        for ((file, newName) in renames) {
            if (newName != file.name) {
                FileJobService.rename(file.path, newName, requireContext())
            }
        }
    }

    override fun showRenameFileDialog(file: FileItem) {
        RenameFileDialogFragment.show(file, this)
    }

    override fun hasFileWithName(name: String): Boolean = getFileWithName(name) != null

    override fun fileNames(): List<String> {
        val fileListData = viewModel.fileListStateful
        return if (fileListData is Success) fileListData.value.map { it.name } else emptyList()
    }

    private fun getFileWithName(name: String): FileItem? {
        val fileListData = viewModel.fileListStateful
        if (fileListData !is Success) {
            return null
        }
        return fileListData.value.find { it.name == name }
    }

    override fun renameFile(file: FileItem, newName: String) {
        FileJobService.rename(file.path, newName, requireContext())
        viewModel.selectFile(file, false)
    }

    override fun extractFile(file: FileItem) {
        copyFile(file.createDummyArchiveRoot())
    }

    override fun showCreateArchiveDialog(file: FileItem) {
        showCreateArchiveDialog(fileItemSetOf(file))
    }

    override fun shareFile(file: FileItem) {
        shareFile(file.path, file.mimeType)
    }

    private fun shareFile(path: Path, mimeType: MimeType) {
        shareFiles(listOf(path), listOf(mimeType))
    }

    private fun shareFiles(paths: List<Path>, mimeTypes: List<MimeType>) {
        // The provider refuses archive entries: a job copies them to the open cache and shares the copy.
        if (paths.any { it.isArchivePath }) {
            FileJobService.share(paths, mimeTypes, requireContext())
            return
        }
        val uris = paths.map { it.fileProviderUri }
        val intent = uris.createSendStreamIntent(mimeTypes)
            .withChooser()
        startActivitySafe(intent)
    }

    override fun copyPath(file: FileItem) {
        copyPath(file.path)
    }

    override fun addBookmark(file: FileItem) {
        addBookmark(file.path)
    }

    private fun addBookmark() {
        addBookmark(currentPath)
    }

    private fun addBookmark(path: Path) {
        BookmarkDirectories.add(BookmarkDirectory(null, path))
        showToast(R.string.file_add_bookmark_success)
    }

    override fun createShortcut(file: FileItem) {
        createShortcut(file.path, file.mimeType)
    }

    private fun createShortcut() {
        createShortcut(currentPath, MimeType.DIRECTORY)
    }

    private fun createShortcut(path: Path, mimeType: MimeType) {
        val context = requireContext()
        val isDirectory = mimeType == MimeType.DIRECTORY
        val shortcutInfo = ShortcutInfoCompat.Builder(context, path.toString())
            .setShortLabel(path.name)
            .setIntent(
                if (isDirectory) {
                    // The shortcut leaves the process: it must not carry a stamp, see FileListOrigin and createLaunchIntent.
                    FileListActivity.createLaunchIntent(path)
                        .setAction(Intent.ACTION_VIEW)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                } else {
                    OpenFileActivity.createIntent(path, mimeType)
                }
            )
            .setIcon(
                IconCompat.createWithResource(
                    context, if (isDirectory) {
                        R.mipmap.directory_shortcut_icon
                    } else {
                        R.mipmap.file_shortcut_icon
                    }
                )
            )
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, null)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            showToast(R.string.shortcut_created)
        }
    }

    override fun showPropertiesDialog(file: FileItem) {
        FilePropertiesDialogFragment.show(file, this)
    }

    private fun showCreateFileDialog() {
        CreateFileDialogFragment.show(this)
    }

    override fun createFile(name: String) {
        val path = currentPath.resolve(name)
        FileJobService.create(path, false, requireContext())
    }

    private fun showCreateDirectoryDialog() {
        CreateDirectoryDialogFragment.show(this)
    }

    override fun createDirectory(name: String) {
        val path = currentPath.resolve(name)
        FileJobService.create(path, true, requireContext())
    }

    override val currentPath: Path
        get() = viewModel.currentPath

    override fun navigateToRoot(path: Path) {
        if (isVirtualList) {
            startActivity(FileListActivity.createViewIntent(path))
            requireActivity().finish()
            return
        }
        collapseSearchView()
        viewModel.resetTo(path)
    }

    override fun navigateToDefaultRoot() {
        navigateToRoot(Settings.FILE_LIST_DEFAULT_DIRECTORY.valueCompat)
    }

    override fun observeCurrentPath(owner: LifecycleOwner, observer: (Path) -> Unit) {
        viewModel.currentPathLiveData.observe(owner, observer)
    }

    override fun closeNavigationDrawer() {
        binding.drawerLayout?.closeDrawer(GravityCompat.START)
    }

    private fun ensureStorageAccess() {
        if (viewModel.isStorageAccessRequested) {
            return
        }
        if (Environment::class.supportsExternalStorageManager()) {
            if (!Environment.isExternalStorageManager()) {
                ShowRequestAllFilesAccessRationaleDialogFragment.show(this)
                viewModel.isStorageAccessRequested = true
            }
        } else if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (shouldShowRequestPermissionRationale(
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                )) {
                ShowRequestStoragePermissionRationaleDialogFragment.show(this)
            } else {
                requestStoragePermission()
            }
            viewModel.isStorageAccessRequested = true
        }
    }

    override fun onShowRequestAllFilesAccessRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestAllFilesAccess()
        } else {
            viewModel.isStorageAccessRequested = false
            // This isn't an onActivityResult() callback so it's not delivered before calling
            // onResume(), and we need to do this manually.
            ensureNotificationPermission()
        }
    }

    private fun requestAllFilesAccess() {
        requestAllFilesAccessLauncher.launch(Unit)
    }

    private fun onRequestAllFilesAccessResult(isGranted: Boolean) {
        viewModel.isStorageAccessRequested = false
        if (isGranted) {
            refresh()
        }
    }

    override fun onShowRequestStoragePermissionRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestStoragePermission()
        } else {
            viewModel.isStorageAccessRequested = false
        }
    }

    private fun requestStoragePermission() {
        requestStoragePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun onRequestStoragePermissionResult(isGranted: Boolean) {
        if (isGranted) {
            viewModel.isStorageAccessRequested = false
            refresh()
        } else if (shouldShowRequestPermissionRationale(
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        )) {
            ShowRequestStoragePermissionRationaleDialogFragment.show(this)
        } else {
            ShowRequestStoragePermissionInSettingsRationaleDialogFragment.show(this)
        }
    }

    override fun onShowRequestStoragePermissionInSettingsRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestStoragePermissionInSettings()
        } else {
            viewModel.isStorageAccessRequested = false
        }
    }

    private fun requestStoragePermissionInSettings() {
        requestStoragePermissionInSettingsLauncher.launch(Unit)
    }

    private fun onRequestStoragePermissionInSettingsResult(isGranted: Boolean) {
        viewModel.isStorageAccessRequested = false
        if (isGranted) {
            refresh()
        }
    }

    private fun ensureNotificationPermission() {
        if (viewModel.isNotificationPermissionRequested) {
            return
        }
        // Picking a file for another app (an upload in the browser) needs no notifications; asking there is noise.
        if (viewModel.pickOptions != null) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
                // Asked once per installation. The flag used to live in the ViewModel only, so every folder opened
                // from the home screen asked again, and after "Don't allow" each of them showed a dialog.
                val preferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
                if (preferences.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)) {
                    return
                }
                preferences.edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true).apply()
                if (shouldShowRequestPermissionRationale(
                        android.Manifest.permission.POST_NOTIFICATIONS
                    )) {
                    ShowRequestNotificationPermissionRationaleDialogFragment.show(this)
                } else {
                    requestNotificationPermission()
                }
                viewModel.isNotificationPermissionRequested = true
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onShowRequestNotificationPermissionRationaleResult(shouldRequest: Boolean) {
        if (shouldRequest) {
            requestNotificationPermission()
        } else {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestNotificationPermission() {
        requestNotificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onRequestNotificationPermissionResult(isGranted: Boolean) {
        // "Don't allow" is an answer: no second question and no pointer to the settings after it. Jobs still run
        // without the permission, only their progress notification stays hidden.
        if (isGranted) {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onShowRequestNotificationPermissionInSettingsRationaleResult(
        shouldRequest: Boolean
    ) {
        if (shouldRequest) {
            requestNotificationPermissionInSettings()
        } else {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestNotificationPermissionInSettings() {
        requestNotificationPermissionInSettingsLauncher.launch(Unit)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onRequestNotificationPermissionInSettingsResult(isGranted: Boolean) {
        if (isGranted) {
            viewModel.isNotificationPermissionRequested = false
        }
    }

    companion object {
        private const val STATE_BACK_STOP_PATH = "back_stop_path"
        private const val KEY_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
        private const val STATE_TRANSFER_COPY = "transfer_copy"
        private const val STATE_CURRENT_PATH = "current_path"
        private const val STATE_SEARCH_QUERY = "search_query"
        private const val STATE_FOCUS_HANDLED = "focus_handled"
        private const val STATE_TRANSFER_PATHS = "transfer_paths"
        private val SELECTION_BAR_ACTIONS = listOf(
            R.id.selectionMoveButton to R.id.action_move_to,
            R.id.selectionCopyButton to R.id.action_copy,
            R.id.selectionBlipButton to R.id.action_share
        )
        private const val BLIP_PACKAGE = "net.blip.android"

        private const val ACTION_VIEW_DOWNLOADS =
            "me.zhanghai.android.files.intent.action.VIEW_DOWNLOADS"

        internal const val IMAGE_VIEWER_ACTIVITY_PATH_LIST_SIZE_MAX = 200
    }

    private class RequestAllFilesAccessContract : ActivityResultContract<Unit, Boolean>() {
        @RequiresApi(Build.VERSION_CODES.R)
        override fun createIntent(context: Context, input: Unit): Intent =
            Environment::class.createManageAppAllFilesAccessPermissionIntent(context.packageName)

        @RequiresApi(Build.VERSION_CODES.R)
        override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
            Environment.isExternalStorageManager()
    }

    private class RequestPermissionInSettingsContract(private val permissionName: String)
        : ActivityResultContract<Unit, Boolean>() {
        override fun createIntent(context: Context, input: Unit): Intent =
            Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )

        override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
            application.checkSelfPermissionCompat(permissionName) ==
                PackageManager.PERMISSION_GRANTED
    }

    @Parcelize
    class Args(val intent: Intent, val isOwnStart: Boolean = false) : ParcelableArgs

    private class Binding private constructor(
        val root: View,
        val drawerLayout: DrawerLayout? = null,
        val persistentDrawerLayout: PersistentDrawerLayout? = null,
        val persistentBarLayout: PersistentBarLayout,
        val appBarLayout: CoordinatorAppBarLayout,
        val toolbar: Toolbar,
        val overlayToolbar: Toolbar,
        val breadcrumbLayout: BreadcrumbLayout,
        val contentLayout: ViewGroup,
        val progress: View,
        val errorText: TextView,
        val emptyView: View,
        val swipeRefreshLayout: SwipeRefreshLayout,
        val recyclerView: RecyclerView,
        val bottomBarLayout: ViewGroup,
        val bottomToolbar: Toolbar,
        val bottomCreateFileNameEdit: EditText,
        val speedDialView: SpeedDialView
    ) {
        companion object {
            fun inflate(
                inflater: LayoutInflater,
                root: ViewGroup?,
                attachToRoot: Boolean
            ): Binding {
                val binding = FileListFragmentBinding.inflate(inflater, root, attachToRoot)
                val bindingRoot = binding.root
                val includeBinding = FileListFragmentIncludeBinding.bind(bindingRoot)
                val appBarBinding = FileListFragmentAppBarIncludeBinding.bind(bindingRoot)
                val contentBinding = FileListFragmentContentIncludeBinding.bind(bindingRoot)
                val bottomBarBinding = FileListFragmentBottomBarIncludeBinding.bind(bindingRoot)
                val speedDialBinding = FileListFragmentSpeedDialIncludeBinding.bind(bindingRoot)
                return Binding(
                    bindingRoot, includeBinding.drawerLayout, includeBinding.persistentDrawerLayout,
                    includeBinding.persistentBarLayout, appBarBinding.appBarLayout,
                    appBarBinding.toolbar, appBarBinding.overlayToolbar,
                    appBarBinding.breadcrumbLayout, contentBinding.contentLayout,
                    contentBinding.progress, contentBinding.errorText, contentBinding.emptyView,
                    contentBinding.swipeRefreshLayout, contentBinding.recyclerView,
                    bottomBarBinding.bottomBarLayout, bottomBarBinding.bottomToolbar,
                    bottomBarBinding.bottomCreateFileNameEdit, speedDialBinding.speedDialView
                )
            }
        }
    }

    private class MenuBinding private constructor(
        val menu: Menu,
        val searchItem: MenuItem,
        val viewSortItem: MenuItem,
        val viewListItem: MenuItem,
        val viewGridItem: MenuItem,
        val sizeSmallItem: MenuItem,
        val sizeMediumItem: MenuItem,
        val sizeLargeItem: MenuItem,
        val sortByNameItem: MenuItem,
        val sortByTypeItem: MenuItem,
        val sortBySizeItem: MenuItem,
        val sortByLastModifiedItem: MenuItem,
        val sortOrderAscendingItem: MenuItem,
        val sortDirectoriesFirstItem: MenuItem,
        val viewSortPathSpecificItem: MenuItem,
        val selectAllItem: MenuItem,
        val showHiddenFilesItem: MenuItem
    ) {
        companion object {
            fun inflate(menu: Menu, inflater: MenuInflater): MenuBinding {
                inflater.inflate(R.menu.file_list, menu)
                return MenuBinding(
                    menu, menu.findItem(R.id.action_search), menu.findItem(R.id.action_view_sort),
                    menu.findItem(R.id.action_view_list), menu.findItem(R.id.action_view_grid),
                    menu.findItem(R.id.action_size_small), menu.findItem(R.id.action_size_medium),
                    menu.findItem(R.id.action_size_large), menu.findItem(R.id.action_sort_by_name),
                    menu.findItem(R.id.action_sort_by_type), menu.findItem(R.id.action_sort_by_size),
                    menu.findItem(R.id.action_sort_by_last_modified),
                    menu.findItem(R.id.action_sort_order_ascending),
                    menu.findItem(R.id.action_sort_directories_first),
                    menu.findItem(R.id.action_view_sort_path_specific),
                    menu.findItem(R.id.action_select_all),
                    menu.findItem(R.id.action_show_hidden_files)
                )
            }
        }
    }
}