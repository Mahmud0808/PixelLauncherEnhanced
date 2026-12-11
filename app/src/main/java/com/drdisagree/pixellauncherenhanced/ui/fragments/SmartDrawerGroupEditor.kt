package com.drdisagree.pixellauncherenhanced.ui.fragments

import com.google.android.material.R as MaterialR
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
import com.drdisagree.pixellauncherenhanced.utils.ExpressiveDialog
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

class SmartDrawerGroupEditor : Fragment() {

    private lateinit var binding: FragmentHiddenAppsBinding
    private var groupId: Int = 0
    private var appList: List<AppInfoModel> = emptyList()
    private var reorderMode = false
    private var scrollOffsetY = 0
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
        groupId = requireArguments().getInt(ARG_GROUP_ID)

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
                SmartDrawerStore.update(groupId) { it.copy(apps = ordered) }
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
                val reorderItem = menu.add(Menu.NONE, MENU_REORDER, Menu.NONE, R.string.smart_drawer_reorder_apps)
                    .setIcon(R.drawable.ic_drag_handle)
                reorderItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                val tintAttr = if (reorderMode) androidx.appcompat.R.attr.colorPrimary else MaterialR.attr.colorOnSurface
                MenuItemCompat.setIconTintList(
                    reorderItem,
                    ColorStateList.valueOf(MaterialColors.getColor(binding.root, tintAttr))
                )

                val item = menu.add(Menu.NONE, MENU_RENAME, Menu.NONE, R.string.drawer_folders_rename)
                    .setIcon(R.drawable.ic_edit)
                item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                MenuItemCompat.setIconTintList(
                    item,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.root, MaterialR.attr.colorOnSurface)
                    )
                )

                menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.smart_drawer_delete_group)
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
        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (reorderMode) return
                scrollOffsetY = (scrollOffsetY + dy).coerceAtLeast(0)
                binding.container.translationY = -scrollOffsetY.toFloat()
            }
        })
        loadApps()
    }

    private fun toggleReorderMode() {
        reorderMode = !reorderMode
        requireActivity().invalidateMenu()
        scrollOffsetY = 0
        binding.container.translationY = 0f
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

    private fun currentGroup(): DrawerFolder? = SmartDrawerStore.load().firstOrNull { it.id == groupId }

    private fun updateTitle() {
        setupToolbar(
            requireContext() as AppCompatActivity,
            currentGroup()?.title.orEmpty(),
            true,
            binding.header.toolbar,
            binding.header.collapsingToolbar
        )
    }

    private fun rename() {
        val group = currentGroup() ?: return

        DrawerTabs.showTabNameDialog(
            requireContext(),
            R.string.drawer_folders_rename,
            group.title,
            R.string.smart_drawer_group_name_hint
        ) { name ->
            SmartDrawerStore.update(groupId) { it.copy(title = name) }
            updateTitle()
        }
    }

    private fun confirmDelete() {
        val group = currentGroup() ?: return

        ExpressiveDialog.show(
            context = requireContext(),
            icon = R.drawable.ic_delete,
            title = getString(R.string.drawer_folders_delete_title),
            message = getString(R.string.drawer_folders_delete_desc, group.title),
            positive = ExpressiveDialog.Action(getString(R.string.smart_drawer_delete_group)) {
                SmartDrawerStore.delete(groupId)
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

        viewLifecycleOwner.lifecycleScope.launch {
            val groups = SmartDrawerStore.load()
            val current = groups.firstOrNull { it.id == groupId }
            val members = current?.apps.orEmpty()
            val memberOrder = members.withIndex().associate { it.value to it.index }
            val owners = groups.filter { it.id != groupId }
                .flatMap { group -> group.apps.map { it to group.title } }
                .toMap()

            appList = withContext(Dispatchers.IO) {
                SmartDrawerStore.loadAllDrawerApps(requireContext())
                    .map { app ->
                        val selected = app.packageName in memberOrder
                        app.copy(
                            isSelected = selected,
                            note = owners[app.packageName]
                                ?.takeIf { !selected }
                                ?.let { getString(R.string.drawer_folders_in, it) }
                        )
                    }
                    .sortedWith(
                        compareBy<AppInfoModel> { !it.isSelected }
                            .thenBy { memberOrder[it.packageName] ?: Int.MAX_VALUE }
                            .thenBy { it.appName.lowercase() }
                    )
            }

            binding.progressBar.visibility = View.GONE
            binding.recyclerView.visibility = View.VISIBLE
            binding.search.addTextChangedListener(textWatcher)
            if (reorderMode) {
                showReorderApps()
            } else {
                showApps(binding.search.text.toString().trim())
            }
        }
    }

    private fun showReorderApps() {
        val members = currentGroup()?.apps.orEmpty()
        val byPkg = appList.associateBy { it.packageName }
        val ordered = members.mapNotNull { byPkg[it] }.toMutableList()
        val adapter = ReorderAppAdapter(ordered) { touchHelper.startDrag(it) }
        reorderAdapter = adapter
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

        scrollOffsetY = 0
        binding.container.translationY = 0f
        binding.recyclerView.adapter = AppListAdapter(filtered) { app ->
            SmartDrawerStore.toggleApp(groupId, app.packageName, app.isSelected)
            if (app.isSelected) app.note = null
        }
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
        const val ARG_GROUP_ID = "group_id"
        private const val MENU_RENAME = 1
        private const val MENU_DELETE = 2
        private const val MENU_REORDER = 3
    }
}
