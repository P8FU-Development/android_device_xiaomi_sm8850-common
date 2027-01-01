/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.performance

import android.content.Intent
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.widget.SettingsBasePreferenceFragment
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

class PerformanceStatusFragment : SettingsBasePreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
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

    private fun diagnosticPage(label: Int, description: Int, activity: Class<*>) =
        Preference(requireContext()).apply {
            setTitle(label)
            setSummary(description)
            isIconSpaceReserved = false
            setWidgetLayoutResource(R.layout.preference_widget_chevron)
            intent = Intent(requireContext(), activity)
        }
}
