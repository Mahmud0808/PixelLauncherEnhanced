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
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_GROUPS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.ui.fragments.HiddenApps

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

    fun delete(id: Int) {
        save(load().filterNot { it.id == id })
    }

    fun toggleApp(id: Int, packageName: String, selected: Boolean) {
        val groups = load()
        save(groups.map { group ->
            when {
                group.id == id && selected -> group.copy(apps = group.apps - packageName + packageName)
                group.id == id -> group.copy(apps = group.apps - packageName)
                selected -> group.copy(apps = group.apps - packageName)
                else -> group
            }
        })
    }

    fun seedAutoGroups(context: Context, force: Boolean = false): List<DrawerFolder> {
        if (!force && !RPrefs.getString(SMART_DRAWER_GROUPS, null).isNullOrBlank()) {
            return load()
        }
        val pm = context.packageManager
        val buckets = LinkedHashMap<Int, MutableList<String>>().apply {
            CATEGORY_ORDER.forEach { put(it, mutableListOf()) }
        }
        HiddenApps.getAllLaunchableApps(emptySet())
            .distinctBy { it.packageName }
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
