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
import android.view.ViewGroup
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
import me.zhanghai.android.files.provider.content.ContentFileSystemProvider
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
    private val filters = listOf("All", "Photos", "Videos", "Other")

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
        binding.recyclerView.layoutManager = GridLayoutManager(activity, 2)
        binding.recyclerView.isNestedScrollingEnabled = false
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
        binding.createSubfolderButton.setOnClickListener { showCreateFolderDialog(currentPath) }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBack()
                }
            })
        binding.swipeRefreshLayout.isEnabled = false
        view.findViewById<View>(R.id.restoreDeleteBar).setUpRestoreDeleteBar(
            onMove = { showMoveSectionDialog(selectedEntries()) },
            onRestore = {
                FileJobService.restoreFromVault(selectedEntries(), requireContext())
                clearSelection()
                reloadWhileJobsRun()
            },
            onDelete = { confirmDelete(selectedEntries()) }
        )
        // An open lock tells "out of the vault" apart from the bin next to it.
        view.findViewById<MaterialButton>(R.id.restoreButton)
            .setIconResource(R.drawable.lock_open_icon_white_24dp)
        binding.lockedIcon.setTintedCircleIcon(R.drawable.lock_icon_white_24dp, R.color.home_vault)
        binding.pinInput.showSoftInputOnFocus = false
        binding.pinInput.filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        renderPinDots(0)
        binding.pinInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val pin = s?.toString().orEmpty()
                renderPinDots(pin.length)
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
            binding.swipeRefreshLayout.isRefreshing = false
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

    private fun renderPinDots(pinLength: Int) {
        val density = resources.displayMetrics.density
        if (binding.pinDots.childCount != 4) {
            binding.pinDots.removeAllViews()
            repeat(4) {
                binding.pinDots.addView(TextView(requireContext()).apply {
                    textSize = 25f
                    gravity = android.view.Gravity.CENTER
                    setTextColor(requireContext().getColor(R.color.color_primary))
                    layoutParams = LinearLayout.LayoutParams(
                        (30 * density).toInt(),
                        (42 * density).toInt()
                    ).apply {
                        marginStart = (7 * density).toInt()
                        marginEnd = (7 * density).toInt()
                    }
                })
            }
        }
        for (index in 0 until 4) {
            val dot = binding.pinDots.getChildAt(index) as TextView
            val filled = index < pinLength
            dot.animate().cancel()
            dot.text = if (filled) "●" else "○"
            if (filled && index == pinLength - 1) {
                dot.scaleX = 0.72f
                dot.scaleY = 0.72f
                dot.alpha = 0.65f
                dot.animate()
                    .scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(180)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.25f))
                    .start()
            } else {
                dot.scaleX = 1f
                dot.scaleY = 1f
                dot.alpha = if (filled) 1f else 0.55f
            }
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
        val hasSubfolders = binding.subfolderList.childCount > 0
        val hasRootFolders = sectionNames.any {
            it != VaultStore.DEFAULT_SECTION && '/' !in it
        }
        val showEmpty = isUnlocked && isEmpty &&
            (currentPath.isNotEmpty() || searchQuery.isNotEmpty() || !hasRootFolders) &&
            (searchQuery.isNotEmpty() || selectedFilter != "All" ||
                if (currentPath.isEmpty()) !hasRootFolders else !hasSubfolders) &&
            viewModel.isLoading.value != true
        binding.emptyState.isVisible = showEmpty
        val emptyMessage = when {
            viewModel.isKeyLost.value == true -> getString(R.string.vault_key_lost_message)
            viewModel.hasError.value == true -> getString(R.string.vault_error_message)
            searchQuery.isNotEmpty() -> "No results found"
            selectedFilter != "All" -> "No matching files"
            else -> "This folder is empty."
        }
        binding.emptyView.text = emptyMessage
        binding.emptySubtitle.text = when {
            viewModel.isKeyLost.value == true || viewModel.hasError.value == true -> ""
            searchQuery.isNotEmpty() -> "Try a different search."
            selectedFilter != "All" -> "Try another filter."
            else -> "Add files or create a new subfolder using +."
        }
        binding.emptyIllustration.isVisible =
            viewModel.isKeyLost.value != true && viewModel.hasError.value != true
        binding.emptySubtitle.isVisible =
            viewModel.isKeyLost.value != true && viewModel.hasError.value != true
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
        menu.findItem(R.id.action_select_all).apply {
            isVisible = isUnlocked && adapter.items.isNotEmpty()
            val allSelected = adapter.items.isNotEmpty() &&
                adapter.items.all { it.id in viewModel.selectedIds }
            setTitle(if (allSelected) R.string.unselect_all else R.string.select_all)
            icon?.mutate()?.setTint(requireContext().getColor(R.color.color_primary_dark))
        }
        menu.findItem(R.id.action_search).isVisible = isUnlocked && !hasSelection
        menu.findItem(R.id.action_create_folder).isVisible = false
        menu.findItem(R.id.action_change_pin).isVisible = isUnlocked && currentPath.isEmpty() && !hasSelection
        menu.findItem(R.id.action_add_files).isVisible = isUnlocked && !hasSelection && searchQuery.isEmpty()
        menu.findItem(R.id.action_export).isVisible = isUnlocked && currentPath.isEmpty() && !hasSelection
        binding.createSubfolderButton.isVisible = isUnlocked && searchQuery.isEmpty() && !hasSelection && currentPath.isNotEmpty() && currentPath != VaultStore.DEFAULT_SECTION && '/' !in currentPath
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
            R.id.action_create_folder -> true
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
            R.id.action_select_all -> {
                val allSelected = adapter.items.isNotEmpty() &&
                    adapter.items.all { it.id in viewModel.selectedIds }
                if (allSelected) {
                    clearSelection()
                } else {
                    viewModel.selectedIds += adapter.items.map { it.id }
                    if (adapter.itemCount > 0) {
                        adapter.notifyItemRangeChanged(0, adapter.itemCount, adapter.selectionPayload)
                    }
                    updateSelection()
                }
                true
            }
            else -> @Suppress("DEPRECATION") super.onOptionsItemSelected(item)
        }


    private fun navigateBack() {
        if (viewModel.selectedIds.isNotEmpty()) {
            clearSelection()
            return
        }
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
                .setPositiveButton("Leave", null)
                .setNegativeButton(android.R.string.cancel, null)
                .show()
                .also { dialog ->
                    dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener {
                            dialog.dismiss()
                            requireActivity().finish()
                        }
                }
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
        if (selectedFilter == "Documents") selectedFilter = "Other"
        renderCategoryFilters()
        renderSubfolderNavigation()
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
                "Other" -> !mime.isImage && !mime.isVideo
                else -> true
            }
        }
        updateState()
    }


    private fun renderCategoryFilters() {
        val showFilters = viewModel.isUnlocked.value == true &&
            currentPath.isNotEmpty() && searchQuery.isEmpty()
        binding.filterControlRow.isVisible = showFilters
        binding.categoryFilterScroll.isVisible = showFilters
        if (!showFilters) return

        binding.categoryFilterItems.removeAllViews()
        val density = resources.displayMetrics.density
        filters.forEach { filter ->
            val selected = selectedFilter == filter
            val iconRes = when (filter) {
                "All" -> android.R.drawable.ic_menu_view
                "Photos" -> R.drawable.file_image_icon
                "Videos" -> R.drawable.file_video_icon
                else -> R.drawable.file_generic_icon
            }
            val icon = ImageView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    (48 * density).toInt(), (48 * density).toInt()
                ).apply { marginEnd = (6 * density).toInt() }
                // Keep the 48dp touch target and scale only the drawable, not the button/background.
                setPadding(0, 0, 0, 0)
                setScaleType(ImageView.ScaleType.CENTER)
                setImageDrawable(android.graphics.drawable.ScaleDrawable(
                    requireNotNull(androidx.appcompat.content.res.AppCompatResources.getDrawable(context, iconRes)),
                    android.view.Gravity.CENTER, 0.62f, 0.62f
                ).apply { level = 10000 })
                setColorFilter(if (selected) 0xFFFFFFFF.toInt() else 0xFF9EACC0.toInt())
                background = android.graphics.drawable.InsetDrawable(
                    GradientDrawable().apply {
                        cornerRadius = 11 * density
                        setColor(if (selected) 0xFF365A91.toInt() else 0xFF202833.toInt())
                        if (selected) setStroke((1 * density).toInt(), 0x665B8DEF)
                    },
                    (6 * density).toInt()
                )
                contentDescription = filter
                tooltipText = filter
                isSelected = selected
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedFilter != filter) {
                        clearSelection()
                        selectedFilter = filter
                        requireContext().getSharedPreferences("vault_ui", 0).edit()
                            .putString("filter:$currentPath", filter).apply()
                        renderCategoryFilters()
                        updateSectionItems()
                        binding.recyclerView.scrollToPosition(0)
                    }
                }
            }
            binding.categoryFilterItems.addView(icon)
        }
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
        // Phase 1: the left pane is always the root-folder selector. The right
        // pane shows files directly inside the selected root folder.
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
            val recentCount = allEntries.count { it.section == VaultStore.DEFAULT_SECTION }
            addFolderRow(
                "Recent",
                VaultStore.DEFAULT_SECTION,
                recentCount,
                sectionNames.count { it.substringBeforeLast('/', "") == VaultStore.DEFAULT_SECTION }
            )
            val roots = sectionNames.filter { path ->
                path != VaultStore.DEFAULT_SECTION && path.substringBeforeLast('/', "") == ""
            }.sortedBy { it.substringAfterLast('/').lowercase() }
            roots.forEach { path ->
                val count = allEntries.count { it.section == path }
                val folderCount = sectionNames.count {
                    it.substringBeforeLast('/', "") == path && it != VaultStore.DEFAULT_SECTION
                }
                addFolderRow(path.substringAfterLast('/'), path, count, folderCount)
            }
            addRootFolderAction()
        }
    }

    private fun renderSubfolderNavigation() {
        for (index in 0 until binding.subfolderList.childCount) {
            val card = binding.subfolderList.getChildAt(index)
            fun disposeImages(view: View) {
                if (view is ImageView) view.dispose()
                else if (view is ViewGroup) {
                    for (childIndex in 0 until view.childCount) disposeImages(view.getChildAt(childIndex))
                }
            }
            disposeImages(card)
        }
        binding.subfolderList.removeAllViews()
        val isRootFolder = currentPath.isNotEmpty() &&
            currentPath != VaultStore.DEFAULT_SECTION && '/' !in currentPath &&
            searchQuery.isEmpty()
        binding.createSubfolderButton.isVisible = isRootFolder &&
            viewModel.isUnlocked.value == true && viewModel.selectedIds.isEmpty()
        binding.filterActionDivider.isVisible = binding.createSubfolderButton.isVisible
        if (!isRootFolder) return

        val context = requireContext()
        val density = resources.displayMetrics.density
        val children = sectionNames
            .filter { it.substringBeforeLast('/', "") == currentPath }
            .sortedBy { it.substringAfterLast('/').lowercase() }

        children.forEach { path ->
            val folderEntries = allEntries.filter { it.section == path }
            val previewEntries = folderEntries.take(5)
            val childFolderCount = sectionNames.count {
                it.substringBeforeLast('/', "") == path
            }
            val totalCount = folderEntries.size + childFolderCount

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((12 * density).toInt(), (11 * density).toInt(),
                    (12 * density).toInt(), (12 * density).toInt())
                background = GradientDrawable().apply {
                    setColor(0xFF202D3D.toInt())
                    cornerRadius = 14 * density
                    setStroke((1.25f * density).toInt().coerceAtLeast(1), 0x405B8DEF)
                }
                elevation = 1.5f * density
                isClickable = true
                isFocusable = true
                contentDescription = "Open folder ${path.substringAfterLast('/')}, $totalCount items"
                setOnLongClickListener {
                    showSectionActions(path, isRoot = false)
                    true
                }
                setOnClickListener {
                    clearSelection()
                    currentPath = path
                    selectedFilter = "All"
                    renderFolderNavigation()
                    updateSectionItems()
                    binding.rightPaneScroll.scrollTo(0, 0)
                }
            }

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val folderIcon = ImageView(context).apply {
                setImageResource(R.drawable.vault_folder_outline)
                setColorFilter(0xFF8EAEF4.toInt())
                layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt()).apply {
                    marginEnd = (9 * density).toInt()
                }
            }
            val titleGroup = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val title = TextView(context).apply {
                text = path.substringAfterLast('/')
                textSize = 13f
                setTextColor(0xFFE5EDFA.toInt())
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val count = TextView(context).apply {
                text = if (totalCount == 1) "1 item" else "$totalCount items"
                textSize = 10f
                setTextColor(0xFF9EACC0.toInt())
            }
            titleGroup.addView(title)
            titleGroup.addView(count)
            header.addView(folderIcon)
            header.addView(titleGroup, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(header)

            val preview = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, (88 * density).toInt()).apply {
                    topMargin = (9 * density).toInt()
                }
            }
            fun previewImage(entry: VaultEntry): View {
                val mime = MimeType.guessFromPath(entry.name)
                val frame = android.widget.FrameLayout(context).apply {
                    background = GradientDrawable().apply {
                        setColor(context.getColor(android.R.color.background_dark))
                        cornerRadius = 8 * density
                    }
                    clipToOutline = true
                    contentDescription = null
                }
                val image = ImageView(context).apply {
                    scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    if (mime.isImage || mime.isVideo) {
                        val uri = VaultProvider.grant(entry)
                        val thumbnail = if (mime.isVideo) VaultVideoThumbnail(uri) else uri
                        load(thumbnail) {
                            memoryCachePolicy(CachePolicy.ENABLED)
                            diskCachePolicy(CachePolicy.ENABLED)
                            placeholder(mime.iconRes)
                            error(mime.iconRes)
                        }
                    } else {
                        setImageResource(mime.iconRes)
                        scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                    }
                }
                frame.addView(image, android.widget.FrameLayout.LayoutParams(-1, -1))
                val vignette = View(context).apply {
                    background = GradientDrawable().apply {
                        gradientType = GradientDrawable.RADIAL_GRADIENT
                        gradientRadius = 76 * density
                        setGradientCenter(0.5f, 0.5f)
                        setColors(
                            intArrayOf(0x00000000, 0x18000000, 0x72000000),
                            floatArrayOf(0f, 0.62f, 1f)
                        )
                    }
                    isClickable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                frame.addView(vignette, android.widget.FrameLayout.LayoutParams(-1, -1))
                return frame
            }

            fun emptyPreviewSlot(): View = TextView(context).apply {
                text = "?"
                textSize = 25f
                gravity = android.view.Gravity.CENTER
                setTextColor(context.getColor(android.R.color.darker_gray))
                background = GradientDrawable().apply {
                    setColor(context.getColor(android.R.color.background_dark))
                    cornerRadius = 8 * density
                }
            }

            val large = if (previewEntries.isNotEmpty()) previewImage(previewEntries[0])
                else emptyPreviewSlot()
            preview.addView(large, LinearLayout.LayoutParams(0, -1, 1.15f).apply {
                marginEnd = (4 * density).toInt()
            })
            val smallGrid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            repeat(2) { rowIndex ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
                }
                repeat(2) { columnIndex ->
                    val index = 1 + rowIndex * 2 + columnIndex
                    val cell = if (index < previewEntries.size) {
                        previewImage(previewEntries[index])
                    } else {
                        emptyPreviewSlot()
                    }
                    row.addView(cell, LinearLayout.LayoutParams(0, -1, 1f).apply {
                        if (columnIndex == 0) marginEnd = (3 * density).toInt()
                        else marginStart = (3 * density).toInt()
                    })
                }
                smallGrid.addView(row, LinearLayout.LayoutParams(-1, 0, 1f).apply {
                    if (rowIndex == 0) bottomMargin = (3 * density).toInt()
                    else topMargin = (3 * density).toInt()
                })
            }
            preview.addView(smallGrid, LinearLayout.LayoutParams(0, -1, 1f))
            card.addView(preview)
            binding.subfolderList.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = (8 * density).toInt()
            })
        }
    }

    private fun addRootFolderAction() {
        val density = resources.displayMetrics.density
        val context = requireContext()
        val icon = ImageView(context).apply {
            setImageResource(android.R.drawable.ic_input_add)
            setColorFilter(0xFF8291A5.toInt())
            alpha = 0.48f
            background = android.util.TypedValue().let {
                context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
                    .use { array -> array.getDrawable(0) }
            }
            contentDescription = "Create top-level folder"
            isClickable = true
            isFocusable = true
            setPadding((17 * density).toInt(), (17 * density).toInt(),
                (17 * density).toInt(), (17 * density).toInt())
            setOnClickListener { showCreateFolderDialog("") }
        }
        binding.folderList.addView(icon, LinearLayout.LayoutParams(
            (48 * density).toInt(), (48 * density).toInt()
        ).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            bottomMargin = (7 * density).toInt()
        })
    }

    private fun addFolderRow(name: String, path: String, count: Int, folderCount: Int = 0) {
        val density = resources.displayMetrics.density
        val context = requireContext()
        val selected = (currentPath == path || currentPath.startsWith("$path/")) && searchQuery.isEmpty()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((9 * density).toInt(), (11 * density).toInt(),
                (7 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                setColor(0xFF292722.toInt())
                cornerRadius = 14 * density
                if (selected) setStroke((2 * density).toInt(), context.getColor(R.color.color_primary))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                clearSelection()
                searchQuery = ""
                currentPath = path
                selectedFilter = "All"
                renderFolderNavigation()
                updateSectionItems()
                binding.rightPaneScroll.scrollTo(0, 0)
            }
            setOnLongClickListener {
                if (path != VaultStore.DEFAULT_SECTION) showSectionActions(path, isRoot = true)
                true
            }
        }
        val icon = ImageView(context).apply {
            setImageResource(if (path == VaultStore.DEFAULT_SECTION) R.drawable.history_icon_white_24dp else R.drawable.vault_folder_outline)
            setColorFilter(if (path == VaultStore.DEFAULT_SECTION) 0xFFD6A45C.toInt() else 0xFFD6A45C.toInt())
            layoutParams = LinearLayout.LayoutParams((25 * density).toInt(), (25 * density).toInt()).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = (7 * density).toInt()
            }
        }
        val title = TextView(context).apply {
            text = name
            textSize = 15f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFE8DCC8.toInt())
        }
        val subtitle = TextView(context).apply {
            text = if (folderCount > 0) "$count files · $folderCount folders" else "$count files"
            textSize = 10f
            maxLines = 2
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFFB5AA98.toInt())
        }
        card.addView(icon)
        card.addView(title)
        card.addView(subtitle)
        val params = LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = (7 * density).toInt()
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
                clearSelection()
                searchQuery = input.text.toString().trim()
                currentPath = ""
                renderFolderNavigation()
                updateSectionItems()
            }
            .setNeutralButton("Clear") { _, _ ->
                clearSelection()
                searchQuery = ""
                currentPath = ""
                renderFolderNavigation()
                updateSectionItems()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCreateFolderDialog(parentPath: String) {
        val density = resources.displayMetrics.density
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.vault_section_name_hint)
            setSingleLine(true)
            gravity = android.view.Gravity.CENTER_VERTICAL
            minHeight = (48 * density).toInt()
        }
        val inputContainer = android.widget.FrameLayout(requireContext()).apply {
            setPadding((24 * density).toInt(), (8 * density).toInt(),
                (24 * density).toInt(), (8 * density).toInt())
            addView(input, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER
            ))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (parentPath.isEmpty()) "New top-level folder" else "New subfolder")
            .setView(inputContainer)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    viewModel.createFolder(parentPath, name)
                    if (parentPath.isEmpty()) currentPath = name
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSectionActions(name: String, isRoot: Boolean) {
        val actions = if (isRoot) {
            arrayOf(getString(R.string.rename), getString(R.string.delete))
        } else {
            arrayOf(getString(R.string.rename), "Move folder", getString(R.string.delete))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setItems(actions) { _, which ->
                when (if (isRoot && which == 1) 2 else which) {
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
        if (entries.isEmpty()) return

        val context = requireContext()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        var destinationPath = VaultStore.DEFAULT_SECTION
        val expandedPaths = mutableSetOf<String>()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(12))
            layoutParams = ViewGroup.LayoutParams(-1, dp(560))
        }
        val title = TextView(context).apply {
            text = "Move to"
            textSize = 20f
            setTextColor(0xFFF1F3F6.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        container.addView(title)

        val sectionHeading = TextView(context).apply {
            text = "FOLDERS"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(0xFFB5AA98.toInt())
            setPadding(0, dp(18), 0, dp(8))
        }
        container.addView(sectionHeading)

        val folderList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = android.widget.ScrollView(context).apply {
            isFillViewport = false
            clipToPadding = false
            addView(folderList, ViewGroup.LayoutParams(-1, -2))
        }
        container.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val buttonRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val cancelButton = MaterialButton(context).apply {
            text = "Cancel"
            isAllCaps = false
            setTextColor(0xFFB5C2D3.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF303744.toInt())
        }
        val moveButton = MaterialButton(context).apply {
            text = "Move here"
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF426EB8.toInt())
        }
        buttonRow.addView(cancelButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            marginEnd = dp(8)
        })
        buttonRow.addView(moveButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        container.addView(buttonRow, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })

        val dialog = MaterialAlertDialogBuilder(context).setView(container).create()
        cancelButton.setOnClickListener { dialog.dismiss() }
        moveButton.setOnClickListener {
            moveButton.isEnabled = false
            viewModel.moveToSection(entries, destinationPath) {
                dialog.dismiss()
                clearSelection()
                showToast(if (entries.size == 1) "Moved 1 item" else "Moved ${entries.size} items")
            }
        }

        fun directChildren(parent: String): List<String> =
            sectionNames.filter {
                it != VaultStore.DEFAULT_SECTION &&
                    it.substringBeforeLast('/', "") == parent
            }.sortedBy { it.substringAfterLast('/').lowercase() }

        fun descendantItemCount(path: String): Int =
            allEntries.count { it.section == path || it.section.startsWith("$path/") }

        lateinit var renderFolders: () -> Unit
        renderFolders = {
            folderList.removeAllViews()

            val rootDestination = TextView(context).apply {
                text = "Vault root"
                textSize = 14f
                setTextColor(if (destinationPath == VaultStore.DEFAULT_SECTION) 0xFFE8DCC8.toInt() else 0xFFB5AA98.toInt())
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    setColor(if (destinationPath == VaultStore.DEFAULT_SECTION) 0x3329241B else 0x00000000)
                    cornerRadius = dp(9).toFloat()
                }
                setOnClickListener {
                    destinationPath = VaultStore.DEFAULT_SECTION
                    renderFolders()
                }
            }
            folderList.addView(rootDestination, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })

            fun addFolderNode(path: String, level: Int) {
                val children = directChildren(path)
                val selected = destinationPath == path
                val isRoot = level == 0
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(dp(10 + level * 20), dp(10), dp(8), dp(10))
                    background = GradientDrawable().apply {
                        setColor(
                            when {
                                isRoot && selected -> 0xFF3A3428.toInt()
                                isRoot -> 0xFF292722.toInt()
                                selected -> 0xFF293D55.toInt()
                                else -> 0xFF202D3D.toInt()
                            }
                        )
                        cornerRadius = dp(10).toFloat()
                        val strokeColor = when {
                            isRoot && selected -> 0xFFD6A45C.toInt()
                            isRoot -> 0x556D604B
                            selected -> 0xFF8EAEF4.toInt()
                            else -> 0x405B8DEF
                        }
                        setStroke(dp(1), strokeColor)
                    }
                    isClickable = true
                    isFocusable = true
                    contentDescription = "Select ${path.substringAfterLast('/')} destination" +
                        if (children.isNotEmpty()) ", expand or collapse subfolders" else ""
                }

                val icon = ImageView(context).apply {
                    setImageResource(R.drawable.vault_folder_outline)
                    setColorFilter(if (isRoot) 0xFFD6A45C.toInt() else 0xFF8EAEF4.toInt())
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                        marginEnd = dp(10)
                    }
                }
                val textGroup = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val name = TextView(context).apply {
                    text = path.substringAfterLast('/')
                    textSize = 14f
                    setTextColor(if (isRoot) 0xFFE8DCC8.toInt() else 0xFFE5EDFA.toInt())
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    maxLines = 1
                }
                val childCount = sectionNames.count { it.startsWith("$path/") }
                val itemCount = descendantItemCount(path)
                val count = TextView(context).apply {
                    text = when (val total = itemCount + childCount) {
                        1 -> "1 item"
                        else -> "$total items"
                    }
                    textSize = 11f
                    setTextColor(if (isRoot) 0xFFB5AA98.toInt() else 0xFF9EACC0.toInt())
                }
                textGroup.addView(name)
                textGroup.addView(count)
                row.addView(icon)
                row.addView(textGroup, LinearLayout.LayoutParams(0, -2, 1f))

                val hasChildren = children.isNotEmpty()
                val expanded = path in expandedPaths
                val arrow = TextView(context).apply {
                    text = if (hasChildren) "›" else ""
                    textSize = 25f
                    gravity = android.view.Gravity.CENTER
                    setTextColor(if (isRoot) 0xFFD6A45C.toInt() else 0xFF8EAEF4.toInt())
                    rotation = if (expanded) 90f else 0f
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                row.addView(arrow)
                row.setOnClickListener {
                    destinationPath = path
                    if (hasChildren) {
                        if (expanded) expandedPaths.remove(path) else expandedPaths.add(path)
                    }
                    renderFolders()
                }
                folderList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = dp(6)
                })

                if (expanded) children.forEach { addFolderNode(it, level + 1) }
            }

            directChildren("").forEach { addFolderNode(it, 0) }
            if (directChildren("").isEmpty()) {
                folderList.addView(TextView(context).apply {
                    text = "No folders created yet"
                    textSize = 13f
                    setTextColor(0xFF8F9BAB.toInt())
                    setPadding(dp(10), dp(18), dp(10), dp(18))
                })
            }
        }

        renderFolders()
        dialog.setOnShowListener {
            dialog.window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.90f).toInt(),
                dp(560).coerceAtMost(resources.displayMetrics.heightPixels - dp(80))
            )
        }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.90f).toInt(),
            dp(560).coerceAtMost(resources.displayMetrics.heightPixels - dp(80))
        )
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
                ImageViewerActivity.putExtras(this, listOf(ContentFileSystemProvider.fileSystem.getPath(uri.toString())), 0)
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
        if (position in adapter.items.indices) {
            adapter.notifyItemChanged(position, adapter.selectionPayload)
        }
        updateSelection()
    }

    private fun clearSelection() {
        val previouslySelected = viewModel.selectedIds.toSet()
        viewModel.selectedIds.clear()
        dragSelecting = false
        adapter.items.forEachIndexed { index, entry ->
            if (entry.id in previouslySelected) {
                adapter.notifyItemChanged(index, adapter.selectionPayload)
            }
        }
        updateSelection()
    }

    private fun updateSelection() {
        // Selection overlays update independently; avoid rebinding thumbnails for selection-only changes.
        val count = viewModel.selectedIds.size
        requireActivity().title = if (count > 0) {
            getString(R.string.trash_selected_format, count)
        } else {
            getString(R.string.vault_title)
        }
        requireView().findViewById<View>(R.id.restoreDeleteBar)
            .showRestoreDeleteBar(count > 0, binding.recyclerView)
        requireActivity().invalidateOptionsMenu()
    }

    private inner class Adapter : RecyclerView.Adapter<Adapter.ViewHolder>() {
        val selectionPayload = Any()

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
            )

        override fun onBindViewHolder(
            holder: ViewHolder,
            position: Int,
            payloads: MutableList<Any>
        ) {
            if (payloads.isNotEmpty() && payloads.all { it === selectionPayload }) {
                updateSelectionOverlay(holder, items[position])
                return
            }
            onBindViewHolder(holder, position)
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
                    memoryCachePolicy(CachePolicy.ENABLED)
                    diskCachePolicy(CachePolicy.ENABLED)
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
            updateSelectionOverlay(holder, entry)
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
                true
            }
        }

        private fun updateSelectionOverlay(holder: ViewHolder, entry: VaultEntry) {
            holder.binding.selectionCheckbox.isVisible = entry.id in viewModel.selectedIds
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
        fun clearPreviewImages(view: View) {
            if (view is ImageView) {
                view.dispose()
                view.setImageDrawable(null)
            } else if (view is ViewGroup) {
                for (index in 0 until view.childCount) clearPreviewImages(view.getChildAt(index))
            }
        }
        clearPreviewImages(binding.subfolderList)
    }
}
