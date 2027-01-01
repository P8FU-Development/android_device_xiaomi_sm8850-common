/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.memory

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import androidx.lifecycle.Lifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R
import java.text.NumberFormat
import java.util.concurrent.Executors

class MemoryStatusActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.memory_status_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, MemoryStatusFragment())
                .commit()
        }
    }
}

class MemoryStatusFragment : PreferenceFragmentCompat() {
    private val rows = mutableMapOf<Int, Preference>()
    private lateinit var refresh: Preference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
        addSection(R.string.memory_status_ram, R.string.memory_status_ram_total, R.string.memory_status_ram_available)
        addSection(R.string.memory_status_swap, R.string.memory_status_swap_usage)
        addSection(R.string.memory_status_zram, R.string.memory_status_algorithm, R.string.memory_status_original,
            R.string.memory_status_compressed, R.string.memory_status_zram_ram, R.string.memory_status_ratio)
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

    private fun addSection(title: Int, vararg labels: Int) {
        val context = requireContext()
        val section = PreferenceCategory(context).apply {
            setTitle(title)
            isIconSpaceReserved = false
        }
        preferenceScreen.addPreference(section)
        for (label in labels) {
            val row = Preference(context).apply {
                setTitle(label)
                isSelectable = false
                isIconSpaceReserved = false
            }
            rows[label] = row
            section.addPreference(row)
        }
    }

    private fun refreshStatus() {
        val button = refresh
        if (!button.isEnabled) return
        val owner = viewLifecycleOwner
        button.isEnabled = false
        reader.execute {
            val snapshot = MemoryStatusReader.read()
            main.post {
                button.isEnabled = true
                if (owner.lifecycle.currentState != Lifecycle.State.DESTROYED) showStatus(snapshot)
            }
        }
    }

    private fun showStatus(snapshot: MemoryStatusReader.Snapshot) {
        val context = requireContext()
        fun size(bytes: Long?) = bytes?.let { Formatter.formatFileSize(context, it) }
        fun show(label: Int, value: String?) {
            rows.getValue(label).summary = value ?: getString(R.string.cpu_status_unavailable)
        }

        show(R.string.memory_status_ram_total, size(snapshot.totalRamBytes))
        show(R.string.memory_status_ram_available, size(snapshot.availableRamBytes))
        val swap = snapshot.totalSwapBytes
        val used = snapshot.usedSwapBytes
        show(R.string.memory_status_swap_usage, when {
            swap == 0L -> getString(R.string.memory_status_swap_off)
            swap != null && used != null -> getString(R.string.memory_status_swap_used, size(used), size(swap))
            swap != null -> getString(R.string.memory_status_swap_total, size(swap))
            else -> null
        })

        val stats = snapshot.zram
        show(R.string.memory_status_algorithm, snapshot.algorithm)
        show(R.string.memory_status_original, size(stats?.originalBytes))
        show(R.string.memory_status_compressed, size(stats?.compressedBytes))
        show(R.string.memory_status_zram_ram, size(stats?.ramBytes))
        if (stats != null && stats.compressedBytes > 0) {
            val format = NumberFormat.getNumberInstance(resources.configuration.locales[0])
            val ratio = stats.originalBytes.toDouble() / stats.compressedBytes
            show(R.string.memory_status_ratio, getString(R.string.memory_status_ratio_value, format.format(ratio)))
        } else {
            show(R.string.memory_status_ratio, null)
        }
    }

    companion object {
        private val reader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
    }
}
