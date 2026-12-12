package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.model.DrawerFolder
import com.drdisagree.pixellauncherenhanced.databinding.FragmentDrawerTabsBinding
import com.drdisagree.pixellauncherenhanced.ui.activities.MainActivity
import com.drdisagree.pixellauncherenhanced.ui.adapters.DrawerFolderAdapter
import com.drdisagree.pixellauncherenhanced.utils.ExpressiveDialog
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.dpToPx
import com.drdisagree.pixellauncherenhanced.utils.MiscUtils.setupToolbar
import com.drdisagree.pixellauncherenhanced.utils.SmartDrawerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SmartDrawerGroups : Fragment() {

    private lateinit var binding: FragmentDrawerTabsBinding
    private lateinit var adapter: DrawerFolderAdapter
    private lateinit var touchHelper: ItemTouchHelper
    private val emptyAdapter = EmptyAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentDrawerTabsBinding.inflate(inflater, container, false)

        setupToolbar(
            requireContext() as AppCompatActivity,
            R.string.smart_drawer_groups_category,
            true,
            binding.header.toolbar,
            binding.header.collapsingToolbar
        )

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                menu.add(Menu.NONE, MENU_RESET, Menu.NONE, R.string.smart_drawer_reset_groups_title)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                return when (menuItem.itemId) {
                    MENU_RESET -> {
                        SmartDrawerSettings.confirmReset(requireContext()) { reseedGroups(force = true) }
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

        adapter = DrawerFolderAdapter(
            onStartDrag = { touchHelper.startDrag(it) },
            onClick = ::openEditor,
            onDelete = ::confirmDelete,
            minApps = 1
        )

        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                if (viewHolder !is DrawerFolderAdapter.FolderHolder) return 0
                return super.getMovementFlags(recyclerView, viewHolder)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                if (target !is DrawerFolderAdapter.FolderHolder) return false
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
                SmartDrawerStore.save(adapter.folders)
                refreshBackgrounds()
            }
        })

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = ConcatAdapter(adapter, emptyAdapter)
        (binding.recyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        touchHelper.attachToRecyclerView(binding.recyclerView)

        binding.addTab.setText(R.string.smart_drawer_add_group_title)
        binding.addTab.setOnClickListener {
            DrawerTabs.showTabNameDialog(
                requireContext(),
                R.string.smart_drawer_add_group_title,
                "",
                R.string.smart_drawer_group_name_hint
            ) { name -> openEditor(SmartDrawerStore.create(name)) }
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            binding.recyclerView.setPadding(
                binding.recyclerView.paddingLeft,
                binding.recyclerView.paddingTop,
                binding.recyclerView.paddingRight,
                dpToPx(96) + navBarInset
            )
            binding.addTab.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = dpToPx(24) + navBarInset
            }

            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    override fun onResume() {
        super.onResume()
        reseedGroups(force = false)
    }

    private fun reseedGroups(force: Boolean) {
        val appContext = context?.applicationContext ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val groups = withContext(Dispatchers.IO) { SmartDrawerStore.seedAutoGroups(appContext, force) }
            showGroups(groups)
        }
    }

    private fun showGroups(groups: List<DrawerFolder>) {
        adapter.submit(groups)
        emptyAdapter.show(groups.isEmpty())
    }

    private fun refreshBackgrounds() {
        for (i in 0 until binding.recyclerView.childCount) {
            adapter.updateBackground(binding.recyclerView.getChildViewHolder(binding.recyclerView.getChildAt(i)))
        }
    }

    private fun confirmDelete(group: DrawerFolder) {
        ExpressiveDialog.show(
            context = requireContext(),
            icon = R.drawable.ic_delete,
            title = getString(R.string.smart_drawer_delete_title),
            message = getString(R.string.smart_drawer_delete_desc, group.title),
            positive = ExpressiveDialog.Action(getString(R.string.drawer_folders_delete)) {
                SmartDrawerStore.delete(group.id)
                showGroups(SmartDrawerStore.load())
            },
            negative = ExpressiveDialog.Action(getString(android.R.string.cancel)),
            tone = ExpressiveDialog.Tone.ERROR
        )
    }

    private fun openEditor(group: DrawerFolder) {
        val fragment = DrawerFolderEditor().apply {
            arguments = Bundle().apply {
                putInt(DrawerFolderEditor.ARG_FOLDER_ID, group.id)
                putBoolean(DrawerFolderEditor.ARG_SMART_DRAWER, true)
            }
        }
        MainActivity.replaceFragment(parentFragmentManager, fragment)
    }

    private class EmptyAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var visible = false

        fun show(show: Boolean) {
            if (visible == show) return
            visible = show
            if (show) notifyItemInserted(0) else notifyItemRemoved(0)
        }

        override fun getItemCount(): Int = if (visible) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.view_drawer_folders_empty, parent, false)
            view.findViewById<TextView>(R.id.empty_title).setText(R.string.smart_drawer_groups_empty)
            view.findViewById<TextView>(R.id.empty_desc).setText(R.string.smart_drawer_groups_empty_desc)
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
    }

    companion object {
        private const val MENU_RESET = 1
    }
}
