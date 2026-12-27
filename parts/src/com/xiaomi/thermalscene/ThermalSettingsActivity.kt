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
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
                packageManager.getApplicationLabel(it).toString()
            })
        val labels = apps.map { packageManager.getApplicationLabel(it).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.thermal_apps_title)
            .setItems(labels) { _, which ->
                val app = apps[which]
                showAppScenePicker(app.packageName, labels[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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
