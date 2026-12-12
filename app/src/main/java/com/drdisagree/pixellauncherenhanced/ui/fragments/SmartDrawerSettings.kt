package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.Context
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat
import com.drdisagree.pixellauncherenhanced.utils.ExpressiveDialog
import com.drdisagree.pixellauncherenhanced.utils.SmartDrawerStore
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

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)

        findPreference<Preference>("smart_drawer_reset_groups")?.setOnPreferenceClickListener {
            confirmResetGroups()
            true
        }
    }

    private fun confirmResetGroups() {
        val ctx = context ?: return
        confirmReset(ctx) {
            val appContext = ctx.applicationContext
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { SmartDrawerStore.seedAutoGroups(appContext, force = true) }
            }
        }
    }

    companion object {
        fun confirmReset(context: Context, onConfirm: () -> Unit) {
            ExpressiveDialog.show(
                context = context,
                icon = R.drawable.ic_reset,
                title = context.getString(R.string.smart_drawer_reset_groups_title),
                message = context.getString(R.string.smart_drawer_reset_groups_confirm),
                positive = ExpressiveDialog.Action(context.getString(R.string.smart_drawer_reset)) { onConfirm() },
                negative = ExpressiveDialog.Action(context.getString(android.R.string.cancel)),
                tone = ExpressiveDialog.Tone.ERROR
            )
        }
    }
}
