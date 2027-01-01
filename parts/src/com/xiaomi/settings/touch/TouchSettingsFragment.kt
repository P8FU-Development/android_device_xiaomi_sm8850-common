/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.content.Context
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R
import com.xiaomi.settings.touch.TouchReportRateService.Mode
import java.util.concurrent.Executors

class TouchSettingsFragment : SettingsBasePreferenceFragment() {

    companion object {
        private const val TAG = "TouchSettingsFragment"
        private const val STATUS_RETRIES = 6
        private const val STATUS_RETRY_DELAY_MS = 900L
        private val reader = Executors.newSingleThreadExecutor()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var switchBar: MainSwitchPreference
    private lateinit var hardwareStatus: Preference
    private lateinit var refreshRate: Preference
    private lateinit var reapply: Preference
    private lateinit var orientation: SwitchPreferenceCompat
    private var displayManager: DisplayManager? = null
    private var statusRequest = 0
    private val settingObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (isResumed) refreshStatus(STATUS_RETRIES)
        }
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (view?.display?.displayId == displayId) updateDisplayRefreshRate()
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_touch, rootKey)
        switchBar = findPreference(TouchReportRateService.SETTING_KEY)!!
        hardwareStatus = findPreference("touch_hardware_status")!!
        refreshRate = findPreference("touch_display_refresh_rate")!!
        reapply = findPreference("touch_reapply")!!
        orientation = findPreference(TouchOrientationSync.KEY)!!
        orientation.isVisible = TouchOrientationSync.isSupportedDevice()
        orientation.setOnPreferenceChangeListener { _, value ->
            val context = requireContext()
            val saved = try {
                TouchOrientationSync.setEnabled(context, value == true)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not save touch orientation setting", e)
                false
            }
            if (saved) requestApply(context) else showError(R.string.touch_save_failed)
            saved
        }
        switchBar.setOnPreferenceChangeListener { _, value -> selectMode(value == true) }
        reapply.setOnPreferenceClickListener {
            val context = requireContext()
            requestApply(context)
            true
        }
        findPreference<Preference>("touch_reset")!!.setOnPreferenceClickListener {
            selectMode(false)
            true
        }
        findPreference<Preference>("touch_test")!!.setOnPreferenceClickListener {
            if (parentFragmentManager.findFragmentByTag("touch_test") == null) {
                TouchTestDialog().showNow(parentFragmentManager, "touch_test")
            }
            true
        }
        findPreference<Preference>("touch_sampling_info")!!.setOnPreferenceClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.touch_sampling_info_title)
                .setMessage(
                    getString(R.string.touch_sampling_info_summary) + "\n\n" +
                        getString(R.string.touch_sampling_battery_summary),
                )
                .setPositiveButton(android.R.string.ok, null)
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        requireContext().contentResolver.registerContentObserver(
            Settings.System.getUriFor(TouchReportRateService.SETTING_KEY),
            false,
            settingObserver,
            UserHandle.USER_CURRENT,
        )
        displayManager = requireContext().getSystemService(DisplayManager::class.java)?.also {
            it.registerDisplayListener(displayListener, mainHandler)
        }
        updateDisplayRefreshRate()
        if (orientation.isVisible) {
            orientation.isChecked = TouchOrientationSync.isEnabled(requireContext())
        }
        refreshStatus(STATUS_RETRIES)
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(settingObserver)
        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null
        statusRequest++
        super.onPause()
    }

    private fun selectMode(high: Boolean): Boolean {
        val context = requireContext()
        val saved = try {
            TouchReportRateService.setHighRateSelected(context, high)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not save touch mode", e)
            false
        }
        if (saved) {
            requestApply(context)
        } else {
            showError(R.string.touch_save_failed)
        }
        return saved
    }

    private fun requestApply(context: Context) {
        val retries = try {
            TouchReportRateService.startService(context)
            STATUS_RETRIES
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not request touch mode reapply", e)
            showError(R.string.touch_apply_failed)
            0
        }
        refreshStatus(retries)
    }

    private fun refreshStatus(retries: Int) {
        val selectedHigh = TouchReportRateService.isHighRateSelected(requireContext())
        switchBar.isChecked = selectedHigh
        hardwareStatus.setSummary(R.string.touch_mode_checking)
        readMode(++statusRequest, if (selectedHigh) Mode.HIGH else Mode.STANDARD, retries)
    }

    private fun updateDisplayRefreshRate() {
        val hz = view?.display?.refreshRate
        refreshRate.summary = if (hz != null && hz > 0) {
            getString(R.string.touch_display_refresh_rate_hz, hz)
        } else {
            getString(R.string.touch_mode_unavailable)
        }
    }

    private fun readMode(request: Int, expected: Mode, retries: Int) {
        reader.execute {
            val (available, mode) = try {
                val declared = TouchReportRateService.isReportRateWritable()
                declared to if (declared) TouchReportRateService.readMode() else Mode.UNAVAILABLE
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not check touch mode support", e)
                false to Mode.UNAVAILABLE
            }
            val orientationAvailable = available && TouchOrientationSync.isAvailable()
            mainHandler.post {
                if (request != statusRequest || !isResumed) return@post
                switchBar.isEnabled = available
                // Always allow turning the feature off if the HAL becomes unavailable.
                orientation.isEnabled = orientationAvailable || orientation.isChecked
                reapply.isEnabled = available
                findPreference<Preference>("touch_reset")!!.isEnabled = available
                if (available && mode != expected && retries > 0) {
                    mainHandler.postDelayed(
                        {
                            if (request == statusRequest && isResumed) {
                                readMode(request, expected, retries - 1)
                            }
                        },
                        STATUS_RETRY_DELAY_MS,
                    )
                } else {
                    hardwareStatus.setSummary(
                        when (mode) {
                            Mode.STANDARD -> R.string.touch_mode_standard
                            Mode.HIGH -> R.string.touch_mode_high
                            Mode.MIXED -> R.string.touch_mode_mixed
                            Mode.UNAVAILABLE -> R.string.touch_mode_unavailable
                        },
                    )
                }
            }
        }
    }

    private fun showError(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }
}
