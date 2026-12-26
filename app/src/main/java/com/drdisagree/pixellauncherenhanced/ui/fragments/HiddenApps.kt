package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.drdisagree.pixellauncherenhanced.PLEnhanced.Companion.appContext
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.ACTION_APP_LIST_UPDATED
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_BLOCK_LIST
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NOTIFICATION_DOT_BLOCK_LIST
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SMART_DRAWER_PINNED_APPS
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.model.AppInfoModel
import com.drdisagree.pixellauncherenhanced.databinding.FragmentHiddenAppsBinding
import com.drdisagree.pixellauncherenhanced.ui.adapters.AppListAdapter
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.setupToolbar
import com.drdisagree.pixellauncherenhanced.utils.RootAppLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale


class HiddenApps : Fragment() {

    private lateinit var binding: FragmentHiddenAppsBinding
    private var appList: List<AppInfoModel>? = null
    private var adapter: AppListAdapter? = null
    private val prefKey: String by lazy { arguments?.getString(ARG_PREF_KEY) ?: APP_BLOCK_LIST }

    private val packageUpdateReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_APP_LIST_UPDATED) {
                initAppList()
            }
        }
    }
    private val textWatcher: TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
        }

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
        }

        override fun afterTextChanged(s: Editable) {
            if (binding.search.text.toString().trim().isNotEmpty()) {
                binding.clear.visibility = View.VISIBLE
                filterList(binding.search.text.toString().trim())
            } else {
                binding.clear.visibility = View.GONE
                filterList("")
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentHiddenAppsBinding.inflate(inflater, container, false)

        setupToolbar(
            requireContext() as AppCompatActivity,
            when (prefKey) {
                NOTIFICATION_DOT_BLOCK_LIST -> R.string.fragment_notification_dot_apps_title
                SMART_DRAWER_PINNED_APPS -> R.string.smart_drawer_pinned_title
                else -> R.string.fragment_hidden_apps_title
            },
            true,
            binding.header.toolbar,
            binding.header.collapsingToolbar
        )

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ViewCompat.setOnApplyWindowInsetsListener(binding.recyclerView) { view, insets ->
            val navBarInset = insets
                .getInsets(WindowInsetsCompat.Type.navigationBars())
                .bottom
            val baseBottomPadding = dpToPx(16)

            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                baseBottomPadding + navBarInset
            )

            insets
        }
        ViewCompat.requestApplyInsets(binding.recyclerView)

        initAppList()
    }

    private fun initAppList() {
        binding.recyclerView.visibility = View.GONE
        binding.progressBar.visibility = View.VISIBLE
        binding.search.removeTextChangedListener(textWatcher)

        CoroutineScope(Dispatchers.IO).launch {
            appList = getAllLaunchableApps(RPrefs.getStringSet(prefKey, emptySet())!!)
            adapter = newAdapter(appList!!)
            delay(300)

            withContext(Dispatchers.Main) {
                try {
                    binding.recyclerView.adapter = adapter
                    binding.search.addTextChangedListener(textWatcher)

                    binding.progressBar.visibility = View.GONE
                    binding.recyclerView.visibility = View.VISIBLE

                    binding.clear.setOnClickListener {
                        binding.search.setText("")
                        binding.clear.visibility = View.GONE
                    }
                    if (binding.search.text.toString().trim().isNotEmpty()) {
                        filterList(binding.search.text.toString().trim { it <= ' ' })
                    }
                } catch (_: Exception) {
                    // Fragment was not attached to activity
                }
            }
        }
    }

    private fun filterList(query: String) {
        if (appList == null) return

        val startsWithNameList: MutableList<AppInfoModel> = ArrayList()
        val containsNameList: MutableList<AppInfoModel> = ArrayList()
        val startsWithPackageNameList: MutableList<AppInfoModel> = ArrayList()
        val containsPackageNameList: MutableList<AppInfoModel> = ArrayList()

        for (app in appList!!) {
            if (app.appName.lowercase(Locale.getDefault())
                    .startsWith(query.lowercase(Locale.getDefault()))
            ) {
                startsWithNameList.add(app)
            } else if (app.appName.lowercase(Locale.getDefault())
                    .contains(query.lowercase(Locale.getDefault()))
            ) {
                containsNameList.add(app)
            } else if (app.packageName.lowercase(Locale.getDefault()).startsWith(
                    query.lowercase(
                        Locale.getDefault()
                    )
                )
            ) {
                startsWithPackageNameList.add(app)
            } else if (app.packageName.lowercase(Locale.getDefault()).contains(
                    query.lowercase(
                        Locale.getDefault()
                    )
                )
            ) {
                containsPackageNameList.add(app)
            }
        }

        val filteredList: MutableList<AppInfoModel> = ArrayList()
        filteredList.addAll(startsWithNameList)
        filteredList.addAll(containsNameList)
        filteredList.addAll(startsWithPackageNameList)
        filteredList.addAll(containsPackageNameList)

        val current = adapter
        if (current != null && binding.recyclerView.adapter === current) {
            current.submit(filteredList)
        } else {
            adapter = newAdapter(filteredList)
            binding.recyclerView.adapter = adapter
        }
    }

    private fun newAdapter(apps: List<AppInfoModel>): AppListAdapter {
        if (prefKey == APP_BLOCK_LIST) return AppListAdapter(apps)

        return AppListAdapter(apps) { app ->
            val selected = RPrefs.getStringSet(prefKey, emptySet())!!.toMutableSet()
            if (app.isSelected) selected.add(app.packageName) else selected.remove(app.packageName)
            RPrefs.putStringSet(prefKey, selected)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onResume() {
        super.onResume()

        val intentFilter = IntentFilter().apply {
            addAction(ACTION_APP_LIST_UPDATED)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(
                packageUpdateReceiver,
                intentFilter,
                Context.RECEIVER_EXPORTED
            )
        } else {
            requireContext().registerReceiver(
                packageUpdateReceiver,
                intentFilter
            )
        }
    }

    override fun onDestroy() {
        try {
            requireContext().unregisterReceiver(packageUpdateReceiver)
        } catch (_: Exception) {
            // Receiver was not registered
        }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            parentFragmentManager.popBackStackImmediate()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        const val ARG_PREF_KEY = "pref_key"

        fun getAllLaunchableApps(selectedPackages: Set<String>): List<AppInfoModel> {
            val appList: MutableList<AppInfoModel> = ArrayList()
            val packageManager = appContext.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfoList = packageManager.queryIntentActivities(mainIntent, 0)

            for (resolveInfo in resolveInfoList) {
                val activityInfo = resolveInfo.activityInfo
                val appInfo = activityInfo.applicationInfo
                val packageName = appInfo.packageName

                packageManager.getLaunchIntentForPackage(packageName) ?: continue

                val appName = appInfo.loadLabel(packageManager).toString()
                val appIcon = appInfo.loadIcon(packageManager)
                val isSelected = selectedPackages.contains(packageName)

                val app = AppInfoModel(appName, packageName, appIcon, isSelected)

                appList.add(app)
            }

            val visiblePackages = resolveInfoList.map { it.activityInfo.packageName }.toSet()
            RootAppLoader.loadMissingApps(appContext, visiblePackages).mapTo(appList) {
                it.copy(isSelected = it.packageName in selectedPackages)
            }

            appList.sortWith(compareBy<AppInfoModel> { !it.isSelected }.thenBy { it.appName.lowercase() })

            return appList
        }
    }
}