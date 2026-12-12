package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.MenuItemCompat
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.model.AppInfoModel
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.databinding.FragmentHiddenAppsBinding
import com.drdisagree.pixellauncherenhanced.ui.adapters.AppListAdapter
import com.drdisagree.pixellauncherenhanced.utils.DrawerFoldersStore
import com.drdisagree.pixellauncherenhanced.utils.ExpressiveDialog
import com.drdisagree.pixellauncherenhanced.utils.FolderStore
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.setupToolbar
import com.drdisagree.pixellauncherenhanced.utils.RowBackgrounds
import com.drdisagree.pixellauncherenhanced.utils.SmartDrawerStore
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.Locale
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

class DrawerFolderEditor : Fragment() {

    private lateinit var binding: FragmentHiddenAppsBinding
    private var folderId: Int = 0
    private var smartDrawer = false
    private val store: FolderStore
        get() = if (smartDrawer) SmartDrawerStore else DrawerFoldersStore
    private var appList: List<AppInfoModel> = emptyList()
    private var appAdapter: AppListAdapter? = null
    private var reorderMode = false
    private lateinit var touchHelper: ItemTouchHelper
    private var reorderAdapter: ReorderAppAdapter? = null

    private val textWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

        override fun afterTextChanged(s: Editable) {
            val query = s.toString().trim()
            binding.clear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
            if (!reorderMode) showApps(query)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentHiddenAppsBinding.inflate(inflater, container, false)
        folderId = requireArguments().getInt(ARG_FOLDER_ID)
        smartDrawer = requireArguments().getBoolean(ARG_SMART_DRAWER)

        updateTitle()
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())

        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                if (!reorderMode) return 0
                return super.getMovementFlags(recyclerView, viewHolder)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val adapter = reorderAdapter ?: return false
                adapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.animate()?.scaleX(1.02f)?.scaleY(1.02f)?.translationZ(8f)
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).translationZ(0f)
                val ordered = reorderAdapter?.items?.map { it.packageName } ?: return
                store.update(folderId) { it.copy(apps = ordered) }
                refreshReorderBackgrounds()
            }
        })
        touchHelper.attachToRecyclerView(binding.recyclerView)

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                if (smartDrawer) {
                    val reorderItem = menu.add(Menu.NONE, MENU_REORDER, Menu.NONE, R.string.smart_drawer_reorder_apps)
                        .setIcon(R.drawable.ic_drag_handle)
                    reorderItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                    val tintAttr = if (reorderMode) AppCompatR.attr.colorPrimary else MaterialR.attr.colorOnSurface
                    MenuItemCompat.setIconTintList(
                        reorderItem,
                        ColorStateList.valueOf(MaterialColors.getColor(binding.root, tintAttr))
                    )
                }

                val item = menu.add(Menu.NONE, MENU_RENAME, Menu.NONE, R.string.drawer_folders_rename)
                    .setIcon(R.drawable.ic_edit)
                item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                MenuItemCompat.setIconTintList(
                    item,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.root, MaterialR.attr.colorOnSurface)
                    )
                )

                menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.drawer_folders_delete)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                return when (menuItem.itemId) {
                    MENU_REORDER -> {
                        toggleReorderMode()
                        true
                    }

                    MENU_RENAME -> {
                        rename()
                        true
                    }

                    MENU_DELETE -> {
                        confirmDelete()
                        true
                    }

                    android.R.id.home -> {
                        parentFragmentManager.popBackStackImmediate()
                        true
                    }

                    else -> false
                }
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        ViewCompat.setOnApplyWindowInsetsListener(binding.recyclerView) { list, insets ->
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, dpToPx(16) + navBarInset)
            insets
        }
        ViewCompat.requestApplyInsets(binding.recyclerView)

        binding.clear.setOnClickListener { binding.search.setText("") }
        loadApps()
    }

    private fun toggleReorderMode() {
        reorderMode = !reorderMode
        requireActivity().invalidateMenu()
        binding.container.visibility = if (reorderMode) View.GONE else View.VISIBLE
        binding.recyclerView.setPadding(
            binding.recyclerView.paddingLeft,
            if (reorderMode) dpToPx(8) else 0,
            binding.recyclerView.paddingRight,
            binding.recyclerView.paddingBottom
        )
        if (reorderMode) {
            showReorderApps()
        } else {
            loadApps()
        }
    }

    private fun refreshReorderBackgrounds() {
        val adapter = reorderAdapter ?: return
        val count = adapter.itemCount
        for (i in 0 until binding.recyclerView.childCount) {
            val holder = binding.recyclerView.getChildViewHolder(binding.recyclerView.getChildAt(i))
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                RowBackgrounds.apply(holder.itemView, pos, count)
            }
        }
    }

    private fun currentFolder(): DrawerFolder? = store.load().firstOrNull { it.id == folderId }

    private fun updateTitle() {
        setupToolbar(
            requireContext() as AppCompatActivity,
            currentFolder()?.title.orEmpty(),
            true,
            binding.header.toolbar,
            binding.header.collapsingToolbar
        )
    }

    private fun rename() {
        val folder = currentFolder() ?: return

        DrawerTabs.showTabNameDialog(
            requireContext(),
            R.string.drawer_folders_rename,
            folder.title,
            if (smartDrawer) R.string.smart_drawer_group_name_hint else R.string.drawer_folders_new_hint
        ) { name ->
            store.update(folderId) { it.copy(title = name) }
            updateTitle()
        }
    }

    private fun confirmDelete() {
        val folder = currentFolder() ?: return

        ExpressiveDialog.show(
            context = requireContext(),
            icon = R.drawable.ic_delete,
            title = getString(if (smartDrawer) R.string.smart_drawer_delete_title else R.string.drawer_folders_delete_title),
            message = getString(
                if (smartDrawer) R.string.smart_drawer_delete_desc else R.string.drawer_folders_delete_desc,
                folder.title
            ),
            positive = ExpressiveDialog.Action(getString(R.string.drawer_folders_delete)) {
                store.delete(folderId)
                parentFragmentManager.popBackStackImmediate()
            },
            negative = ExpressiveDialog.Action(getString(android.R.string.cancel)),
            tone = ExpressiveDialog.Tone.ERROR
        )
    }

    private fun loadApps() {
        binding.recyclerView.visibility = View.GONE
        binding.progressBar.visibility = View.VISIBLE
        binding.search.removeTextChangedListener(textWatcher)

        val appContext = requireContext().applicationContext
        val smart = smartDrawer
        viewLifecycleOwner.lifecycleScope.launch {
            val folders = store.load()
            val current = folders.firstOrNull { it.id == folderId }
            val memberOrder = current?.apps.orEmpty().withIndex().associate { it.value to it.index }
            val owners = folders.filter { it.id != folderId && it.belongsTo(current?.tabId) }
                .flatMap { folder -> folder.apps.map { it to folder.title } }
                .toMap()

            appList = withContext(Dispatchers.IO) {
                val apps = if (smart) {
                    SmartDrawerStore.loadAllDrawerApps(appContext)
                } else {
                    HiddenApps.getAllLaunchableApps(emptySet()).distinctBy { it.packageName }
                }
                apps.map { app ->
                    val selected = app.packageName in memberOrder
                    app.copy(
                        isSelected = selected,
                        note = owners[app.packageName]
                            ?.takeIf { !selected }
                            ?.let { appContext.getString(R.string.drawer_folders_in, it) }
                    )
                }.sortedWith(
                    compareBy<AppInfoModel> { !it.isSelected }
                        .thenBy { if (smart) memberOrder[it.packageName] ?: Int.MAX_VALUE else 0 }
                        .thenBy { it.appName.lowercase() }
                )
            }

            binding.progressBar.visibility = View.GONE
            binding.recyclerView.visibility = View.VISIBLE
            binding.search.addTextChangedListener(textWatcher)
            appAdapter = null
            if (reorderMode) {
                showReorderApps()
            } else {
                showApps(binding.search.text.toString().trim())
            }
        }
    }

    private fun showReorderApps() {
        val members = currentFolder()?.apps.orEmpty()
        val byPkg = appList.associateBy { it.packageName }
        val ordered = members.mapNotNull { byPkg[it] }.toMutableList()
        val adapter = ReorderAppAdapter(ordered) { touchHelper.startDrag(it) }
        reorderAdapter = adapter
        appAdapter = null
        binding.recyclerView.adapter = adapter
    }

    private fun showApps(query: String) {
        val lowerQuery = query.lowercase(Locale.getDefault())
        val filtered = if (lowerQuery.isEmpty()) {
            appList
        } else {
            appList.filter {
                it.appName.lowercase(Locale.getDefault()).contains(lowerQuery) ||
                        it.packageName.lowercase(Locale.getDefault()).contains(lowerQuery)
            }.sortedBy { !it.appName.lowercase(Locale.getDefault()).startsWith(lowerQuery) }
        }

        val current = appAdapter
        if (current != null && binding.recyclerView.adapter === current) {
            current.submit(filtered)
            return
        }

        appAdapter = AppListAdapter(filtered) { app ->
            store.toggleApp(folderId, app.packageName, app.isSelected)
            if (app.isSelected) app.note = null
        }
        binding.recyclerView.adapter = appAdapter
    }

    private class ReorderAppAdapter(
        val items: MutableList<AppInfoModel>,
        private val onStartDrag: (RecyclerView.ViewHolder) -> Unit
    ) : RecyclerView.Adapter<ReorderAppAdapter.Holder>() {

        class Holder(
            root: LinearLayout,
            val icon: ImageView,
            val title: TextView,
            val handle: ImageView
        ) : RecyclerView.ViewHolder(root)

        fun move(from: Int, to: Int) {
            if (from !in items.indices || to !in items.indices) return
            Collections.swap(items, from, to)
            notifyItemMoved(from, to)
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val dp16 = (16 * ctx.resources.displayMetrics.density).toInt()
            val dp12 = (12 * ctx.resources.displayMetrics.density).toInt()
            val dp2 = (2 * ctx.resources.displayMetrics.density).toInt()
            val dp40 = (40 * ctx.resources.displayMetrics.density).toInt()
            val dp24 = (24 * ctx.resources.displayMetrics.density).toInt()
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp16, dp12, dp16, dp12)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(dp16, 0, dp16, dp2)
                }
            }
            val icon = ImageView(ctx)
            row.addView(icon, LinearLayout.LayoutParams(dp40, dp40))

            val title = TextView(ctx).apply {
                textSize = 16f
                setTextColor(MaterialColors.getColor(ctx, MaterialR.attr.colorOnSurface, 0))
            }
            row.addView(
                title,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp16
                }
            )

            val handle = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_drag_handle)
                setColorFilter(MaterialColors.getColor(ctx, MaterialR.attr.colorOnSurfaceVariant, 0))
            }
            row.addView(handle, LinearLayout.LayoutParams(dp24, dp24))
            return Holder(row, icon, title, handle)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = items[position]
            RowBackgrounds.apply(holder.itemView, position, items.size)
            holder.icon.setImageDrawable(app.appIcon)
            holder.title.text = app.appName
            holder.handle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onStartDrag(holder)
                }
                false
            }
        }
    }

    companion object {
        const val ARG_FOLDER_ID = "folder_id"
        const val ARG_SMART_DRAWER = "smart_drawer"
        private const val MENU_RENAME = 1
        private const val MENU_DELETE = 2
        private const val MENU_REORDER = 3
    }
}
