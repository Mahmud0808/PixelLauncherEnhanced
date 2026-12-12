package com.drdisagree.pixellauncherenhanced.ui.fragments

import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat

class BatterySaverMods : ControlledPreferenceFragmentCompat() {

    override val title: String
        get() = getString(R.string.fragment_battery_saver_title)

    override val backButtonEnabled: Boolean
        get() = true

    override val layoutResource: Int
        get() = R.xml.battery_saver_mods

    override val hasMenu: Boolean
        get() = true
}
