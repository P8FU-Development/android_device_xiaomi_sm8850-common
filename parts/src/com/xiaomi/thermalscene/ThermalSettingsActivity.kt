/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.thermalscene

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R

class ThermalSettingsActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.thermal_settings_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, ThermalSettingsFragment())
                .commit()
        }
    }
}

class ThermalSettingsFragment : SettingsBasePreferenceFragment(),
    SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var automatic: MainSwitchPreference
    private lateinit var status: Preference
    private lateinit var appScenes: Preference
    private val state get() = requireContext().getSharedPreferences("scene_status", Context.MODE_PRIVATE)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_thermal, rootKey)
        automatic = findPreference("thermal_automatic")!!
        status = findPreference("thermal_current_scene")!!
        appScenes = findPreference("thermal_apps")!!
        automatic.isChecked = state.getBoolean("automatic", true)
        automatic.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
            val current = state.getString("scene", Scene.NORMAL.name) ?: Scene.NORMAL.name
            state.edit().putBoolean("automatic", enabled).putString("manual_scene", current).apply()
            status.isEnabled = !enabled
            appScenes.isEnabled = enabled
            ThermalSceneService.start(requireContext())
            true
        }
        status.setOnPreferenceClickListener {
            showScenePicker()
            true
        }
        appScenes.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), ThermalAppsActivity::class.java))
            true
        }
        findPreference<Preference>("thermal_scenarios")!!.setOnPreferenceClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.thermal_scenarios_title)
                .setMessage(R.string.thermal_scenarios_details)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            true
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
        val enabled = state.getBoolean("automatic", true)
        automatic.isChecked = enabled
        status.setSummary(sceneLabel(state.getString("scene", null)))
        status.isEnabled = !enabled
        appScenes.isEnabled = enabled
    }

    private fun showScenePicker() {
        val scenes = Scene.values()
        val labels = scenes.map { getString(it.label) }.toTypedArray()
        val current = scenes.indexOfFirst {
            it.name == state.getString("manual_scene", state.getString("scene", Scene.NORMAL.name))
        }.coerceAtLeast(0)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.thermal_select_scene_title)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val scene = scenes[which]
                state.edit().putBoolean("automatic", false).putString("manual_scene", scene.name).apply()
                automatic.isChecked = false
                status.isEnabled = true
                ThermalSceneService.start(requireContext())
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
