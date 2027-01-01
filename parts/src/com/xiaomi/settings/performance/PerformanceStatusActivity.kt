/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.performance

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R
import com.xiaomi.settings.cpu.CpuStatusActivity
import com.xiaomi.settings.gpu.GpuStatusActivity

class PerformanceStatusActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.performance_status_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, PerformanceStatusFragment())
                .commit()
        }
    }
}

class PerformanceStatusFragment : PreferenceFragmentCompat() {
    private lateinit var batterySaver: Preference
    private lateinit var thermal: Preference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
        batterySaver = Preference(context).apply {
            setTitle(R.string.performance_status_battery_saver)
            isIconSpaceReserved = false
            val settings = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            if (context.packageManager.resolveActivity(settings, 0) == null) {
                isSelectable = false
            } else {
                setOnPreferenceClickListener {
                    try {
                        startActivity(settings)
                    } catch (_: ActivityNotFoundException) {
                        isSelectable = false
                    } catch (_: SecurityException) {
                        isSelectable = false
                    }
                    true
                }
            }
        }
        preferenceScreen.addPreference(batterySaver)
        thermal = Preference(context).apply {
            setTitle(R.string.performance_status_thermal)
            isSelectable = false
            isIconSpaceReserved = false
        }
        preferenceScreen.addPreference(thermal)
        preferenceScreen.addPreference(Preference(context).apply {
            setTitle(R.string.cpu_status_refresh)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                refreshStatus()
                true
            }
        })
        val diagnostics = PreferenceCategory(context).apply {
            setTitle(R.string.performance_status_diagnostics)
            isIconSpaceReserved = false
        }
        preferenceScreen.addPreference(diagnostics)
        diagnostics.addPreference(diagnosticPage(R.string.cpu_status_title, R.string.cpu_status_summary,
            CpuStatusActivity::class.java))
        diagnostics.addPreference(diagnosticPage(R.string.gpu_status_title, R.string.gpu_status_summary,
            GpuStatusActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val power = requireContext().getSystemService(PowerManager::class.java)
        batterySaver.setSummary(when (power?.isPowerSaveMode) {
            true -> R.string.performance_status_on
            false -> R.string.performance_status_off
            null -> R.string.cpu_status_unavailable
        })
        thermal.setSummary(when (power?.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> R.string.performance_status_thermal_none
            PowerManager.THERMAL_STATUS_LIGHT -> R.string.performance_status_thermal_light
            PowerManager.THERMAL_STATUS_MODERATE -> R.string.performance_status_thermal_moderate
            PowerManager.THERMAL_STATUS_SEVERE -> R.string.performance_status_thermal_severe
            PowerManager.THERMAL_STATUS_CRITICAL -> R.string.performance_status_thermal_critical
            PowerManager.THERMAL_STATUS_EMERGENCY -> R.string.performance_status_thermal_emergency
            PowerManager.THERMAL_STATUS_SHUTDOWN -> R.string.performance_status_thermal_shutdown
            else -> R.string.cpu_status_unavailable
        })
    }

    private fun diagnosticPage(label: Int, description: Int, activity: Class<*>) =
        Preference(requireContext()).apply {
            setTitle(label)
            setSummary(description)
            isIconSpaceReserved = false
            intent = Intent(requireContext(), activity)
        }
}
