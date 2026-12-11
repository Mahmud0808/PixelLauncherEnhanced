package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.Intent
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

        refreshGroupList()
    }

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
}
