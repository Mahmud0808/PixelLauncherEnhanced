package com.drdisagree.pixellauncherenhanced.xposed.mods.toolkit

import android.appwidget.AppWidgetHostView
import android.view.View
import android.view.ViewGroup
import android.widget.AnalogClock
import android.widget.TextClock
import android.widget.TextView
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

object ClockWidgetDetector {

    private const val HOUR_SYMBOLS = "hHkK"
    private const val MAX_TIME_TEXT_LENGTH = 24
    private const val MINUTES_PER_DAY = 1440
    private const val MIN_CLOCK_AREA = 0.15f

    private val QUOTED_TEXT = Regex("'[^']*'")
    private val TIME_TEXT = Regex("(?<!\\d)(\\d{1,2})\\s*[:.\u2236\\n]\\s*(\\d{2})(?!\\d)")
    private val WORD = Regex("[A-Z]+(?![a-z])|[A-Z]?[a-z]+")

    private val HOUR_WORDS = setOf("hour", "hours", "hh")
    private val MINUTE_WORDS = setOf("minute", "minutes", "mm")
    private val TIME_WORDS = setOf("time", "datetime", "timedate")
    private val NEUTRAL_WORDS = TIME_WORDS + setOf(
        "widget", "widgets", "provider", "receiver", "app", "appwidget", "home", "date", "day", "week",
        "digital", "analog", "analogue", "text", "simple", "small", "medium", "large", "big", "mini", "x"
    )
    private val OTHER_PURPOSE_WORDS = setOf("alarm", "alarms", "timer", "timers", "stopwatch", "countdown", "screen", "usage")
    private val ICON_WORDS = setOf("icon", "ic", "alarm", "button", "btn")

    private val providerResults = ConcurrentHashMap<String, Boolean>()

    fun showsClock(view: View): Boolean {
        if (view.visibility != View.VISIBLE) return false

        return when {
            view is TextClock -> view.showsTime()
            view.isAnalogClock() -> true
            view is AppWidgetHostView && view.isClockWidget() -> true
            view is ViewGroup -> (0 until view.childCount).any { showsClock(view.getChildAt(it)) }
            else -> false
        }
    }

    private fun AppWidgetHostView.isClockWidget(): Boolean {
        val providerWords = appWidgetInfo?.provider?.className?.substringAfterLast('.').orEmpty().words()
        val otherPurpose = providerWords.any { it in OTHER_PURPOSE_WORDS }
        if (!otherPurpose && isClockProvider(providerWords)) return true

        val views = ArrayList<View>()
        collectVisible(this, views)

        val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        if (views.any { it.showsCurrentTime(now) }) return true
        if (otherPurpose) return false

        val minArea = width * height * MIN_CLOCK_AREA
        var hasHour = false
        var hasMinute = false
        views.forEach { view ->
            val words = view.idName().words()
            if (words.any { it in HOUR_WORDS }) hasHour = true
            if (words.any { it in MINUTE_WORDS }) hasMinute = true
            if (hasHour && hasMinute) return true

            val area = view.width.toFloat() * view.height
            if (area > 0f && area >= minArea && words.isClockName() && words.none { it in ICON_WORDS }) return true
        }
        return false
    }

    private fun AppWidgetHostView.isClockProvider(words: List<String>): Boolean {
        val info = appWidgetInfo ?: return false
        return providerResults.getOrPut(info.provider.flattenToString()) {
            val label = runCatching { info.loadLabel(context.packageManager) }.getOrNull().orEmpty().words()
                    words.isClockName() ||
                    (words.any { it in TIME_WORDS } && words.all { it in NEUTRAL_WORDS }) ||
                    (label.isClockName() && label.none { it in OTHER_PURPOSE_WORDS })
        }
    }

    private fun collectVisible(group: ViewGroup, into: MutableList<View>) {
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            into.add(child)
            if (child is ViewGroup) collectVisible(child, into)
        }
    }

    private fun View.showsCurrentTime(now: Int): Boolean =
        (this is TextView && this !is TextClock && text.isCurrentTime(now)) || contentDescription.isCurrentTime(now)

    private fun CharSequence?.isCurrentTime(now: Int): Boolean {
        if (isNullOrEmpty() || length > MAX_TIME_TEXT_LENGTH) return false

        val normalized = map { char -> Character.digit(char, 10).let { if (it >= 0) '0' + it else char } }.joinToString("")
        return TIME_TEXT.findAll(normalized).any { match ->
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            (0..1).any { delay ->
                val time = (now - delay + MINUTES_PER_DAY) % MINUTES_PER_DAY
                minute == time % 60 && (hour == time / 60 || hour == (time / 60 + 11) % 12 + 1)
            }
        }
    }

    private fun View.idName(): String {
        if (id == View.NO_ID) return ""
        return runCatching { resources.getResourceEntryName(id) }.getOrDefault("")
    }

    private fun String.words(): List<String> = WORD.findAll(this).map { it.value.lowercase() }.toList()

    private fun List<String>.isClockName(): Boolean = any { it.endsWith("clock") }

    @Suppress("DEPRECATION")
    private fun View.isAnalogClock(): Boolean = this is AnalogClock

    private fun TextClock.showsTime(): Boolean {
        val format = if (is24HourModeEnabled) {
            format24Hour ?: format12Hour
        } else {
            format12Hour ?: format24Hour
        } ?: return true

        return format.replace(QUOTED_TEXT, "").any { it in HOUR_SYMBOLS }
    }
}
