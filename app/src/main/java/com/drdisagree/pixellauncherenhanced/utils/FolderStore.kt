package com.drdisagree.pixellauncherenhanced.utils

import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder

interface FolderStore {

    fun load(): List<DrawerFolder>

    fun update(id: Int, transform: (DrawerFolder) -> DrawerFolder)

    fun delete(id: Int)

    fun toggleApp(id: Int, packageName: String, selected: Boolean)
}
