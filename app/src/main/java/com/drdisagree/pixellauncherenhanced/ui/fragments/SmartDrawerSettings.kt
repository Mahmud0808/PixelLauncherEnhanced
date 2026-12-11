package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.Intent
import android.content.pm.ApplicationInfo.CATEGORY_AUDIO
import android.content.pm.ApplicationInfo.CATEGORY_GAME
import android.content.pm.ApplicationInfo.CATEGORY_IMAGE
import android.content.pm.ApplicationInfo.CATEGORY_MAPS
import android.content.pm.ApplicationInfo.CATEGORY_NEWS
import android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY
import android.content.pm.ApplicationInfo.CATEGORY_SOCIAL
import android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED
import android.content.pm.ApplicationInfo.CATEGORY_VIDEO
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_GROUPS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat
import com.drdisagree.pixellauncherenhanced.ui.preferences.PreferenceMenu
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private fun seedAutoGroups(force: Boolean) {
        val ctx = context ?: return
        val pm = ctx.packageManager
        viewLifecycleOwner.lifecycleScope.launch {
            val autoGroups = withContext(Dispatchers.IO) {
                if (!force && !RPrefs.getString(SMART_DRAWER_GROUPS, null).isNullOrBlank()) {
                    return@withContext null
                }
                val buckets = LinkedHashMap<Int, MutableList<String>>().apply {
                    CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
                }
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0)
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        pkg to info.loadLabel(pm).toString()
                    }
                    .distinctBy { it.first }
                    .sortedBy { it.second.lowercase() }
                    .forEach { (pkg, _) ->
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

    private fun openGroupEditor(existing: DrawerFolder?) {
        val ctx = requireContext()
        val pm = ctx.packageManager

        viewLifecycleOwner.lifecycleScope.launch {
            val installedApps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0)
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        val label = info.loadLabel(pm).toString()
                        pkg to label
                    }
                    .distinctBy { it.first }
                    .sortedBy { it.second.lowercase() }
            }

            if (!isAdded) return@launch

            val selected = existing?.apps?.toMutableSet() ?: mutableSetOf()
            val labels = installedApps.map { it.second }.toTypedArray()
            val checked = BooleanArray(installedApps.size) { installedApps[it].first in selected }

            val nameInput = EditText(ctx).apply {
                hint = getString(R.string.smart_drawer_group_name_hint)
                setText(existing?.title.orEmpty())
                setSingleLine()
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val pad = dpToPx(20)
                setPadding(pad, dpToPx(8), pad, dpToPx(4))
                addView(nameInput)
            }

            val builder = MaterialAlertDialogBuilder(ctx)
                .setTitle(if (existing == null) R.string.smart_drawer_add_group_title else R.string.smart_drawer_edit_group)
                .setCustomTitle(header)
                .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    val pkg = installedApps[which].first
                    if (isChecked) selected.add(pkg) else selected.remove(pkg)
                }
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val name = nameInput.text.toString().trim()
                    if (name.isEmpty() || selected.isEmpty()) return@setPositiveButton
                    val current = loadGroups().toMutableList()
                    val orderedApps = installedApps.map { it.first }.filter { it in selected }
                    if (existing == null) {
                        val nextId = (current.maxOfOrNull { it.id } ?: 0) + 1
                        current.add(DrawerFolder(id = nextId, title = name, apps = orderedApps))
                    } else {
                        val idx = current.indexOfFirst { it.id == existing.id }
                        val updated = existing.copy(title = name, apps = orderedApps)
                        if (idx >= 0) current[idx] = updated else current.add(updated)
                    }
                    saveGroups(current)
                }
                .setNegativeButton(android.R.string.cancel, null)

            if (existing != null) {
                builder.setNeutralButton(R.string.smart_drawer_delete_group) { _, _ ->
                    saveGroups(loadGroups().filterNot { it.id == existing.id })
                }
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
    }
}
