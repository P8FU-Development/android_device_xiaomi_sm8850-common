/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.cpu

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R
import java.text.NumberFormat
import java.util.concurrent.Executors

class CpuStatusActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.cpu_status_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, CpuStatusFragment())
                .commit()
        }
    }
}

class CpuStatusFragment : PreferenceFragmentCompat() {
    private lateinit var online: Preference
    private lateinit var groups: PreferenceCategory
    private lateinit var refresh: Preference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)
        online = statusRow().apply { setTitle(R.string.cpu_status_online) }
        preferenceScreen.addPreference(online)
        groups = PreferenceCategory(context).apply {
            setTitle(R.string.cpu_status_groups)
            isIconSpaceReserved = false
        }
        preferenceScreen.addPreference(groups)
        preferenceScreen.addPreference(statusRow().apply { setSummary(R.string.cpu_status_note) })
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
        if (!refresh.isEnabled) return
        val owner = viewLifecycleOwner
        refresh.isEnabled = false
        reader.execute {
            val snapshot = CpuStatusReader.read()
            main.post {
                if (owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@post
                showStatus(snapshot)
                refresh.isEnabled = true
            }
        }
    }

    private fun showStatus(snapshot: CpuStatusReader.Snapshot) {
        val onlineCpus = snapshot.online
        val presentCpus = snapshot.present
        online.summary = when {
            onlineCpus == null -> getString(R.string.cpu_status_unavailable)
            presentCpus == null || !presentCpus.containsAll(onlineCpus) ->
                getString(R.string.cpu_status_online_list, onlineCpus.joinToString())
            else -> getString(R.string.cpu_status_online_count, onlineCpus.size, presentCpus.size,
                onlineCpus.joinToString())
        }
        groups.removeAll()
        if (snapshot.groups.isEmpty()) {
            groups.addPreference(statusRow().apply { setTitle(R.string.cpu_status_unavailable) })
        }
        val frequencyFormat = NumberFormat.getNumberInstance(resources.configuration.locales[0])
        for (group in snapshot.groups) {
            groups.addPreference(statusRow().apply {
                title = getString(R.string.cpu_status_online_list, group.cpus.joinToString())
                summary = buildList {
                    if (onlineCpus != null) {
                        add(getString(R.string.cpu_status_group_online,
                            group.cpus.count { it in onlineCpus }, group.cpus.size))
                    }
                    group.maxFrequencyKhz?.let { khz ->
                        add(getString(R.string.cpu_status_group_max, frequencyFormat.format(khz / 1000.0)))
                    }
                }.joinToString("\n").ifEmpty { getString(R.string.cpu_status_unavailable) }
            })
        }
    }

    private fun statusRow() = Preference(requireContext()).apply {
        isSelectable = false
        isIconSpaceReserved = false
    }

    companion object {
        private val reader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
    }
}
