/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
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
    private lateinit var orientation: SwitchPreferenceCompat
    private var statusRequest = 0
    private val settingObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (isResumed) refreshStatus(STATUS_RETRIES)
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_touch, rootKey)
        switchBar = findPreference(TouchReportRateService.SETTING_KEY)!!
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
        findPreference<Preference>("touch_test")!!.setOnPreferenceClickListener {
            if (parentFragmentManager.findFragmentByTag("touch_test") == null) {
                TouchTestDialog().showNow(parentFragmentManager, "touch_test")
            }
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
        if (orientation.isVisible) {
            orientation.isChecked = TouchOrientationSync.isEnabled(requireContext())
        }
        refreshStatus(STATUS_RETRIES)
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(settingObserver)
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

    fun restoreStandardMode() {
        selectMode(false)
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
        readMode(++statusRequest, if (selectedHigh) Mode.HIGH else Mode.STANDARD, retries)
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
                (activity as? TouchSettingsActivity)?.setResetAvailable(available)
                if (available && mode != expected && retries > 0) {
                    mainHandler.postDelayed(
                        {
                            if (request == statusRequest && isResumed) {
                                readMode(request, expected, retries - 1)
                            }
                        },
                        STATUS_RETRY_DELAY_MS,
                    )
                }
            }
        }
    }

    private fun showError(message: Int) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }
}
