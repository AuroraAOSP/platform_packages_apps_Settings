/*
 * Copyright (C) 2026 AuroraOS
 *
 * Single-select app picker for KernelSU Manager package.
 * UI matches hide-applist / privexec picker.
 */
package com.custom.settings.fragments

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.SystemProperties
import android.provider.Settings
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.SearchView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.settings.R
import com.google.android.material.appbar.AppBarLayout
import java.io.File

class AuroraKsuManagerPickerSettings : Fragment(R.layout.aurora_app_picker_layout) {
    private lateinit var packageManager: PackageManager
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: AppListAdapter
    private lateinit var packageList: List<PackageInfo>

    private var appBarLayout: AppBarLayout? = null
    private var searchText = ""
    private var showSystem = true
    private var showOverlay = false
    private var optionsMenu: Menu? = null

    override fun onStart() {
        super.onStart()
        updateOptionsMenu()
        activity?.invalidateOptionsMenu()
    }

    @SuppressLint("QueryPermissionsNeeded")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        requireActivity().title = getString(R.string.aurora_ksu_manager_picker_title)
        appBarLayout = requireActivity().findViewById(R.id.app_bar)
        packageManager = requireContext().packageManager
        packageList = packageManager.getInstalledPackages(PackageManager.MATCH_ANY_USER)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = AppListAdapter()
        recyclerView =
            view.findViewById<RecyclerView>(R.id.apps_list).also {
                it.layoutManager = LinearLayoutManager(context)
                it.adapter = adapter
            }
        refreshList()
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        if (activity == null) return
        optionsMenu = menu
        inflater.inflate(R.menu.aurora_app_picker_menu, menu)
        val searchMenuItem = menu.findItem(R.id.search)
        searchMenuItem.setOnActionExpandListener(
            object : MenuItem.OnActionExpandListener {
                override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                    appBarLayout?.setExpanded(false, false)
                    ViewCompat.setNestedScrollingEnabled(recyclerView, false)
                    return true
                }

                override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                    appBarLayout?.setExpanded(false, false)
                    ViewCompat.setNestedScrollingEnabled(recyclerView, true)
                    return true
                }
            }
        )
        (searchMenuItem.actionView as SearchView).apply {
            queryHint = getString(R.string.search_apps)
            setOnQueryTextListener(
                object : SearchView.OnQueryTextListener {
                    override fun onQueryTextSubmit(query: String) = false
                    override fun onQueryTextChange(newText: String): Boolean {
                        searchText = newText
                        if (isAdded) refreshList()
                        return true
                    }
                }
            )
        }
        updateOptionsMenu()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.show_system, R.id.hide_system -> {
                showSystem = !showSystem
                if (!showSystem) showOverlay = false
                refreshList()
            }
            R.id.show_overlay, R.id.hide_overlay -> {
                showOverlay = !showOverlay
                refreshList()
            }
        }
        updateOptionsMenu()
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        updateOptionsMenu()
    }

    override fun onDestroyOptionsMenu() {
        optionsMenu = null
    }

    private fun updateOptionsMenu() {
        val menu = optionsMenu ?: return
        menu.findItem(R.id.show_system).isVisible = !showSystem
        menu.findItem(R.id.hide_system).isVisible = showSystem
        menu.findItem(R.id.show_overlay).isVisible = showSystem && !showOverlay
        menu.findItem(R.id.hide_overlay).isVisible = showSystem && showOverlay
    }

    private fun loadSelectedPkg(): String {
        val cr = requireContext().contentResolver
        val fromSettings = Settings.System.getString(cr, SETTINGS_KEY)
        if (!fromSettings.isNullOrBlank()) return fromSettings.trim()
        val fromSecure = try {
            Settings.Secure.getString(cr, SETTINGS_KEY)
        } catch (_: Exception) {
            null
        }
        if (!fromSecure.isNullOrBlank()) return fromSecure.trim()
        val fromSys = SystemProperties.get("sys.aurora.ksu.manager_pkg", "").trim()
        if (fromSys.isNotBlank()) return fromSys
        for (path in DROP_FILES) {
            try {
                val v = File(path).takeIf { it.isFile }?.readText()?.trim().orEmpty()
                if (v.isNotBlank()) return v
            } catch (_: Exception) {
            }
        }
        return SystemProperties.get(PROP_KEY, "").trim()
    }

    private fun saveSelectedPkg(packageName: String?) {
        val pkg = packageName?.trim().orEmpty()
        val cr = requireContext().contentResolver
        Settings.System.putString(cr, SETTINGS_KEY, pkg)
        try {
            Settings.Secure.putString(cr, SETTINGS_KEY, pkg)
        } catch (_: Exception) {
        }
        try {
            SystemProperties.set(PROP_KEY, pkg)
        } catch (_: Exception) {
        }
        try {
            SystemProperties.set("debug.aurora.ksu.manager_pkg", pkg)
        } catch (_: Exception) {
        }
        try {
            SystemProperties.set("sys.aurora.ksu.manager_pkg", pkg)
        } catch (_: Exception) {
        }
        for (path in DROP_FILES) {
            try {
                val f = File(path)
                f.parentFile?.mkdirs()
                f.writeText(pkg)
                f.setReadable(true, false)
            } catch (_: Exception) {
            }
        }
    }

    private fun refreshList() {
        if (!isAdded) return
        val hidden = resources.getStringArray(R.array.aurora_ksu_hidden_apps).toList()
        var list =
            packageList.filter {
                val ai = it.applicationInfo ?: return@filter false
                val pkg = ai.packageName
                if (pkg == "android"
                    || pkg.startsWith("com.android.systemui")
                    || pkg.contains("android.settings")
                    || pkg in hidden
                ) {
                    return@filter false
                }
                if (!showSystem) {
                    !ai.isSystemApp()
                } else if (!showOverlay) {
                    !ai.isResourceOverlay()
                } else {
                    true
                }
            }.filter { getLabel(it).contains(searchText, ignoreCase = true) }
        // Prefer known managers near the top when not searching.
        if (searchText.isBlank()) {
            list = list.sortedWith(
                compareBy<PackageInfo> { info ->
                    val p = info.packageName
                    when {
                        p in KNOWN_MANAGERS -> KNOWN_MANAGERS.indexOf(p)
                        else -> KNOWN_MANAGERS.size
                    }
                }.thenBy { getLabel(it) }
            )
        } else {
            list = list.sortedBy { getLabel(it) }
        }
        if (::adapter.isInitialized) {
            adapter.submitList(list.map { appInfoFromPackageInfo(it) })
        }
    }

    private fun appInfoFromPackageInfo(packageInfo: PackageInfo) =
        AppInfo(
            packageInfo.packageName,
            getLabel(packageInfo),
            packageInfo.applicationInfo!!.loadIcon(packageManager),
        )

    private fun getLabel(packageInfo: PackageInfo) =
        packageInfo.applicationInfo!!.loadLabel(packageManager).toString()

    private fun ApplicationInfo.isSystemApp(): Boolean =
        (flags and ApplicationInfo.FLAG_SYSTEM) != 0

    private fun ApplicationInfo.isResourceOverlay(): Boolean =
        (privateFlags and ApplicationInfo.PRIVATE_FLAG_IS_RESOURCE_OVERLAY) != 0

    private inner class AppListAdapter : ListAdapter<AppInfo, AppListViewHolder>(itemCallback) {
        private var selected: String = ""

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            AppListViewHolder(
                layoutInflater.inflate(R.layout.aurora_app_picker_list_item, parent, false)
            )

        override fun onBindViewHolder(holder: AppListViewHolder, position: Int) {
            val app = getItem(position)
            holder.label.text = app.label
            holder.packageName.text = app.packageName
            holder.icon.setImageDrawable(app.icon)
            holder.checkBox.isChecked = selected == app.packageName
            holder.itemView.setOnClickListener {
                selected = if (selected == app.packageName) "" else app.packageName
                saveSelectedPkg(selected.ifBlank { null })
                notifyDataSetChanged()
            }
        }

        override fun submitList(list: List<AppInfo>?) {
            selected = loadSelectedPkg()
            super.submitList(list)
        }
    }

    private class AppListViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.icon)
        val label: TextView = itemView.findViewById(R.id.label)
        val packageName: TextView = itemView.findViewById(R.id.packageName)
        val checkBox: CheckBox = itemView.findViewById(R.id.checkBox)
    }

    private data class AppInfo(val packageName: String, val label: String, val icon: Drawable)

    companion object {
        const val SETTINGS_KEY = "aurora_ksu_manager_pkg"
        const val PROP_KEY = "persist.sys.aurora.ksu.manager_pkg"
        /** Read by aurora_ksu_grant.sh — survives reboot better than debug props. */
        const val MANAGER_PKG_DROP_FILE = "/data/system/users/0/aurora_ksu_manager_pkg"
        const val MANAGER_PKG_DROP_FILE_FALLBACK = "/data/adb/ksu/aurora_manager_pkg"
        val DROP_FILES = listOf(
            "/data/misc/auroraos/manager_pkg",
            MANAGER_PKG_DROP_FILE,
            "/data/system/aurora_ksu_manager_pkg",
            MANAGER_PKG_DROP_FILE_FALLBACK,
        )
        val KNOWN_MANAGERS = listOf(
            "com.sukisu.ultra",
            "me.weishu.kernelsu",
            "com.rifsxd.ksunext",
            "me.qiwu.ksu",
        )

        private val itemCallback =
            object : DiffUtil.ItemCallback<AppInfo>() {
                override fun areItemsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo.packageName == newInfo.packageName

                override fun areContentsTheSame(oldInfo: AppInfo, newInfo: AppInfo) =
                    oldInfo == newInfo
            }
    }
}
