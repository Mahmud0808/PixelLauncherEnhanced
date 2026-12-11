package com.drdisagree.pixellauncherenhanced.utils

import android.content.Context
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
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserManager
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_EXCLUDED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_FOLLOW_HOME_ICONS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_GROUPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_ENABLED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_THEMED_ICONS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.model.AppInfoModel
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import org.json.JSONArray
import org.json.JSONObject

object SmartDrawerStore {

    private val CATEGORY_ORDER = intArrayOf(
        CATEGORY_GAME,
        CATEGORY_SOCIAL,
        CATEGORY_VIDEO,
        CATEGORY_PRODUCTIVITY,
        CATEGORY_NEWS,
        CATEGORY_MAPS,
        CATEGORY_UNDEFINED
    )

    fun load(): List<DrawerFolder> = DrawerFolder.parse(RPrefs.getString(SMART_DRAWER_GROUPS, null))

    fun save(groups: List<DrawerFolder>) {
        RPrefs.putString(SMART_DRAWER_GROUPS, DrawerFolder.serialize(groups))
    }

    fun create(title: String): DrawerFolder {
        val groups = load()
        val group = DrawerFolder((groups.maxOfOrNull { it.id } ?: 0) + 1, title)
        save(groups + group)
        return group
    }

    fun update(id: Int, transform: (DrawerFolder) -> DrawerFolder) {
        save(load().map { if (it.id == id) transform(it) else it })
    }

    fun loadExcluded(): Set<String> = parsePackageSet(RPrefs.getString(SMART_DRAWER_EXCLUDED_APPS, null))

    fun parsePackageSet(json: String?): Set<String> = runCatching {
        val array = JSONArray(json ?: "[]")
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()
    }.getOrDefault(emptySet())

    fun saveExcluded(excluded: Set<String>) {
        RPrefs.putString(SMART_DRAWER_EXCLUDED_APPS, JSONArray(excluded.toList()).toString())
    }

    fun delete(id: Int) {
        val groups = load()
        val removed = groups.firstOrNull { it.id == id }?.apps.orEmpty()
        val remaining = groups.filterNot { it.id == id }
        val stillPresent = remaining.flatMap { it.apps }.toSet()
        val newlyExcluded = removed.filterNot { it in stillPresent }
        if (newlyExcluded.isNotEmpty()) {
            saveExcluded(loadExcluded() + newlyExcluded)
        }
        save(remaining)
    }

    fun toggleApp(id: Int, packageName: String, selected: Boolean) {
        val groups = load()
        val updated = groups.map { group ->
            when {
                group.id == id && selected -> group.copy(apps = group.apps - packageName + packageName)
                group.id == id -> group.copy(apps = group.apps - packageName)
                selected -> group.copy(apps = group.apps - packageName)
                else -> group
            }
        }
        save(updated)
        val excluded = loadExcluded().toMutableSet()
        if (selected) {
            excluded.remove(packageName)
        } else if (updated.none { packageName in it.apps }) {
            excluded.add(packageName)
        }
        saveExcluded(excluded)
    }

    fun loadAllDrawerApps(context: Context): List<AppInfoModel> {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
        val userManager = context.getSystemService(UserManager::class.java)
        val profiles = userManager?.userProfiles?.takeIf { it.isNotEmpty() } ?: listOf(Process.myUserHandle())
        val seen = HashSet<String>()
        val result = ArrayList<AppInfoModel>()

        profiles.forEach { profile ->
            runCatching { launcherApps.getActivityList(null, profile) }.getOrNull()?.forEach { info ->
                val pkg = info.applicationInfo?.packageName ?: return@forEach
                if (!seen.add(pkg)) return@forEach
                val label = info.label?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                val icon = runCatching { info.getBadgedIcon(0) }.getOrNull()
                    ?: info.applicationInfo.loadIcon(context.packageManager)
                result.add(AppInfoModel(label, pkg, icon, false))
            }
        }
        return result
    }

    fun syncNewApps(context: Context): List<DrawerFolder> {
        val groups = load().toMutableList()
        if (groups.isEmpty()) return groups
        val known = groups.flatMap { it.apps }.toSet() + loadExcluded()
        val pm = context.packageManager
        var changed = false

        loadAllDrawerApps(context)
            .filter { it.packageName !in known }
            .sortedBy { it.appName.lowercase() }
            .forEach { app ->
                val cat = resolveCategory(pm, app.packageName)
                val title = categoryTitle(context, cat)
                val idx = groups.indexOfFirst { it.title.equals(title, ignoreCase = true) }
                if (idx >= 0) {
                    groups[idx] = groups[idx].copy(apps = groups[idx].apps + app.packageName)
                } else {
                    val nextId = (groups.maxOfOrNull { it.id } ?: 0) + 1
                    groups.add(DrawerFolder(id = nextId, title = title, apps = listOf(app.packageName)))
                }
                changed = true
            }
        if (changed) save(groups)
        return groups
    }

    fun seedAutoGroups(context: Context, force: Boolean = false): List<DrawerFolder> {
        if (!force && !RPrefs.getString(SMART_DRAWER_GROUPS, null).isNullOrBlank()) {
            return syncNewApps(context)
        }
        if (force) saveExcluded(emptySet())
        val pm = context.packageManager
        val buckets = LinkedHashMap<Int, MutableList<String>>().apply {
            CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
        }
        loadAllDrawerApps(context)
            .sortedBy { it.appName.lowercase() }
            .forEach { app ->
                val cat = resolveCategory(pm, app.packageName)
                buckets.getOrPut(cat) { mutableListOf() }.add(app.packageName)
            }

        var nextId = 1
        val groups = buckets.entries.mapNotNull { (cat, pkgs) ->
            if (pkgs.isEmpty()) null else DrawerFolder(id = nextId++, title = categoryTitle(context, cat), apps = pkgs)
        }
        save(groups)
        return groups
    }

    fun exportJson(): String = JSONObject()
        .put("type", "ple_smart_drawer")
        .put("version", 1)
        .put(SMART_DRAWER_ENABLED, RPrefs.getBoolean(SMART_DRAWER_ENABLED, false))
        .put(SMART_DRAWER_GROUPS, JSONArray(DrawerFolder.serialize(load())))
        .put(SMART_DRAWER_EXCLUDED_APPS, JSONArray(loadExcluded().toList()))
        .put(SMART_DRAWER_PINNED_ENABLED, RPrefs.getBoolean(SMART_DRAWER_PINNED_ENABLED, false))
        .put(SMART_DRAWER_PINNED_APPS, JSONArray(RPrefs.getString(SMART_DRAWER_PINNED_APPS, "[]") ?: "[]"))
        .put(SMART_DRAWER_THEMED_ICONS, RPrefs.getBoolean(SMART_DRAWER_THEMED_ICONS, false))
        .put(SMART_DRAWER_FOLLOW_HOME_ICONS, RPrefs.getBoolean(SMART_DRAWER_FOLLOW_HOME_ICONS, false))
        .toString(2)

    fun importJson(json: String): Boolean {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return false
        if (root.optString("type") != "ple_smart_drawer") return false
        val groups = DrawerFolder.parse(root.optJSONArray(SMART_DRAWER_GROUPS)?.toString())
        val excluded = parsePackageSet(root.optJSONArray(SMART_DRAWER_EXCLUDED_APPS)?.toString())
        val pinned = root.optJSONArray(SMART_DRAWER_PINNED_APPS)?.toString() ?: "[]"
        val editor = RPrefs.getPrefs.edit()
        if (root.has(SMART_DRAWER_ENABLED)) editor.putBoolean(SMART_DRAWER_ENABLED, root.optBoolean(SMART_DRAWER_ENABLED))
        editor.putString(SMART_DRAWER_GROUPS, DrawerFolder.serialize(groups))
        editor.putString(SMART_DRAWER_EXCLUDED_APPS, JSONArray(excluded.toList()).toString())
        editor.putBoolean(SMART_DRAWER_PINNED_ENABLED, root.optBoolean(SMART_DRAWER_PINNED_ENABLED, false))
        editor.putString(SMART_DRAWER_PINNED_APPS, pinned)
        editor.putBoolean(SMART_DRAWER_THEMED_ICONS, root.optBoolean(SMART_DRAWER_THEMED_ICONS, false))
        editor.putBoolean(SMART_DRAWER_FOLLOW_HOME_ICONS, root.optBoolean(SMART_DRAWER_FOLLOW_HOME_ICONS, false))
        return editor.commit()
    }

    private fun resolveCategory(pm: PackageManager, pkg: String): Int = runCatching {
        when (val cat = pm.getApplicationInfo(pkg, 0).category) {
            CATEGORY_AUDIO, CATEGORY_VIDEO, CATEGORY_IMAGE -> CATEGORY_VIDEO
            CATEGORY_GAME, CATEGORY_MAPS, CATEGORY_NEWS, CATEGORY_PRODUCTIVITY, CATEGORY_SOCIAL -> cat
            else -> CATEGORY_UNDEFINED
        }
    }.getOrDefault(CATEGORY_UNDEFINED)

    private fun categoryTitle(context: Context, category: Int): String = context.getString(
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
}
