package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

fun <T> Iterable<T>.liveItems(): List<T> {
    val items = ArrayList<T>()
    for (item in this) items.add(item)
    return items
}
