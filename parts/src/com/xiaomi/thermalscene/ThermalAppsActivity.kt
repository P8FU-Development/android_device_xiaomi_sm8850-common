/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.thermalscene

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R
import java.text.Collator
import java.util.concurrent.Executors

class ThermalAppsActivity : CollapsingToolbarBaseActivity() {
    private data class App(val packageName: String, val name: String)
    private data class Row(val app: App, val scene: Scene?)

    private val state by lazy { getSharedPreferences("scene_status", MODE_PRIVATE) }
    private lateinit var search: EditText
    private lateinit var customOnly: SwitchCompat
    private lateinit var empty: TextView
    private lateinit var adapter: AppAdapter
    private var apps: List<App>? = null
    private var loadFailed = false
    private var picker: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.thermal_apps_title)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val root = layoutInflater.inflate(
            R.layout.thermal_apps, findViewById<ViewGroup>(SettingsLibR.id.content_frame), true,
        )
        search = root.findViewById(R.id.thermal_apps_search)
        customOnly = root.findViewById(R.id.thermal_apps_custom_only)
        empty = root.findViewById(R.id.thermal_apps_empty)
        adapter = AppAdapter().apply {
            stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        }
        root.findViewById<RecyclerView>(R.id.thermal_apps_list).apply {
            layoutManager = LinearLayoutManager(this@ThermalAppsActivity)
            adapter = this@ThermalAppsActivity.adapter
        }
        search.doAfterTextChanged { updateList() }
        customOnly.setOnCheckedChangeListener { _, _ -> updateList() }
        val pm = packageManager
        val locale = resources.configuration.locales[0]
        loader.execute {
            val result = try {
                val collator = Collator.getInstance(locale)
                pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    PackageManager.MATCH_ALL,
                ).mapNotNull { it.activityInfo?.applicationInfo }
                    .distinctBy { it.packageName }
                    .map { App(it.packageName, it.loadLabel(pm).toString()) }
                    .sortedWith { a, b ->
                        collator.compare(a.name, b.name).takeIf { it != 0 }
                            ?: a.packageName.compareTo(b.packageName)
                    }
            } catch (e: RuntimeException) {
                Log.w("ThermalApps", "Could not list launchable apps", e)
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                apps = result
                loadFailed = result == null
                updateList()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateList()
    }

    override fun onDestroy() {
        picker?.dismiss()
        super.onDestroy()
    }

    private fun updateList() {
        val query = search.text.toString().trim()
        val settings = state.all
        val rows = apps.orEmpty().mapNotNull { app ->
            val saved = settings["app_scene:${app.packageName}"]
            val scene = Scene.entries.firstOrNull { it.name == saved }
            if (customOnly.isChecked && scene == null) return@mapNotNull null
            if (!app.name.contains(query, ignoreCase = true) &&
                !app.packageName.contains(query, ignoreCase = true)
            ) return@mapNotNull null
            Row(app, scene)
        }
        empty.isVisible = rows.isEmpty()
        empty.setText(when {
            loadFailed -> R.string.thermal_apps_load_failed
            apps == null -> R.string.thermal_apps_loading
            query.isNotEmpty() -> R.string.thermal_apps_no_matches
            customOnly.isChecked -> R.string.thermal_apps_no_custom
            else -> R.string.thermal_apps_no_matches
        })
        adapter.submitList(rows)
    }

    private fun showPicker(app: App) {
        if (picker?.isShowing == true) return
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
        val key = "app_scene:${app.packageName}"
        val labels = arrayOf(getString(R.string.thermal_app_automatic)) +
            Scene.entries.map { getString(it.label) }
        val current = Scene.entries.indexOfFirst { it.name == state.getString(key, null) } + 1
        picker = AlertDialog.Builder(this)
            .setTitle(app.name)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                if (which != current) {
                    state.edit().apply {
                        if (which == 0) remove(key) else putString(key, Scene.entries[which - 1].name)
                    }.apply()
                    updateList()
                    ThermalSceneService.start(this)
                }
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class AppAdapter : ListAdapter<Row, AppHolder>(object : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(oldItem: Row, newItem: Row) =
            oldItem.app.packageName == newItem.app.packageName

        override fun areContentsTheSame(oldItem: Row, newItem: Row) = oldItem == newItem
    }) {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = AppHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.thermal_app_row, parent, false),
        )

        override fun onBindViewHolder(holder: AppHolder, position: Int) {
            val row = getItem(position)
            holder.title.text = row.app.name
            holder.packageName.text = row.app.packageName
            holder.scene.setText(row.scene?.label ?: R.string.thermal_app_automatic)
            holder.itemView.setOnClickListener { showPicker(row.app) }
        }
    }

    private class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(android.R.id.title)
        val packageName: TextView = view.findViewById(android.R.id.summary)
        val scene: TextView = view.findViewById(R.id.thermal_app_scene)
    }

    private companion object {
        val loader = Executors.newSingleThreadExecutor()
    }
}
