/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.SettingsFragmentBinding
import me.zhanghai.android.files.databinding.SettingsSearchItemBinding
import me.zhanghai.android.files.ui.FixQueryChangeSearchView
import me.zhanghai.android.files.ui.ScrollingViewOnApplyWindowInsetsListener
import me.zhanghai.android.files.util.startActivitySafe

class SettingsFragment : Fragment() {
    private lateinit var binding: SettingsFragmentBinding

    private val section: String?
        get() = (requireActivity() as SettingsActivity).section

    /** What is typed into the search; null while the search is closed. Kept across rotation and process death. */
    private var query: String? = null

    private var searchItem: MenuItem? = null

    private val searchAdapter = SearchAdapter()

    // Read once per page, on the first search: the texts are in the language this page was created with.
    private val searchIndex by lazy(LazyThreadSafetyMode.NONE) { SettingsSearch.index(requireContext(), section) }

    // Back closes the search first.
    private val closeSearchOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            searchItem?.collapseActionView()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        query = savedInstanceState?.getString(STATE_QUERY)
        @Suppress("DEPRECATION")
        setHasOptionsMenu(true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putString(STATE_QUERY, query)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        SettingsFragmentBinding.inflate(inflater, container, false)
            .also { binding = it }
            .root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (childFragmentManager.findFragmentById(R.id.preferenceContainer) == null) {
            val fragment = when (section) {
                SettingsActivity.SECTION_LAUNCHER_ICONS -> LauncherIconsPreferenceFragment()
                else -> SettingsPreferenceFragment()
            }
            childFragmentManager.commit { add(R.id.preferenceContainer, fragment) }
        }

        binding.searchResults.layoutManager = LinearLayoutManager(requireContext())
        binding.searchResults.adapter = searchAdapter
        binding.searchResults.setOnApplyWindowInsetsListener(
            ScrollingViewOnApplyWindowInsetsListener(binding.searchResults)
        )
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closeSearchOnBack)
        showSearchResults()
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val activity = requireActivity() as AppCompatActivity
        activity.setSupportActionBar(binding.toolbar)
        activity.supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        // The overview keeps the activity's own title.
        section?.let { activity.title = getString(SettingsActivity.titleRes(it)) }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.settings, menu)
        val item = menu.findItem(R.id.action_search)
        searchItem = item
        val searchView = item.actionView as FixQueryChangeSearchView
        searchView.queryHint = getString(R.string.settings_search_hint)
        searchView.maxWidth = Int.MAX_VALUE
        // After a rotation, a restart for a new theme or a rebuilt menu the search comes back with its text.
        val restored = query
        item.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                if (query == null) query = ""
                closeSearchOnBack.isEnabled = true
                return true
            }

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                query = null
                closeSearchOnBack.isEnabled = false
                showSearchResults()
                return true
            }
        })
        if (restored != null) {
            item.expandActionView()
            searchView.setQuery(restored, false)
            // With hits on screen the keyboard stays away until the field is tapped again.
            if (restored.isNotBlank()) searchView.clearFocus()
        }
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(text: String): Boolean {
                searchView.clearFocus()
                return true
            }

            override fun onQueryTextChange(text: String): Boolean {
                // The view clears its text while it expands or collapses; that is not the user typing.
                if (!searchView.shouldIgnoreQueryChange && query != null && text != query) {
                    query = text
                    showSearchResults()
                }
                return true
            }
        })
    }

    /** While something is typed the hits take the place of the page; an empty search shows the page itself. */
    private fun showSearchResults() {
        val words = query.orEmpty().trim()
        val isSearching = words.isNotEmpty()
        val hits = if (isSearching) SettingsSearch.search(searchIndex, words) else emptyList()
        searchAdapter.hits = hits
        binding.preferenceContainer.isVisible = !isSearching
        binding.searchResults.isVisible = isSearching && hits.isNotEmpty()
        binding.searchEmpty.isVisible = isSearching && hits.isEmpty()
        binding.appBarLayout.setLiftOnScrollTargetViewId(
            if (isSearching) R.id.searchResults else androidx.preference.R.id.recycler_view
        )
        if (hits.isNotEmpty()) {
            // TalkBack says how many settings were found; the empty text announces itself (live region).
            ViewCompat.setAccessibilityPaneTitle(
                binding.searchResults,
                resources.getQuantityString(R.plurals.settings_search_results, hits.size, hits.size)
            )
        }
    }

    private fun openHit(hit: SettingsSearchEntry) {
        if (hit.section != section) {
            // The search stays open underneath, without the keyboard: Back returns to the hits.
            searchItem?.actionView?.clearFocus()
            startActivitySafe(SettingsActivity.createIntent(hit.section, hit.target))
            return
        }
        searchItem?.collapseActionView()
        (childFragmentManager.findFragmentById(R.id.preferenceContainer) as? SettingsPreferenceFragment)
            ?.highlightPreference(hit.target)
    }

    private inner class SearchAdapter : RecyclerView.Adapter<SearchAdapter.ViewHolder>() {
        var hits: List<SettingsSearchEntry> = emptyList()
            @Suppress("NotifyDataSetChanged")
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        override fun getItemCount(): Int = hits.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(SettingsSearchItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val hit = hits[position]
            val binding = holder.binding
            // The way to the setting: its page and, where the page has headings, the one it stands under.
            binding.pageText.text =
                listOfNotNull(getString(SettingsActivity.titleRes(hit.section)), hit.group).joinToString(" › ")
            binding.titleText.text = hit.title
            binding.titleText.isVisible = hit.title != null
            // Only for a row that is nothing but its text: many summaries in the XML are placeholders that the
            // page replaces with the current value, and a hit must not show a value that is not the real one.
            val summary = hit.summaries.firstOrNull().takeIf { hit.title == null }
            binding.summaryText.text = summary
            binding.summaryText.isVisible = summary != null
            binding.root.setOnClickListener { openHit(hit) }
        }

        inner class ViewHolder(val binding: SettingsSearchItemBinding) : RecyclerView.ViewHolder(binding.root)
    }

    companion object {
        private const val STATE_QUERY = "query"
    }
}
