package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_FOLLOW_HOME_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat
import com.drdisagree.pixellauncherenhanced.utils.LauncherUtils.restartLauncher
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.drdisagree.pixellauncherenhanced.utils.SmartDrawerStore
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

    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openOutputStream(uri)?.use {
                        it.write(SmartDrawerStore.exportJson().toByteArray())
                    } != null
                }.getOrDefault(false)
            }
            if (isAdded) {
                Toast.makeText(
                    ctx,
                    if (ok) R.string.smart_drawer_backup_saved else R.string.smart_drawer_backup_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private val restoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = ctx.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    } ?: return@runCatching false
                    SmartDrawerStore.importJson(json)
                }.getOrDefault(false)
            }
            if (isAdded) {
                findPreference<Preference>(SMART_DRAWER_PINNED_APPS)?.updatePinnedSummary()
                Toast.makeText(
                    ctx,
                    if (ok) R.string.smart_drawer_backup_restored else R.string.smart_drawer_backup_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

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

        findPreference<Preference>("smart_drawer_reset_groups")?.setOnPreferenceClickListener {
            val ctx = context ?: return@setOnPreferenceClickListener true
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { SmartDrawerStore.seedAutoGroups(ctx, force = true) }
            }
            true
        }

        findPreference<Preference>("smart_drawer_backup")?.setOnPreferenceClickListener {
            backupLauncher.launch("PLE_SmartDrawer.json")
            true
        }

        findPreference<Preference>("smart_drawer_restore")?.setOnPreferenceClickListener {
            restoreLauncher.launch(arrayOf("application/json", "*/*"))
            true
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

    private fun openPinnedPicker() {
        val ctx = requireContext()
        val initialSelected = parsePinnedApps(RPrefs.getString(SMART_DRAWER_PINNED_APPS, null))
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

            MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.smart_drawer_pinned_select_title)
                .setView(root)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val orderedApps = installedApps.map { it.first }.filter { it in selected }
                    RPrefs.putString(SMART_DRAWER_PINNED_APPS, JSONArray(orderedApps).toString())
                    findPreference<Preference>(SMART_DRAWER_PINNED_APPS)?.updatePinnedSummary()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    companion object {
        fun parsePinnedApps(json: String?): List<String> = runCatching {
            val array = JSONArray(json ?: "[]")
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.distinct()
        }.getOrDefault(emptyList())
    }
}
