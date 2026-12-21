/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import java.util.Locale
import java8.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.filelist.FileListActivity

open class MediaFoldersActivity : AppActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize AppCompat's sub-decor before attaching a fragment to android.R.id.content.
        // Other Ordo activities do this explicitly; without it, setting the fragment toolbar as
        // the support action bar can crash when this activity is first opened.
        findViewById<View>(android.R.id.content)

        if (savedInstanceState == null) {
            val category = intent.getStringExtra(EXTRA_CATEGORY)
                ?.let { name -> HomeCategory.entries.firstOrNull { it.name == name } }
                ?.takeIf { it == HomeCategory.IMAGES || it == HomeCategory.VIDEOS }
                ?: HomeCategory.IMAGES
            supportFragmentManager.commit {
                add(android.R.id.content, MediaFoldersFragment.newInstance(category))
            }
        }
    }

    companion object {
        private const val EXTRA_CATEGORY = "media_folders_category"

        fun createIntent(context: Context, category: HomeCategory): Intent =
            Intent(context, MediaFoldersActivity::class.java)
                .putExtra(EXTRA_CATEGORY, category.name)
    }
}

private class MediaFoldersFragment : Fragment() {
    private lateinit var category: HomeCategory
    private lateinit var toolbar: Toolbar
    private lateinit var recyclerView: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var empty: TextView
    private val adapter = MediaFolderAdapter { folder ->
        startActivity(FileListActivity.createViewIntent(folder.path))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = requireArguments().getString(ARG_CATEGORY)
        category = HomeCategory.entries.firstOrNull { it.name == name }
            ?.takeIf { it == HomeCategory.IMAGES || it == HomeCategory.VIDEOS }
            ?: HomeCategory.IMAGES
    }

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.themeColor(android.R.attr.colorBackground))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        toolbar = Toolbar(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, context.dp(56)
            )
            setBackgroundColor(context.themeColor(com.google.android.material.R.attr.colorSurface))
            setTitleTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurface))
        }
        val content = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
            adapter = this@MediaFoldersFragment.adapter
            clipToPadding = false
            setPadding(context.dp(16), context.dp(20), context.dp(16), context.dp(20))
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        progress = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.VISIBLE
        }
        empty = TextView(context).apply {
            gravity = Gravity.CENTER
            text = "No folders found"
            textSize = 16f
            setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            visibility = View.GONE
        }
        content.addView(recyclerView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        content.addView(progress, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        content.addView(empty, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(toolbar)
        root.addView(content)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(toolbar)
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
        activity.title = getString(category.titleRes)
        toolbar.setNavigationOnClickListener { activity.finish() }

        viewLifecycleOwner.lifecycleScope.launch {
            val folders = withContext(Dispatchers.IO) {
                HomeRepository(requireContext()).loadCategoryPaths(
                    category = category,
                    includeHidden = true
                ).asSequence()
                    .filter { runCatching { it.toFile().isFile }.getOrDefault(false) }
                    .mapNotNull { path -> path.parent?.let { it to path } }
                    .groupBy({ it.first }, { it.second })
                    .map { (path, files) ->
                        MediaFolder(
                            path,
                            path.fileName?.toString()?.ifBlank { path.toString() } ?: path.toString(),
                            files.size
                        )
                    }
                    .sortedBy { it.name.lowercase(Locale.ROOT) }
            }
            adapter.submit(folders)
            progress.isVisible = false
            empty.isVisible = folders.isEmpty()
        }
    }

    companion object {
        private const val ARG_CATEGORY = "category"

        fun newInstance(category: HomeCategory) = MediaFoldersFragment().apply {
            arguments = Bundle().apply { putString(ARG_CATEGORY, category.name) }
        }
    }
}

private data class MediaFolder(val path: Path, val name: String, val fileCount: Int)

private class MediaFolderAdapter(
    private val onClick: (MediaFolder) -> Unit
) : RecyclerView.Adapter<MediaFolderAdapter.Holder>() {
    private var folders: List<MediaFolder> = emptyList()

    fun submit(items: List<MediaFolder>) {
        folders = items
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val context = parent.context
        val card = MaterialCardView(context).apply {
            layoutParams = RecyclerView.LayoutParams(context.dp(176), context.dp(184)).apply {
                marginEnd = context.dp(12)
            }
            radius = context.dp(18).toFloat()
            cardElevation = context.dp(2).toFloat()
            strokeWidth = context.dp(1)
            setCardBackgroundColor(context.themeColor(com.google.android.material.R.attr.colorSurface))
            strokeColor = context.themeColor(com.google.android.material.R.attr.colorOutline)
            isClickable = true
            isFocusable = true
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(14), context.dp(18), context.dp(14), context.dp(14))
        }
        val icon = ImageView(context).apply {
            setImageResource(R.drawable.directory_icon_white_24dp)
            imageTintList = android.content.res.ColorStateList.valueOf(
                context.themeColor(android.R.attr.colorAccent)
            )
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(context.dp(72), context.dp(72))
        }
        val name = TextView(context).apply {
            textSize = 15f
            maxLines = 2
            gravity = Gravity.CENTER
            setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurface))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = context.dp(10) }
        }
        val count = TextView(context).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
        content.addView(icon)
        content.addView(name)
        content.addView(count)
        card.addView(content)
        return Holder(card, name, count)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val folder = folders[position]
        holder.name.text = folder.name
        holder.count.text = holder.itemView.context.resources.getQuantityString(
            R.plurals.media_folder_count, folder.fileCount, folder.fileCount
        )
        holder.itemView.contentDescription = "${folder.name}, ${folder.fileCount} files"
        holder.itemView.setOnClickListener { onClick(folder) }
    }

    override fun getItemCount(): Int = folders.size

    class Holder(view: View, val name: TextView, val count: TextView) : RecyclerView.ViewHolder(view)
}

private fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density + 0.5f).toInt()

private fun Context.themeColor(attribute: Int): Int {
    val value = TypedValue()
    theme.resolveAttribute(attribute, value, true)
    return value.data
}
