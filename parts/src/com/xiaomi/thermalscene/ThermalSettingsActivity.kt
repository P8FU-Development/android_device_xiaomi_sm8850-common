/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.thermalscene

import com.xiaomi.settings.R

import android.app.AlertDialog
import android.content.SharedPreferences
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.preference.Preference
import android.preference.PreferenceActivity
import android.preference.SwitchPreference
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView

@Suppress("DEPRECATION")
class ThermalSettingsActivity : PreferenceActivity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var automatic: SwitchPreference
    private lateinit var status: Preference
    private lateinit var appScenes: Preference
    private val state get() = getSharedPreferences("scene_status", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferenceScreen = preferenceManager.createPreferenceScreen(this).apply {
            automatic = SwitchPreference(this@ThermalSettingsActivity).apply {
                setTitle(R.string.thermal_automatic)
                setSummary(R.string.thermal_automatic_summary)
                isPersistent = false
                isChecked = state.getBoolean("automatic", true)
                setOnPreferenceChangeListener { _, newValue ->
                    val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                    val current = state.getString("scene", Scene.NORMAL.name) ?: Scene.NORMAL.name
                    state.edit()
                        .putBoolean("automatic", enabled)
                        .putString("manual_scene", current)
                        .apply()
                    status.isEnabled = !enabled
                    appScenes.isEnabled = enabled
                    ThermalSceneService.start(this@ThermalSettingsActivity)
                    true
                }
            }
            addPreference(automatic)
            status = Preference(this@ThermalSettingsActivity).apply {
                setTitle(R.string.thermal_current_scene)
                setOnPreferenceClickListener {
                    showScenePicker()
                    true
                }
            }
            addPreference(status)
            appScenes = Preference(this@ThermalSettingsActivity).apply {
                setTitle(R.string.thermal_apps_title)
                setSummary(R.string.thermal_apps_summary)
                setOnPreferenceClickListener {
                    showApps()
                    true
                }
            }
            addPreference(appScenes)
            addPreference(Preference(this@ThermalSettingsActivity).apply {
                setTitle(R.string.thermal_scenarios_title)
                setSummary(R.string.thermal_scenarios_summary)
                setOnPreferenceClickListener {
                    AlertDialog.Builder(this@ThermalSettingsActivity)
                        .setTitle(R.string.thermal_scenarios_title)
                        .setMessage(R.string.thermal_scenarios_details)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    true
                }
            })
        }
        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        state.registerOnSharedPreferenceChangeListener(this)
        updateStatus()
    }

    override fun onPause() {
        state.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) = updateStatus()

    private fun updateStatus() {
        status.setSummary(sceneLabel(state.getString("scene", null)))
        status.isEnabled = !automatic.isChecked
        appScenes.isEnabled = automatic.isChecked
    }

    private fun showApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .map { it.packageName to packageManager.getApplicationLabel(it).toString() }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
        var visibleApps = apps
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            apps.map { it.second }.toMutableList())
        val search = EditText(this).apply {
            setSingleLine(true)
            setHint(R.string.thermal_apps_search_hint)
        }
        val list = ListView(this).apply { this.adapter = adapter }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(list, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.55f).toInt()))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.thermal_apps_title)
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        list.setOnItemClickListener { _, _, position, _ ->
            val (packageName, label) = visibleApps[position]
            dialog.dismiss()
            showAppScenePicker(packageName, label)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                visibleApps = apps.filter { (packageName, label) ->
                    label.contains(query, ignoreCase = true) ||
                        packageName.contains(query, ignoreCase = true)
                }
                adapter.clear()
                adapter.addAll(visibleApps.map { it.second })
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
    }

    private fun showAppScenePicker(packageName: String, label: String) {
        val scenes = Scene.values()
        val labels = arrayOf(getString(R.string.thermal_app_automatic)) +
            scenes.map { getString(sceneLabel(it.name)) }
        val key = "app_scene:$packageName"
        val selected = scenes.indexOfFirst { it.name == state.getString(key, null) } + 1
        AlertDialog.Builder(this)
            .setTitle(label)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                val editor = state.edit()
                if (which == 0) editor.remove(key) else editor.putString(key, scenes[which - 1].name)
                editor.apply()
                ThermalSceneService.start(this)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showScenePicker() {
        val scenes = Scene.values()
        val labels = scenes.map { getString(sceneLabel(it.name)) }.toTypedArray()
        val current = scenes.indexOfFirst {
            it.name == state.getString("manual_scene", state.getString("scene", Scene.NORMAL.name))
        }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.thermal_select_scene_title)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val scene = scenes[which]
                state.edit()
                    .putBoolean("automatic", false)
                    .putString("manual_scene", scene.name)
                    .apply()
                automatic.isChecked = false
                status.isEnabled = true
                ThermalSceneService.start(this)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun sceneLabel(scene: String?): Int = when (scene) {
        "NORMAL" -> R.string.scene_normal
        "PHONE" -> R.string.scene_phone
        "NAVIGATION" -> R.string.scene_navigation
        "VIDEO" -> R.string.scene_video
        "VIDEOCHAT" -> R.string.scene_videochat
        "CAMERA" -> R.string.scene_camera
        "MGAME" -> R.string.scene_game
        "CHARGE" -> R.string.scene_charge
        else -> R.string.scene_unknown
    }
}
