/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-FileCopyrightText: 2026 NullCode1337
 * Charge limit controls adapted from Synkaeon-Devices commit f1a8d83.
 * Background charging I/O inspired by FEBRIAN RAHMAD CAHYA, commit a4fa694.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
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
    private var statusGeneration = 0
    private val powerStatus by lazy { findPreference<Preference>("charging_status_power")!! }
    private val batteryStatus by lazy { findPreference<Preference>("charging_status_battery")!! }
    private val bypassStatus by lazy { findPreference<Preference>("charging_status_bypass")!! }
    private val bypassListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refreshBypassStatus()
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateBatteryStatus(intent)
            refreshBypassStatus()
        }
    }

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
        // FooterPreference defaults to the end of the screen regardless of XML order.
        findPreference<Preference>("charging_temp_cutoff_info")!!.order = 2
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

    override fun onStart() {
        super.onStart()
        val context = requireContext()
        BypassChargingUtils.prefs(context).registerOnSharedPreferenceChangeListener(bypassListener)
        context.registerReceiver(
            batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED,
        )
        refreshBypassStatus()
    }

    override fun onStop() {
        val context = requireContext()
        context.unregisterReceiver(batteryReceiver)
        BypassChargingUtils.prefs(context).unregisterOnSharedPreferenceChangeListener(bypassListener)
        statusGeneration++
        super.onStop()
    }

    private fun updateBatteryStatus(intent: Intent) {
        val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> R.string.charging_status_charging
            BatteryManager.BATTERY_STATUS_DISCHARGING -> R.string.charging_status_discharging
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> R.string.charging_status_not_charging
            BatteryManager.BATTERY_STATUS_FULL -> R.string.charging_status_full
            else -> R.string.charging_status_unavailable
        }
        val source = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)) {
            0 -> R.string.charging_status_unplugged
            BatteryManager.BATTERY_PLUGGED_AC, BatteryManager.BATTERY_PLUGGED_USB ->
                R.string.charging_status_wired
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> R.string.charging_status_wireless
            BatteryManager.BATTERY_PLUGGED_DOCK -> R.string.charging_status_dock
            else -> R.string.charging_status_unavailable
        }
        powerStatus.summary = getString(R.string.charging_status_pair, getString(status), getString(source))

        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)
        val levelText = if (present && scale > 0 && level in 0..scale) {
            getString(R.string.charging_status_level, (level * 100L / scale).toInt())
        } else {
            getString(R.string.charging_status_unavailable)
        }
        val temperatureText = if (present && temp != Int.MIN_VALUE) {
            getString(R.string.charging_status_temperature, temp / 10.0)
        } else {
            getString(R.string.charging_status_unavailable)
        }
        batteryStatus.summary = getString(R.string.charging_status_pair, levelText, temperatureText)
    }

    private fun refreshBypassStatus() {
        val generation = ++statusGeneration
        ioExecutor.execute {
            val vote = BypassChargingUtils.readKernelBypassVote()
            mainHandler.post {
                if (generation == statusGeneration && isAdded) {
                    bypassStatus.setSummary(when (vote) {
                        true -> R.string.charging_status_bypass_on
                        false -> R.string.charging_status_bypass_off
                        null -> R.string.charging_status_unavailable
                    })
                }
            }
        }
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
