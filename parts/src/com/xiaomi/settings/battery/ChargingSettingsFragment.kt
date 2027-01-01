/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-FileCopyrightText: 2026 NullCode1337
 * Charge limit controls adapted from Synkaeon-Devices commit f1a8d83.
 * Background charging I/O inspired by FEBRIAN RAHMAD CAHYA, commit a4fa694.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.battery

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R
import java.util.concurrent.Executors

class ChargingSettingsFragment :
    SettingsBasePreferenceFragment(), Preference.OnPreferenceChangeListener {

    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        // Keep pending writes and subsequent screen refreshes ordered across
        // fragment instances when the activity is recreated.
        private val ioExecutor = Executors.newSingleThreadExecutor()
    }

    private val limitEnabledPref by lazy {
        findPreference<SwitchPreferenceCompat>(ChargingLimitUtils.SETTING_ENABLED_KEY)!!
    }
    private val limitPercentPref by lazy {
        findPreference<SeekBarPreference>(ChargingLimitUtils.SETTING_PERCENT_KEY)!!
    }
    private val cutoffPref by lazy {
        findPreference<ListPreference>(ChargingThermalUtils.SETTING_KEY)!!
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_charging, rootKey)
        cutoffPref.setWidgetLayoutResource(R.layout.preference_widget_chevron)

        val ctx = requireContext()
        val supported = ChargingLimitUtils.isSupported()
        val percent = ChargingLimitUtils.getLimit(ctx)
        limitEnabledPref.isChecked = ChargingLimitUtils.isEnabled(ctx)
        limitEnabledPref.isEnabled = supported
        limitEnabledPref.onPreferenceChangeListener = this
        limitPercentPref.min = ChargingLimitUtils.MIN_PERCENT
        limitPercentPref.max = ChargingLimitUtils.MAX_PERCENT
        limitPercentPref.seekBarIncrement = 1
        limitPercentPref.showSeekBarValue = true
        limitPercentPref.updatesContinuously = false
        limitPercentPref.value = percent
        limitPercentPref.summary = formatLimitSummary(percent)
        limitPercentPref.isEnabled = supported && limitEnabledPref.isChecked
        limitPercentPref.onPreferenceChangeListener = this

        val current = ChargingThermalUtils.getCutoff(requireContext())
        cutoffPref.value = current.toString()
        cutoffPref.isEnabled = ChargingThermalUtils.isSupported()
        cutoffPref.onPreferenceChangeListener = this
    }

    override fun onResume() {
        super.onResume()
        val context = requireContext().applicationContext
        limitEnabledPref.isEnabled = false
        limitPercentPref.isEnabled = false
        cutoffPref.isEnabled = false
        ioExecutor.execute {
            try {
                val limitSupported = ChargingLimitUtils.isSupported()
                val enabled = ChargingLimitUtils.isEnabled(context)
                val percent = ChargingLimitUtils.getLimit(context)
                val cutoffSupported = ChargingThermalUtils.isSupported()
                val cutoff = ChargingThermalUtils.getCutoff(context)
                mainHandler.post {
                    if (isAdded && preferenceScreen != null) {
                        limitEnabledPref.isChecked = enabled
                        limitPercentPref.value = percent
                        limitPercentPref.summary = formatLimitSummary(percent)
                        cutoffPref.value = cutoff.toString()
                        limitEnabledPref.isEnabled = limitSupported
                        limitPercentPref.isEnabled = limitSupported && enabled
                        cutoffPref.isEnabled = cutoffSupported
                    }
                }
            } catch (e: RuntimeException) {
                Log.e("ChargingSettings", "Could not refresh charging settings", e)
            }
        }
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any?): Boolean {
        val context = requireContext().applicationContext
        val operation: () -> Boolean
        val onSuccess: () -> Unit
        when (preference) {
            limitEnabledPref -> {
                val enabled = newValue as? Boolean ?: return false
                operation = { ChargingLimitUtils.setEnabled(context, enabled) }
                onSuccess = { limitEnabledPref.isChecked = enabled }
            }
            limitPercentPref -> {
                val percent = newValue as? Int ?: return false
                operation = { ChargingLimitUtils.setLimit(context, percent) }
                onSuccess = {
                    limitPercentPref.value = percent
                    limitPercentPref.summary = formatLimitSummary(percent)
                }
            }
            cutoffPref -> {
                val value = newValue as? String ?: return false
                val tempC = value.toIntOrNull() ?: return false
                operation = { ChargingThermalUtils.setCutoff(context, tempC) }
                onSuccess = { cutoffPref.value = value }
            }
            else -> return true
        }
        limitEnabledPref.isEnabled = false
        limitPercentPref.isEnabled = false
        cutoffPref.isEnabled = false
        ioExecutor.execute {
            val success = try {
                operation()
            } catch (e: RuntimeException) {
                Log.e("ChargingSettings", "Could not apply charging setting", e)
                false
            }
            mainHandler.post {
                if (isAdded && preferenceScreen != null) {
                    if (success) onSuccess()
                    limitEnabledPref.isEnabled = ChargingLimitUtils.isSupported()
                    limitPercentPref.isEnabled = limitEnabledPref.isEnabled && limitEnabledPref.isChecked
                    cutoffPref.isEnabled = ChargingThermalUtils.isSupported()
                }
            }
        }
        return false // Update the widget only after the write succeeds.
    }

    private fun formatLimitSummary(percent: Int): String = getString(
        R.string.charging_limit_percent_summary,
        percent,
        percent - ChargingLimitUtils.HYSTERESIS_PERCENT,
    )
}
