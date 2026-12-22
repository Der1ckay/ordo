/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.vault

import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.provider.OpenableColumns
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.ImageView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.TransitionManager
import coil.dispose
import coil.load
import coil.request.CachePolicy
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.transition.MaterialFadeThrough
import java.net.URI
import kotlin.math.abs
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.VaultFileItemBinding
import me.zhanghai.android.files.databinding.VaultFragmentBinding
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.asFileSize
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isPdf
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.home.setTintedCircleIcon
import me.zhanghai.android.files.ui.setUpRestoreDeleteBar
import me.zhanghai.android.files.ui.showRestoreDeleteBar
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.createSendStreamIntent
import me.zhanghai.android.files.util.withChooser
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.text.TextEditorInternalActivity
import me.zhanghai.android.files.viewer.text.isTextEditorType
import me.zhanghai.android.files.viewer.video.vault.VaultVideos

class VaultFragment : Fragment() {
    private val viewModel by viewModels<VaultViewModel>()

    private lateinit var binding: VaultFragmentBinding

    private var pendingPin: String? = null
    private var handlingPin = false

    private val adapter = Adapter()

    private var wasUnlocked: Boolean? = null
    private var allEntries: List<VaultEntry> = emptyList()
    private var currentPath = ""
    private var sectionNames: List<String> = emptyList()
    private var selectedFilter = "All"
    private var searchQuery = ""
    private var dragSelecting = false
    private val filters = listOf("All", "Photos", "Videos", "Documents", "Other")

    private val addFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val targetSection = currentPath.ifEmpty { VaultStore.DEFAULT_SECTION }
            viewLifecycleOwner.lifecycleScope.launch {
                val imported = withContext(Dispatchers.IO) {
                    var count = 0
                    uris.forEach { uri ->
                        try {
                            val name = requireContext().contentResolver.query(
                                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                            )?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            } ?: uri.lastPathSegment?.substringAfterLast(':') ?: "Imported file"
                            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                                val entry = Vault.store.add(name, input)
                                if (targetSection != VaultStore.DEFAULT_SECTION) {
                                    Vault.store.moveToSection(listOf(entry), targetSection)
                                }
                                count++
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    count
                }
                viewModel.reload()
                showToast("$imported file(s) added to Vault")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        @Suppress("DEPRECATION")
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        VaultFragmentBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        val vaultGridLayout = GridLayoutManager(activity, 3)
        binding.recyclerView.layoutManager = vaultGridLayout
        var lastZoomAt = 0L
        val zoomDetector = ScaleGestureDetector(activity, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastZoomAt < 90) return true
                val current = vaultGridLayout.spanCount
                val next = when {
                    detector.scaleFactor > 1.08f -> (current - 1).coerceAtLeast(2)
                    detector.scaleFactor < 0.92f -> (current + 1).coerceAtMost(6)
                    else -> current
                }
                if (next != current) {
                    vaultGridLayout.spanCount = next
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
                        val entry = adapter.entryAt(position) ?: return
                        if (entry.id !in viewModel.selectedIds) toggleSelection(entry, position)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragSelecting = false
                }
            }
        })
        binding.recyclerView.adapter = adapter
        binding.addFolderFab.setOnClickListener { showCreateSectionDialog() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBack()
                }
            })
        // Finger-tracked horizontal paging: short drags work, while vertical list scrolling stays untouched.
        binding.recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
            private val minimumSwipe = 28f * resources.displayMetrics.density
            private var downX = 0f
            private var downY = 0f
            private var horizontalSwipe = false

            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                if (viewModel.selectedIds.isNotEmpty()) return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        rv.animate().cancel()
                        downX = event.x
                        downY = event.y
                        horizontalSwipe = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (!horizontalSwipe && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.15f) {
                            horizontalSwipe = true
                            rv.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                }
                return horizontalSwipe
            }

            override fun onTouchEvent(rv: RecyclerView, event: MotionEvent) {
                val dx = event.x - downX
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> rv.translationX = dx * 0.45f
                    MotionEvent.ACTION_UP -> {
                        if (horizontalSwipe && abs(dx) >= minimumSwipe && abs(dx) > abs(event.y - downY) * 1.15f) {
                            val direction = if (dx < 0) 1 else -1
                            val exitX = if (dx < 0) -rv.width.toFloat() else rv.width.toFloat()
                            rv.animate().cancel()
                            rv.animate().translationX(exitX).setDuration(90)
                                .withEndAction {
                                    if (selectAdjacentFilter(direction)) {
                                        rv.translationX = -exitX * 0.28f
                                        rv.animate().translationX(0f).setDuration(115)
                                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                                            .start()
                                    } else {
                                        rv.animate().translationX(0f).setDuration(100)
                                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                                            .start()
                                    }
                                }.start()
                        } else {
                            rv.animate().translationX(0f).setDuration(90)
                                .setInterpolator(android.view.animation.DecelerateInterpolator())
                                .start()
                        }
                        horizontalSwipe = false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        horizontalSwipe = false
                        rv.animate().translationX(0f).setDuration(90).start()
                    }
                }
            }
        })
        binding.swipeRefreshLayout.setOnRefreshListener { viewModel.reload() }
        view.findViewById<View>(R.id.restoreDeleteBar).setUpRestoreDeleteBar(
            onRestore = {
                FileJobService.restoreFromVault(selectedEntries(), requireContext())
                viewModel.selectedIds.clear()
                updateSelection()
                reloadWhileJobsRun()
            },
            onDelete = { confirmDelete(selectedEntries()) }
        )
        view.findViewById<MaterialButton>(R.id.vaultBlipButton).apply {
            text = "Blip"
            setIconResource(R.drawable.share_icon_control_normal_24dp)
            setOnClickListener { sendSelectedViaBlip() }
        }
        view.findViewById<MaterialButton>(R.id.vaultShareButton).apply {
            setText(R.string.share)
            setIconResource(R.drawable.share_icon_control_normal_24dp)
            setOnClickListener { shareSelected() }
        }
        view.findViewById<MaterialButton>(R.id.vaultMoreButton).apply {
            setText(R.string.file_list_selection_more)
            setIconResource(R.drawable.more_vertical_icon_white_24dp)
            setOnClickListener { showVaultSelectionMore(it) }
        }
        // An open lock tells "out of the vault" apart from the bin next to it.
        view.findViewById<MaterialButton>(R.id.restoreButton)
            .setIconResource(R.drawable.lock_open_icon_white_24dp)
        binding.lockedIcon.setTintedCircleIcon(R.drawable.lock_icon_white_24dp, R.color.home_vault)
        binding.pinInput.showSoftInputOnFocus = false
        binding.pinInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val pin = s?.toString().orEmpty()
                binding.pinDots.text = "● ".repeat(pin.length).trimEnd() + "○ ".repeat(4 - pin.length).trimEnd()
                if (pin.length == 4) handlePin(pin)
            }
        })
        val keypadButtons = listOf(
            R.id.pinKey0 to "0", R.id.pinKey1 to "1", R.id.pinKey2 to "2",
            R.id.pinKey3 to "3", R.id.pinKey4 to "4", R.id.pinKey5 to "5",
            R.id.pinKey6 to "6", R.id.pinKey7 to "7", R.id.pinKey8 to "8",
            R.id.pinKey9 to "9"
        )
        keypadButtons.forEach { (id, digit) ->
            view.findViewById<MaterialButton>(id).setOnClickListener {
                if (binding.pinInput.text.length < 4 && binding.pinInput.isEnabled) {
                    binding.pinInput.append(digit)
                }
            }
        }
        view.findViewById<MaterialButton>(R.id.pinKeyDelete).setOnClickListener {
            if (binding.pinInput.isEnabled && binding.pinInput.text.isNotEmpty()) {
                binding.pinInput.text.delete(binding.pinInput.text.length - 1, binding.pinInput.text.length)
            }
        }
        viewModel.isUnlocked.observe(viewLifecycleOwner) {
            if (it != true) {
                pendingPin = null
                binding.pinInput.isEnabled = true
                binding.pinInput.setText("")
                clearThumbnails()
            }
            updateState()
        }
        viewModel.isLoading.observe(viewLifecycleOwner) {
            binding.swipeRefreshLayout.isRefreshing = it
            updateState()
        }
        viewModel.hasError.observe(viewLifecycleOwner) { updateState() }
        viewModel.items.observe(viewLifecycleOwner) {
            allEntries = it
            updateSectionItems()
            updateState()
            updateSelection()
        }
        viewModel.sections.observe(viewLifecycleOwner) {
            sectionNames = it
            if (currentPath.isNotEmpty() && currentPath !in it) {
                currentPath = currentPath.substringBeforeLast('/', "")
            }
            renderFolderNavigation()
            updateSectionItems()
        }
        viewModel.openedFile.observe(viewLifecycleOwner) {
            if (it != null) {
                viewModel.consumeOpenedFile()
                view(it.first, it.second)
            }
        }
    }

    override fun onStart() {
        super.onStart()

        viewModel.onStart()
        // The PIN may have been set up in the vault since the last visit.
        updateState()
        viewModel.reload()
        if (viewModel.isUnlocked.value != true) {
            focusPinInput()
        }
    }

    override fun onStop() {
        super.onStop()

        if (!requireActivity().isChangingConfigurations) {
            viewModel.onStop()
        }
    }

    private fun updatePinPrompt() {
        if (pendingPin == null) {
            val isSetup = !VaultPinStore.isSet
            binding.lockedTitle.setText(
                if (isSetup) R.string.vault_pin_setup_title else R.string.vault_locked_title
            )
            binding.lockedMessage.setText(
                if (isSetup) R.string.vault_pin_setup_message else R.string.vault_locked_message
            )
        } else {
            binding.lockedTitle.setText(R.string.vault_pin_confirm_title)
            binding.lockedMessage.setText(R.string.vault_pin_confirm_message)
        }
    }

    private fun focusPinInput() {
        binding.pinInput.post {
            if (!isAdded || viewModel.isUnlocked.value == true) return@post
            binding.pinInput.requestFocus()
        }
    }

    private fun resetPinInput() {
        binding.pinInput.isEnabled = true
        binding.pinInput.setText("")
        focusPinInput()
    }

    private fun handlePin(pin: String) {
        if (handlingPin || viewModel.isUnlocked.value == true) return
        handlingPin = true
        binding.pinInput.isEnabled = false
        try {
            if (!VaultPinStore.isSet) {
                val firstPin = pendingPin
                if (firstPin == null) {
                    pendingPin = pin
                    updatePinPrompt()
                    resetPinInput()
                } else if (firstPin == pin) {
                    VaultPinStore.setPin(pin)
                    pendingPin = null
                    binding.pinInput.isEnabled = true
                    binding.pinInput.setText("")
                    viewModel.unlock()
                } else {
                    pendingPin = null
                    showToast(R.string.vault_pin_mismatch)
                    updatePinPrompt()
                    resetPinInput()
                }
            } else if (VaultPinStore.verifyPin(pin)) {
                binding.pinInput.isEnabled = true
                binding.pinInput.setText("")
                viewModel.unlock()
            } else {
                showToast(R.string.vault_pin_incorrect)
                resetPinInput()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            showToast(R.string.vault_pin_error)
            resetPinInput()
        } finally {
            handlingPin = false
        }
    }

    private fun updateState() {
        val isUnlocked = viewModel.isUnlocked.value == true
        if (wasUnlocked != null && wasUnlocked != isUnlocked) {
            TransitionManager.beginDelayedTransition(binding.contentLayout, MaterialFadeThrough())
        }
        wasUnlocked = isUnlocked
        binding.lockedView.isVisible = !isUnlocked
        binding.swipeRefreshLayout.isVisible = isUnlocked
        if (!isUnlocked) updatePinPrompt()
        binding.pinInput.isVisible = !isUnlocked
        val isEmpty = adapter.items.isEmpty()
        binding.emptyView.isVisible = isUnlocked && (currentPath.isNotEmpty() || searchQuery.isNotEmpty()) && isEmpty && (searchQuery.isNotEmpty() || binding.folderList.childCount == 0) && viewModel.isLoading.value != true
        binding.emptyView.setText(
            if (viewModel.isKeyLost.value == true) {
                R.string.vault_key_lost_message
            } else if (viewModel.hasError.value == true) {
                R.string.vault_error_message
            } else {
                R.string.vault_empty
            }
        )
        updateSelection()
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.vault, menu)
    }

    @Deprecated("Deprecated in Java")
    override fun onPrepareOptionsMenu(menu: Menu) {
        val isUnlocked = viewModel.isUnlocked.value == true
        val hasSelection = viewModel.selectedIds.isNotEmpty()
        menu.findItem(R.id.action_select_all).isVisible = !hasSelection && adapter.items.isNotEmpty()
        menu.findItem(R.id.action_move_section).isVisible = false
        menu.findItem(R.id.action_search).isVisible = isUnlocked && !hasSelection
        menu.findItem(R.id.action_create_folder).isVisible = isUnlocked && !hasSelection && searchQuery.isEmpty() && currentPath.count { it == '/' } == 0
        menu.findItem(R.id.action_change_pin).isVisible = isUnlocked && currentPath.isEmpty() && !hasSelection
        menu.findItem(R.id.action_add_files).isVisible = isUnlocked && !hasSelection && searchQuery.isEmpty()
        menu.findItem(R.id.action_export).isVisible = isUnlocked && currentPath.isEmpty() && !hasSelection
        binding.addFolderFab.isVisible = isUnlocked && searchQuery.isEmpty() && !hasSelection && currentPath.count { it == '/' } == 0
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            android.R.id.home -> {
                navigateBack()
                true
            }
            R.id.action_search -> {
                showVaultSearchDialog()
                true
            }
            R.id.action_create_folder -> {
                showCreateSectionDialog()
                true
            }
            R.id.action_change_pin -> {
                showChangePinDialog()
                true
            }
            R.id.action_add_files -> {
                addFilesLauncher.launch(arrayOf("*/*"))
                true
            }
            R.id.action_export -> {
                showToast("Vault export will be available in a future update")
                true
            }
            R.id.action_move_section -> {
                showMoveSectionDialog(selectedEntries())
                true
            }
            R.id.action_select_all -> {
                viewModel.selectedIds += adapter.items.map { it.id }
                adapter.notifyDataSetChanged()
                updateSelection()
                true
            }
            else -> @Suppress("DEPRECATION") super.onOptionsItemSelected(item)
        }


    private fun navigateBack() {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
            currentPath = ""
            renderFolderNavigation()
            updateSectionItems()
        } else if (currentPath.isNotEmpty()) {
            currentPath = currentPath.substringBeforeLast('/', "")
            selectedFilter = if (currentPath.isEmpty()) "All" else
                requireContext().getSharedPreferences("vault_ui", 0).getString("filter:$currentPath", "All") ?: "All"
            renderFolderNavigation()
            updateSectionItems()
        } else {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage("Leave the Vault?")
                .setPositiveButton("Leave") { _, _ -> requireActivity().finish() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun showChangePinDialog() {
        val oldPin = EditText(requireContext()).apply {
            hint = "Current 4-digit PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        }
        val newPin = EditText(requireContext()).apply {
            hint = "New 4-digit PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        }
        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
            addView(oldPin)
            addView(newPin)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Change Vault password")
            .setView(content)
            .setPositiveButton("Save", null)
            .setNegativeButton(android.R.string.cancel, null)
            .show().also { dialog ->
                dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    try {
                        if (!VaultPinStore.verifyPin(oldPin.text.toString())) {
                            oldPin.error = "Incorrect PIN"
                            return@setOnClickListener
                        }
                        if (newPin.text.length != 4) {
                            newPin.error = "Enter four digits"
                            return@setOnClickListener
                        }
                        VaultPinStore.setPin(newPin.text.toString())
                        showToast("Vault password changed")
                        dialog.dismiss()
                    } catch (e: Exception) {
                        showToast("Unable to change Vault password")
                    }
                }
            }
    }

    private fun selectAdjacentFilter(direction: Int): Boolean {
        val index = filters.indexOf(selectedFilter)
        val next = (index + direction).coerceIn(0, filters.lastIndex)
        if (index < 0 || next == index) return false
        selectedFilter = filters[next]
        renderFolderNavigation()
        updateSectionItems()
        binding.recyclerView.scrollToPosition(0)
        return true
    }

    private fun updateSectionItems() {
        val target = if (currentPath.isEmpty()) VaultStore.DEFAULT_SECTION else currentPath
        if (searchQuery.isNotEmpty()) {
            adapter.items = allEntries.filter { it.name.contains(searchQuery, ignoreCase = true) }
            updateState()
            return
        }
        adapter.items = if (currentPath.isEmpty()) emptyList() else allEntries.filter { entry ->
            if (entry.section != target) return@filter false
            val mime = MimeType.guessFromPath(entry.name)
            when (selectedFilter) {
                "Photos" -> mime.isImage
                "Videos" -> mime.isVideo
                "Documents" -> mime.isPdf || mime.isTextEditorType() ||
                    entry.name.substringAfterLast('.', "").lowercase() in
                    setOf("doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "csv")
                "Other" -> !mime.isImage && !mime.isVideo &&
                    !(mime.isPdf || mime.isTextEditorType()) &&
                    entry.name.substringAfterLast('.', "").lowercase() !in
                    setOf("doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "csv")
                else -> true
            }
        }
        updateState()
    }

    private fun applyBreadcrumbStyle() {
        binding.toolbar.post {
            for (index in 0 until binding.toolbar.childCount) {
                val child = binding.toolbar.getChildAt(index)
                if (child is TextView && child.id == androidx.appcompat.R.id.action_bar_subtitle) {
                    child.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
                    child.maxLines = 1
                    child.ellipsize = android.text.TextUtils.TruncateAt.END
                }
            }
        }
    }

    private fun renderFolderNavigation() {
        (activity as? AppCompatActivity)?.supportActionBar?.subtitle = null
        val density = resources.displayMetrics.density
        binding.filterBar.isVisible = currentPath.isNotEmpty() && searchQuery.isEmpty()
        binding.filterBar.removeAllViews()
        if (currentPath.isNotEmpty() && searchQuery.isEmpty()) {
            val icons = mapOf(
                "All" to R.drawable.apps_icon_white_24dp,
                "Photos" to R.drawable.image_icon_white_24dp,
                "Videos" to R.drawable.video_icon_white_24dp,
                "Documents" to R.drawable.document_icon_white_24dp,
                "Other" to R.drawable.file_icon_white_24dp
            )
            filters.forEach { filter ->
                val selected = filter == selectedFilter
                val icon = ImageView(requireContext()).apply {
                    setImageResource(icons.getValue(filter))
                    setColorFilter(requireContext().getColor(
                        if (selected) R.color.color_primary else R.color.file_icon_grey
                    ))
                    alpha = if (selected) 1f else 0.58f
                    contentDescription = filter
                    isClickable = true
                    isFocusable = true
                    setPadding((11 * density).toInt(), (11 * density).toInt(),
                        (11 * density).toInt(), (11 * density).toInt())
                    setOnClickListener {
                        selectedFilter = filter
                        requireContext().getSharedPreferences("vault_ui", 0).edit()
                            .putString("filter:$currentPath", filter).apply()
                        renderFolderNavigation()
                        updateSectionItems()
                    }
                }
                binding.filterBar.addView(icon, LinearLayout.LayoutParams(
                    (44 * density).toInt(), (44 * density).toInt()
                ).apply { marginEnd = (5 * density).toInt() })
            }
        }

        for (index in 0 until binding.folderList.childCount) {
            val card = binding.folderList.getChildAt(index) as? ViewGroup ?: continue
            for (childIndex in 0 until card.childCount) {
                val child = card.getChildAt(childIndex) as? ViewGroup ?: continue
                for (imageIndex in 0 until child.childCount) {
                    (child.getChildAt(imageIndex) as? ImageView)?.dispose()
                }
            }
        }
        binding.folderList.removeAllViews()
        if (searchQuery.isEmpty()) {
            if (currentPath.isEmpty()) {
                addFolderRow("Recent", VaultStore.DEFAULT_SECTION,
                    allEntries.count { it.section == VaultStore.DEFAULT_SECTION })
            }
            val children = sectionNames.filter { path ->
                val parent = path.substringBeforeLast('/', "")
                parent == currentPath && path != VaultStore.DEFAULT_SECTION
            }.sortedBy { it.substringAfterLast('/').lowercase() }
            children.forEach { path ->
                val count = allEntries.count { it.section == path }
                val folderCount = sectionNames.count {
                    it.substringBeforeLast('/', "") == path && it != VaultStore.DEFAULT_SECTION
                }
                addFolderRow(path.substringAfterLast('/'), path, count, folderCount)
            }
        }
    }

    private fun addFolderRow(name: String, path: String, count: Int, folderCount: Int = 0) {
        val density = resources.displayMetrics.density
        val context = requireContext()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                setColor(context.getColor(R.color.color_surface))
                cornerRadius = 18 * density
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                searchQuery = ""
                currentPath = path
                selectedFilter = context.getSharedPreferences("vault_ui", 0)
                    .getString("filter:$path", "All") ?: "All"
                renderFolderNavigation()
                updateSectionItems()
                binding.recyclerView.scrollToPosition(0)
            }
            setOnLongClickListener {
                if (path != VaultStore.DEFAULT_SECTION) showSectionActions(path)
                true
            }
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val folderColors = listOf(
            0xFF55C7E8.toInt(), 0xFF8EABFF.toInt(), 0xFFB69CFF.toInt(),
            0xFF72CFA8.toInt(), 0xFFE6B86A.toInt(), 0xFFE58EAA.toInt()
        )
        val colorPrefs = context.getSharedPreferences("vault_folder_colors", 0)
        val folderColor = colorPrefs.getInt("color:$path", 0).takeIf { it != 0 }
            ?: folderColors.random().also { colorPrefs.edit().putInt("color:$path", it).apply() }
        val icon = ImageView(context).apply {
            setImageResource(if (path == VaultStore.DEFAULT_SECTION) R.drawable.history_icon_white_24dp else R.drawable.vault_folder_outline)
            setColorFilter(if (path == VaultStore.DEFAULT_SECTION) context.getColor(R.color.color_primary) else folderColor)
            layoutParams = LinearLayout.LayoutParams((30 * density).toInt(), (30 * density).toInt()).apply {
                marginEnd = (12 * density).toInt()
            }
        }
        val titleBlock = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleBlock.addView(TextView(context).apply {
            text = name
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        titleBlock.addView(TextView(context).apply {
            text = if (folderCount > 0) "$count files · $folderCount folders" else "$count files"
            textSize = 12f
            setTextColor(context.getColor(android.R.color.darker_gray))
        })
        val arrow = TextView(context).apply {
            text = "›"
            textSize = 30f
            setTextColor(context.getColor(R.color.file_icon_grey))
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt())
        }
        header.addView(icon)
        header.addView(titleBlock)
        header.addView(arrow)
        card.addView(header)

        // A small encrypted-provider preview makes folders recognizable without
        // exposing plaintext files or writing decrypted thumbnails to disk.
        val previews = allEntries.asSequence()
            .filter { it.section == path }
            .filter {
                val mime = MimeType.guessFromPath(it.name)
                mime.isImage || mime.isVideo
            }
            .take(3).toList()
        if (previews.isNotEmpty()) {
            val strip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, (76 * density).toInt()).apply {
                    topMargin = (10 * density).toInt()
                }
            }
            previews.forEach { entry ->
                val mime = MimeType.guessFromPath(entry.name)
                val uri = VaultProvider.grant(entry)
                val source = if (mime.isVideo) VaultVideoThumbnail(uri) else uri
                val thumbnail = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = GradientDrawable().apply { cornerRadius = 10 * density }
                    clipToOutline = true
                    layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply {
                        marginEnd = (6 * density).toInt()
                    }
                    load(source) {
                        memoryCachePolicy(CachePolicy.DISABLED)
                        diskCachePolicy(CachePolicy.DISABLED)
                        placeholder(mime.iconRes)
                        error(mime.iconRes)
                    }
                }
                strip.addView(thumbnail)
            }
            card.addView(strip)
        }
        val params = LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = (10 * density).toInt()
        }
        binding.folderList.addView(card, params)
    }

    private fun showVaultSearchDialog() {
        val input = EditText(requireContext()).apply {
            hint = "Search all Vault folders"
            setSingleLine(true)
            setText(searchQuery)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Search Vault")
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                searchQuery = input.text.toString().trim()
                currentPath = ""
                renderFolderNavigation()
                updateSectionItems()
            }
            .setNeutralButton("Clear") { _, _ ->
                searchQuery = ""
                currentPath = ""
                renderFolderNavigation()
                updateSectionItems()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCreateSectionDialog() {
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.vault_section_name_hint)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_section_create_title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) viewModel.createFolder(currentPath, name)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSectionActions(name: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setItems(arrayOf(
                getString(R.string.rename), "Move folder", getString(R.string.delete)
            )) { _, which ->
                when (which) {
                    0 -> {
                        val input = EditText(requireContext()).apply {
                            setText(name.substringAfterLast('/'))
                            setSingleLine(true)
                        }
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.rename)
                            .setView(input)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                viewModel.renameSection(name, input.text.toString())
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                    1 -> {
                        val oldParent = name.substringBeforeLast('/', "")
                        val leaf = name.substringAfterLast('/')
                        val parents = (listOf("") + sectionNames.filter {
                            it != VaultStore.DEFAULT_SECTION && it != name && !it.startsWith("$name/")
                        }).filter { parent ->
                            val target = if (parent.isEmpty()) leaf else "$parent/$leaf"
                            parent != oldParent && target !in sectionNames &&
                                sectionNames.none { it.startsWith("$target/") }
                        }
                        val labels = parents.map { if (it.isEmpty()) "Vault root" else it }
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Move folder to")
                            .setItems(labels.toTypedArray()) { _, index ->
                                val parent = parents[index]
                                viewModel.moveSection(name, parent)
                                currentPath = parent
                            }.show()
                    }
                    2 -> MaterialAlertDialogBuilder(requireContext())
                        .setMessage(R.string.vault_section_delete_message)
                        .setPositiveButton(R.string.delete) { _, _ ->
                            if (currentPath == name || currentPath.startsWith("$name/")) {
                                currentPath = name.substringBeforeLast('/', "")
                            }
                            viewModel.deleteSection(name)
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
            .show()
    }

    private fun showMoveSectionDialog(entries: List<VaultEntry>) {
        val targets = sectionNames
        if (targets.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.vault_move_to_section)
            .setItems(targets.toTypedArray()) { _, which ->
                viewModel.moveToSection(entries, targets[which])
                viewModel.selectedIds.clear()
                updateSelection()
            }
            .show()
    }

    private fun selectedEntries(): List<VaultEntry> =
        adapter.items.filter { it.id in viewModel.selectedIds }

    private fun confirmDelete(entries: List<VaultEntry>) {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(
                requireContext().getQuantityString(
                    R.plurals.trash_delete_message_format, entries.size, entries.size
                )
            )
            .setPositiveButton(R.string.trash_delete_permanently_action) { _, _ ->
                viewModel.delete(entries)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Restoring runs in FileJobService without a callback, so the list follows by polling.
    private fun reloadWhileJobsRun() {
        binding.recyclerView.postDelayed({
            if (view != null) {
                viewModel.reload()
                if (FileJobService.runningJobCount > 0) {
                    reloadWhileJobsRun()
                }
            }
        }, 800)
    }

    // The viewer reads through VaultProvider, decrypting in memory; no plaintext file is written.
    private fun view(uri: Uri, entry: VaultEntry) {
        val mimeType = MimeType.guessFromPath(entry.name)
        val intent = uri.createViewIntent(mimeType).apply {
            // Images and PDFs stay inside Ordo; other types need an app that can show them.
            if (mimeType.isImage) {
                setClass(requireContext(), ImageViewerActivity::class.java)
                ImageViewerActivity.putExtras(this, listOf(Paths.get(URI.create(uri.toString()))), 0)
            } else if (mimeType.isPdf) {
                setClass(requireContext(), PdfViewerActivity::class.java)
            } else if (mimeType.isTextEditorType()) {
                setClass(requireContext(), TextEditorInternalActivity::class.java)
            }
        }
        startActivitySafe(intent)
    }

    private fun toggleSelection(entry: VaultEntry, position: Int) {
        if (!viewModel.selectedIds.remove(entry.id)) {
            viewModel.selectedIds += entry.id
        }
        adapter.notifyDataSetChanged()
        updateSelection()
    }

    private fun updateSelection() {
        // Selection mode controls checkbox visibility for every visible file.
        adapter.notifyDataSetChanged()
        val count = viewModel.selectedIds.size
        requireActivity().title = if (count > 0) {
            getString(R.string.trash_selected_format, count)
        } else {
            getString(R.string.vault_title)
        }
        requireView().findViewById<View>(R.id.restoreDeleteBar)
            .showRestoreDeleteBar(count > 0, binding.recyclerView)
        requireView().findViewById<View>(R.id.vaultBlipButton).isVisible = count > 0
        requireView().findViewById<View>(R.id.vaultShareButton).isVisible = count > 0
        requireView().findViewById<View>(R.id.vaultMoreButton).isVisible = count > 0
        requireActivity().invalidateOptionsMenu()
    }

    private fun showVaultSelectionMore(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            inflate(R.menu.vault_selection_more)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_select_all -> {
                        viewModel.selectedIds += adapter.items.map { it.id }
                        adapter.notifyDataSetChanged()
                        updateSelection()
                        true
                    }
                    R.id.action_move_section -> {
                        showMoveSectionDialog(selectedEntries())
                        true
                    }
                    R.id.action_restore_selected -> {
                        FileJobService.restoreFromVault(selectedEntries(), requireContext())
                        viewModel.selectedIds.clear()
                        updateSelection()
                        reloadWhileJobsRun()
                        true
                    }
                    R.id.action_delete_selected -> {
                        confirmDelete(selectedEntries())
                        true
                    }
                    else -> false
                }
            }
            show()
        }
    }

    private fun sendSelectedViaBlip() {
        val entries = selectedEntries()
        if (entries.isEmpty()) return
        val uris = entries.map { VaultProvider.grant(it) }
        val intent = uris.createSendStreamIntent(entries.map { MimeType.guessFromPath(it.name) })
            .setPackage("net.blip.android")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (intent.resolveActivity(requireContext().packageManager) == null) {
            showToast("Blip is not installed or cannot receive these items")
            return
        }
        startActivitySafe(intent)
        viewModel.selectedIds.clear()
        updateSelection()
    }

    private fun shareSelected() {
        val entries = selectedEntries()
        if (entries.isEmpty()) return
        val uris = entries.map { VaultProvider.grant(it) }
        val intent = uris.createSendStreamIntent(entries.map { MimeType.guessFromPath(it.name) })
            .withChooser()
        startActivitySafe(intent)
        viewModel.selectedIds.clear()
        updateSelection()
    }

    private inner class Adapter : RecyclerView.Adapter<Adapter.ViewHolder>() {
        var items: List<VaultEntry> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getItemCount(): Int = items.size
        fun entryAt(position: Int): VaultEntry? = items.getOrNull(position)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(
                VaultFileItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            ).apply {
                // Unlike in the trash, a tap on the row opens the file; the box selects it.
                binding.checkBox.isClickable = true
                binding.checkBox.isFocusable = true
            }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = items[position]
            val context = holder.binding.root.context
            val mimeType = MimeType.guessFromPath(entry.name)
            val iconRes = mimeType.iconRes
            if (mimeType.isImage || mimeType.isVideo) {
                holder.binding.iconImage.isVisible = false
                holder.binding.thumbnailImage.isVisible = true
                val uri = VaultProvider.grant(entry)
                val thumbnail = if (mimeType.isVideo) VaultVideoThumbnail(uri) else uri
                holder.binding.thumbnailImage.load(thumbnail) {
                    memoryCachePolicy(CachePolicy.DISABLED)
                    diskCachePolicy(CachePolicy.DISABLED)
                    placeholder(iconRes)
                    error(iconRes)
                }
            } else {
                holder.binding.thumbnailImage.dispose()
                holder.binding.thumbnailImage.setImageDrawable(null)
                holder.binding.thumbnailImage.isVisible = false
                holder.binding.iconImage.isVisible = true
                holder.binding.iconImage.setImageResource(iconRes)
            }
            val isMedia = mimeType.isImage || mimeType.isVideo
            holder.binding.nameText.isVisible = !isMedia
            holder.binding.descriptionText.isVisible = !isMedia
            holder.binding.nameText.text = entry.name
            holder.binding.descriptionText.text =
                entry.size.asFileSize().formatHumanReadable(context)
            holder.binding.checkBox.isChecked = entry.id in viewModel.selectedIds
            holder.binding.checkBox.isVisible = viewModel.selectedIds.isNotEmpty()
            holder.binding.checkBox.setOnClickListener {
                toggleSelection(entry, holder.bindingAdapterPosition)
            }
            holder.binding.root.setOnClickListener {
                if (viewModel.selectedIds.isEmpty() && MimeType.guessFromPath(entry.name).isVideo) {
                    // Streamed and decrypted in Ordo's player, never written out as plaintext.
                    val videos = items.filter { MimeType.guessFromPath(it.name).isVideo }
                    VaultVideos.play(requireContext(), videos, entry)
                    viewModel.onViewerStarted()
                } else if (viewModel.selectedIds.isEmpty()) {
                    viewModel.open(entry)
                } else {
                    toggleSelection(entry, holder.bindingAdapterPosition)
                }
            }
            holder.binding.root.setOnLongClickListener {
                dragSelecting = true
                toggleSelection(entry, holder.bindingAdapterPosition)
                holder.binding.checkBox.isVisible = true
                true
            }
        }

        override fun onViewRecycled(holder: ViewHolder) {
            holder.binding.thumbnailImage.dispose()
            holder.binding.thumbnailImage.setImageDrawable(null)
            super.onViewRecycled(holder)
        }

        inner class ViewHolder(val binding: VaultFileItemBinding) :
            RecyclerView.ViewHolder(binding.root)
    }

    private fun clearThumbnails() {
        dragSelecting = false
        for (index in 0 until binding.recyclerView.childCount) {
            val image = binding.recyclerView.getChildAt(index).findViewById<ImageView>(R.id.thumbnailImage)
                ?: continue
            image.dispose()
            image.setImageDrawable(null)
            image.isVisible = false
        }
    }
}
