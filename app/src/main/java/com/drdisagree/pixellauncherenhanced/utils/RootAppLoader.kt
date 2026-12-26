package com.drdisagree.pixellauncherenhanced.utils

import android.content.Context
import android.content.Intent
import android.os.Process
import com.drdisagree.pixellauncherenhanced.data.model.AppInfoModel
import com.topjohnwu.superuser.Shell

object RootAppLoader {

    private const val PATH_PREFIX = "package:"
    private const val UIDS_PER_USER = 100000
    private val COMPONENT = Regex("^([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+$")

    fun loadMissingApps(context: Context, visiblePackages: Set<String>): List<AppInfoModel> {
        RootShell.init()
        if (!RootShell.isRootShell()) return emptyList()

        val userId = Process.myUid() / UIDS_PER_USER

        return run("cmd package query-activities --components --user $userId -a ${Intent.ACTION_MAIN} -c ${Intent.CATEGORY_LAUNCHER}")
            .mapNotNull { COMPONENT.find(it.trim())?.groupValues?.get(1) }
            .distinct()
            .filter { it !in visiblePackages }
            .mapNotNull { loadApp(context, it, userId) }
    }

    private fun loadApp(context: Context, packageName: String, userId: Int): AppInfoModel? = runCatching {
        val packageManager = context.packageManager
        val apkPath = run("cmd package path --user $userId $packageName")
            .firstOrNull { it.startsWith(PATH_PREFIX) }
            ?.removePrefix(PATH_PREFIX)
            ?.trim()
        val appInfo = apkPath
            ?.let { packageManager.getPackageArchiveInfo(it, 0) }
            ?.applicationInfo
            ?.apply {
                sourceDir = apkPath
                publicSourceDir = apkPath
            }

        AppInfoModel(
            appInfo?.loadLabel(packageManager)?.toString() ?: packageName,
            packageName,
            appInfo?.loadIcon(packageManager) ?: packageManager.defaultActivityIcon,
            false
        )
    }.getOrNull()

    private fun run(command: String): List<String> =
        runCatching { Shell.cmd(command).exec().out }.getOrDefault(emptyList())
}
