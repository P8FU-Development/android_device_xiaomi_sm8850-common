/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.thermalscene

import com.xiaomi.settings.R

import android.app.AlertDialog
import android.content.SharedPreferences
import android.content.Intent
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
                    startActivity(Intent(this@ThermalSettingsActivity, ThermalAppsActivity::class.java))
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

    private fun showScenePicker() {
        val scenes = Scene.values()
        val labels = scenes.map { getString(it.label) }.toTypedArray()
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
}
