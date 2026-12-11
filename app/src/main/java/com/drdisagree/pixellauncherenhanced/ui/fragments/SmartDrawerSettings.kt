package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.pm.ApplicationInfo.CATEGORY_AUDIO
import android.content.pm.ApplicationInfo.CATEGORY_GAME
import android.content.pm.ApplicationInfo.CATEGORY_IMAGE
import android.content.pm.ApplicationInfo.CATEGORY_MAPS
import android.content.pm.ApplicationInfo.CATEGORY_NEWS
import android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY
import android.content.pm.ApplicationInfo.CATEGORY_SOCIAL
import android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED
import android.content.pm.ApplicationInfo.CATEGORY_VIDEO
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_FOLLOW_HOME_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_GROUPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat
import com.drdisagree.pixellauncherenhanced.ui.preferences.PreferenceMenu
import com.drdisagree.pixellauncherenhanced.utils.LauncherUtils.restartLauncher
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class SmartDrawerSettings : ControlledPreferenceFragmentCompat() {

    override val title: String
        get() = getString(R.string.smart_drawer_title)

    override val backButtonEnabled: Boolean
        get() = true

    override val layoutResource: Int
        get() = R.xml.smart_drawer_mods

    override val hasMenu: Boolean
        get() = false

    override val themeResource: Int
        get() = R.style.PrefsThemeCollapsingToolbar

    private val dynamicGroupPrefs = mutableListOf<Preference>()

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)

        listOf(SMART_DRAWER_THEMED_ICONS, SMART_DRAWER_FOLLOW_HOME_ICONS).forEach { key ->
            findPreference<Preference>(key)?.setOnPreferenceChangeListener { _, _ ->
                promptRestartLauncher()
                true
            }
        }

        findPreference<Preference>(SMART_DRAWER_PINNED_APPS)?.apply {
            updatePinnedSummary()
            setOnPreferenceClickListener {
                openPinnedPicker()
                true
            }
        }

        findPreference<Preference>("smart_drawer_add_group")?.setOnPreferenceClickListener {
            openGroupEditor(null)
            true
        }

        findPreference<Preference>("smart_drawer_reset_groups")?.setOnPreferenceClickListener {
            seedAutoGroups(force = true)
            true
        }

        if (RPrefs.getString(SMART_DRAWER_GROUPS, null).isNullOrBlank()) {
            seedAutoGroups(force = false)
        } else {
            refreshGroupList()
        }
    }

    private fun promptRestartLauncher() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.smart_drawer_restart_title)
            .setMessage(R.string.smart_drawer_restart_desc)
            .setPositiveButton(R.string.smart_drawer_restart_now) { _, _ ->
                ctx.restartLauncher()
            }
            .setNegativeButton(R.string.smart_drawer_restart_later, null)
            .show()
    }

    private fun Preference.updatePinnedSummary() {
        val count = parsePinnedApps(RPrefs.getString(SMART_DRAWER_PINNED_APPS, null)).size
        summary = getString(R.string.smart_drawer_app_count, count)
    }

    private fun loadInstalledLauncherApps(): List<Pair<String, String>> {
        val ctx = context ?: return emptyList()
        val pm = ctx.packageManager
        val launcherApps = ctx.getSystemService(LauncherApps::class.java)
        val activities = launcherApps?.getActivityList(null, Process.myUserHandle()).orEmpty()
        return activities
            .mapNotNull { info ->
                val pkg = info.applicationInfo?.packageName ?: return@mapNotNull null
                val label = info.label?.toString() ?: info.applicationInfo.loadLabel(pm).toString()
                pkg to label
            }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    private fun seedAutoGroups(force: Boolean) {
        val ctx = context ?: return
        val pm = ctx.packageManager
        lifecycleScope.launch {
            val autoGroups = withContext(Dispatchers.IO) {
                if (!force && !RPrefs.getString(SMART_DRAWER_GROUPS, null).isNullOrBlank()) {
                    return@withContext null
                }
                val buckets = LinkedHashMap<Int, MutableList<String>>().apply {
                    CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
                }
                loadInstalledLauncherApps().forEach { (pkg, _) ->
                    val cat = resolveCategory(pm, pkg)
                    buckets.getOrPut(cat) { mutableListOf() }.add(pkg)
                }

                var nextId = 1
                buckets.entries.mapNotNull { (cat, pkgs) ->
                    if (pkgs.isEmpty()) null else DrawerFolder(id = nextId++, title = categoryTitle(cat), apps = pkgs)
                }
            }
            if (!isAdded) return@launch
            if (autoGroups != null) {
                saveGroups(autoGroups)
            } else {
                refreshGroupList()
            }
        }
    }

    private fun resolveCategory(pm: PackageManager, pkg: String): Int = runCatching {
        when (val cat = pm.getApplicationInfo(pkg, 0).category) {
            CATEGORY_AUDIO, CATEGORY_VIDEO, CATEGORY_IMAGE -> CATEGORY_VIDEO
            CATEGORY_GAME, CATEGORY_MAPS, CATEGORY_NEWS, CATEGORY_PRODUCTIVITY, CATEGORY_SOCIAL -> cat
            else -> CATEGORY_UNDEFINED
        }
    }.getOrDefault(CATEGORY_UNDEFINED)

    private fun categoryTitle(category: Int): String = getString(
        when (category) {
            CATEGORY_GAME -> R.string.smart_drawer_category_games
            CATEGORY_SOCIAL -> R.string.smart_drawer_category_social
            CATEGORY_VIDEO -> R.string.smart_drawer_category_media
            CATEGORY_NEWS -> R.string.smart_drawer_category_news
            CATEGORY_MAPS -> R.string.smart_drawer_category_travel
            CATEGORY_PRODUCTIVITY -> R.string.smart_drawer_category_productivity
            else -> R.string.smart_drawer_category_other
        }
    )

    private fun loadGroups(): List<DrawerFolder> =
        DrawerFolder.parse(RPrefs.getString(SMART_DRAWER_GROUPS, null))

    private fun saveGroups(groups: List<DrawerFolder>) {
        RPrefs.putString(SMART_DRAWER_GROUPS, DrawerFolder.serialize(groups))
        refreshGroupList()
    }

    private fun refreshGroupList() {
        val category = findPreference<PreferenceCategory>("smart_drawer_groups_category") ?: return
        dynamicGroupPrefs.forEach { category.removePreference(it) }
        dynamicGroupPrefs.clear()

        loadGroups().forEach { group ->
            val pref = PreferenceMenu(requireContext()).apply {
                key = "smart_drawer_group_${group.id}"
                title = group.title
                summary = getString(R.string.smart_drawer_app_count, group.apps.size)
                isIconSpaceReserved = false
                setOnPreferenceClickListener {
                    openGroupEditor(group)
                    true
                }
            }
            category.addPreference(pref)
            dynamicGroupPrefs.add(pref)
        }
    }

    private fun openPinnedPicker() {
        val currentPinned = parsePinnedApps(RPrefs.getString(SMART_DRAWER_PINNED_APPS, null))
        showSearchableAppPicker(
            dialogTitle = getString(R.string.smart_drawer_pinned_select_title),
            initialName = null,
            initialSelected = currentPinned,
            showDelete = false,
            onDelete = null
        ) { _, selected ->
            RPrefs.putString(SMART_DRAWER_PINNED_APPS, JSONArray(selected).toString())
            findPreference<Preference>(SMART_DRAWER_PINNED_APPS)?.updatePinnedSummary()
        }
    }

    private fun openGroupEditor(existing: DrawerFolder?) {
        showSearchableAppPicker(
            dialogTitle = getString(
                if (existing == null) R.string.smart_drawer_add_group_title else R.string.smart_drawer_edit_group
            ),
            initialName = existing?.title.orEmpty(),
            initialSelected = existing?.apps.orEmpty(),
            showDelete = existing != null,
            onDelete = {
                if (existing != null) {
                    saveGroups(loadGroups().filterNot { it.id == existing.id })
                }
            }
        ) { name, selected ->
            if (name.isEmpty() || selected.isEmpty()) return@showSearchableAppPicker
            val current = loadGroups().toMutableList()
            if (existing == null) {
                val nextId = (current.maxOfOrNull { it.id } ?: 0) + 1
                current.add(DrawerFolder(id = nextId, title = name, apps = selected))
            } else {
                val idx = current.indexOfFirst { it.id == existing.id }
                val updated = existing.copy(title = name, apps = selected)
                if (idx >= 0) current[idx] = updated else current.add(updated)
            }
            saveGroups(current)
        }
    }

    private fun showSearchableAppPicker(
        dialogTitle: String,
        initialName: String?,
        initialSelected: List<String>,
        showDelete: Boolean,
        onDelete: (() -> Unit)?,
        onSave: (String, List<String>) -> Unit
    ) {
        val ctx = requireContext()
        lifecycleScope.launch {
            val installedApps = withContext(Dispatchers.IO) { loadInstalledLauncherApps() }
            if (!isAdded) return@launch

            val selected = initialSelected.toMutableSet()
            var filtered = installedApps

            val pad = dpToPx(20)
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, dpToPx(8), pad, 0)
            }

            val nameInput = if (initialName != null) {
                EditText(ctx).apply {
                    hint = getString(R.string.smart_drawer_group_name_hint)
                    setText(initialName)
                    setSingleLine()
                }.also { root.addView(it) }
            } else null

            val searchInput = EditText(ctx).apply {
                hint = getString(R.string.smart_drawer_search_apps_hint)
                setSingleLine()
            }
            root.addView(searchInput)

            val listAdapter = ArrayAdapter(
                ctx,
                android.R.layout.simple_list_item_multiple_choice,
                filtered.map { it.second }.toMutableList()
            )
            val listView = ListView(ctx).apply {
                choiceMode = ListView.CHOICE_MODE_MULTIPLE
                adapter = listAdapter
            }
            fun syncChecked() {
                for (i in filtered.indices) {
                    listView.setItemChecked(i, filtered[i].first in selected)
                }
            }
            syncChecked()

            listView.setOnItemClickListener { _, _, position, _ ->
                val pkg = filtered.getOrNull(position)?.first ?: return@setOnItemClickListener
                if (listView.isItemChecked(position)) selected.add(pkg) else selected.remove(pkg)
            }

            searchInput.doAfterTextChanged { text ->
                val q = text?.toString()?.trim().orEmpty().lowercase()
                filtered = if (q.isEmpty()) installedApps else installedApps.filter {
                    it.second.lowercase().contains(q) || it.first.lowercase().contains(q)
                }
                listAdapter.clear()
                listAdapter.addAll(filtered.map { it.second })
                listAdapter.notifyDataSetChanged()
                syncChecked()
            }

            root.addView(
                listView,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(340))
            )

            val builder = MaterialAlertDialogBuilder(ctx)
                .setTitle(dialogTitle)
                .setView(root)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val name = nameInput?.text?.toString()?.trim().orEmpty()
                    val orderedApps = installedApps.map { it.first }.filter { it in selected }
                    onSave(name, orderedApps)
                }
                .setNegativeButton(android.R.string.cancel, null)

            if (showDelete && onDelete != null) {
                builder.setNeutralButton(R.string.smart_drawer_delete_group) { _, _ -> onDelete() }
            }

            builder.show()
        }
    }

    companion object {
        private val CATEGORY_ORDER = intArrayOf(
            CATEGORY_GAME,
            CATEGORY_SOCIAL,
            CATEGORY_VIDEO,
            CATEGORY_PRODUCTIVITY,
            CATEGORY_NEWS,
            CATEGORY_MAPS,
            CATEGORY_UNDEFINED
        )

        fun parsePinnedApps(json: String?): List<String> = runCatching {
            val array = JSONArray(json ?: "[]")
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.distinct()
        }.getOrDefault(emptyList())
    }
}
