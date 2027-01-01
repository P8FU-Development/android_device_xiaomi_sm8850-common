/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.gpu

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R
import java.text.NumberFormat
import java.util.concurrent.Executors

class GpuStatusActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.gpu_status_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, GpuStatusFragment())
                .commit()
        }
    }
}

class GpuStatusFragment : PreferenceFragmentCompat() {
    private lateinit var refresh: Preference
    private val rows = mutableMapOf<Int, Preference>()

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
        for (label in statusLabels) {
            val row = Preference(context).apply {
                setTitle(label)
                isSelectable = false
                isIconSpaceReserved = false
            }
            rows[label] = row
            preferenceScreen.addPreference(row)
        }
        preferenceScreen.addPreference(Preference(context).apply {
            setSummary(R.string.gpu_status_note)
            isSelectable = false
            isIconSpaceReserved = false
        })
        refresh = Preference(context).apply {
            setTitle(R.string.cpu_status_refresh)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                refreshStatus()
                true
            }
        }
        preferenceScreen.addPreference(refresh)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val button = refresh
        if (!button.isEnabled) return
        val owner = viewLifecycleOwner
        button.isEnabled = false
        reader.execute {
            val snapshot = GpuStatusReader.read()
            main.post {
                button.isEnabled = true
                if (owner.lifecycle.currentState != Lifecycle.State.DESTROYED) showStatus(snapshot)
            }
        }
    }

    private fun showStatus(snapshot: GpuStatusReader.Snapshot) {
        val locale = resources.configuration.locales[0]
        val number = NumberFormat.getNumberInstance(locale)
        val percent = NumberFormat.getPercentInstance(locale)
        fun clock(mhz: Int?) = mhz?.let {
            getString(R.string.gpu_status_mhz, number.format(it))
        }
        fun show(label: Int, value: String?) {
            rows.getValue(label).summary = value ?: getString(R.string.cpu_status_unavailable)
        }

        show(R.string.gpu_status_model, snapshot.model)
        show(R.string.gpu_status_clock, clock(snapshot.clockMhz))
        show(R.string.gpu_status_busy, snapshot.busyPercent?.let { percent.format(it / 100.0) })
        show(R.string.gpu_status_temperature, snapshot.temperatureMilliCelsius?.let {
            getString(R.string.gpu_status_celsius, number.format(it / 1000.0))
        })
        show(R.string.gpu_status_min, clock(snapshot.minClockMhz))
        show(R.string.gpu_status_max, clock(snapshot.maxClockMhz))
        show(R.string.gpu_status_clocks, snapshot.availableClocksMhz.takeIf { it.isNotEmpty() }
            ?.let { getString(R.string.gpu_status_mhz, it.joinToString { mhz -> number.format(mhz) }) })
    }

    companion object {
        private val reader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
        private val statusLabels = intArrayOf(
            R.string.gpu_status_model,
            R.string.gpu_status_clock,
            R.string.gpu_status_busy,
            R.string.gpu_status_temperature,
            R.string.gpu_status_min,
            R.string.gpu_status_max,
            R.string.gpu_status_clocks,
        )
    }
}
