package com.drdisagree.pixellauncherenhanced.data.glass

import android.os.Looper

class PerThread<T : Any>(private val create: () -> T) {

    private val mainThread = Looper.getMainLooper().thread
    private val main = create()
    private val others = ThreadLocal<T>()

    fun get(): T {
        if (Thread.currentThread() === mainThread) return main
        return others.get() ?: create().also { others.set(it) }
    }
}
