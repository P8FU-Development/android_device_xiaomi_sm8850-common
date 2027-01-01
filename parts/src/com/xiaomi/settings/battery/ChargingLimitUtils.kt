/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-FileCopyrightText: 2026 NullCode1337
 * Adapted from Synkaeon-Devices commit f1a8d830c70e6f4d8b818a99715c3954bf1305e6.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.battery

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Controls Xiaomi's native kernel SoC charging limit (SMART_CHG_ENDURANCE_PRO)
 * via /sys/class/xm_power/charger/smart_charge/smart_chg.
 *
 * Using SMART_CHG_ENDURANCE_PRO runs the limit loop in kernel space (1s work),
 * handles wired buck/quickchg and wireless chargers together, survives doze,
 * uses a separate "soc_limit" voter from bypass charging ("bypass"), and has
 * higher priority than smart_night. Hysteresis is fixed at 5% in the driver
 * (SMART_CHG_SOCLMT_CANCEL_DEFAULT).
 */
object ChargingLimitUtils {
    private const val TAG = "ChargingLimitUtils"
    const val SETTING_ENABLED_KEY = "charging_limit_enabled"
    const val SETTING_PERCENT_KEY = "charging_limit_percent"

    const val MIN_PERCENT = 50
    const val MAX_PERCENT = 95
    const val DEFAULT_PERCENT = 80
    const val HYSTERESIS_PERCENT = 5

    // union SMART_CHG_HEADER bitfield in mca_smart_charge.h:
    //   bit 0:     enable
    //   bit 4:     endurance_pro
    //   bits 16-23: soc_limit
    private const val FUNC_ENDURANCE_PRO = 1 shl 4
    private const val ENABLE_BIT = 1

    private val SYSFS_NODE = File("/sys/class/xm_power/charger/smart_charge/smart_chg")
    private val COMPAT_NODE = File("/sys/class/xm_power/charger/charge_interface/bypass_active")
    private val LINEAGE_NODE = File("/sys/class/xm_power/charger/charge_interface/lineage_charge_enabled")
    private val restoreHandler by lazy { Handler(Looper.getMainLooper()) }

    fun isSupported(): Boolean = SYSFS_NODE.exists() && SYSFS_NODE.canWrite() &&
        COMPAT_NODE.exists() && COMPAT_NODE.canRead() && LINEAGE_NODE.exists()

    fun isEnabled(context: Context): Boolean {
        return Settings.Global.getInt(
            context.contentResolver,
            SETTING_ENABLED_KEY,
            0,
        ) != 0
    }

    fun getLimit(context: Context): Int {
        return Settings.Global.getInt(
            context.contentResolver,
            SETTING_PERCENT_KEY,
            DEFAULT_PERCENT,
        ).coerceIn(MIN_PERCENT, MAX_PERCENT)
    }

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        if (!isSupported()) return false
        val percent = getLimit(context)
        val previous = isEnabled(context)
        val written = writeNode(encodeCommand(enabled, percent))
        if (written) {
            val saved = saveSetting(context, SETTING_ENABLED_KEY, if (enabled) 1 else 0)
            if (!saved) {
                if (!writeNode(encodeCommand(previous, percent))) {
                    Log.e(TAG, "Could not restore previous charging limit state")
                }
                return false
            }
            Log.i(TAG, "Charging limit ${if (enabled) "enabled at $percent%" else "disabled"}")
        }
        return written
    }

    @Synchronized
    fun setLimit(context: Context, percent: Int): Boolean {
        if (!isSupported()) return false
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        val previous = getLimit(context)
        val enabled = isEnabled(context)
        if (enabled) {
            if (!writeNode(encodeCommand(true, clamped))) {
                return false
            }
        }
        val saved = saveSetting(context, SETTING_PERCENT_KEY, clamped)
        if (!saved && enabled && !writeNode(encodeCommand(true, previous))) {
            Log.e(TAG, "Could not restore previous charging limit of $previous%")
        }
        if (saved && enabled) Log.i(TAG, "Updated active charging limit to $clamped%")
        return saved
    }

    private fun saveSetting(context: Context, key: String, value: Int): Boolean = try {
        Settings.Global.putInt(context.contentResolver, key, value).also { saved ->
            if (!saved) Log.e(TAG, "Failed to save $key")
        }
    } catch (e: RuntimeException) {
        Log.e(TAG, "Failed to save $key", e)
        false
    }

    fun restore(context: Context) {
        val app = context.applicationContext
        fun attempt(remaining: Int) {
            val completed = synchronized(this) {
                if (!isEnabled(app)) {
                    true
                } else if (isSupported() && writeNode(encodeCommand(true, getLimit(app)))) {
                    Log.i(TAG, "Restored charging limit")
                    true
                } else {
                    false
                }
            }
            if (completed) return
            if (remaining > 0) {
                restoreHandler.postDelayed({ attempt(remaining - 1) }, 1000)
            } else {
                Log.e(TAG, "Could not restore charging limit")
            }
        }
        attempt(30)
    }

    internal fun encodeCommand(enabled: Boolean, percent: Int): Int {
        if (!enabled) return FUNC_ENDURANCE_PRO
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return (clamped shl 16) or FUNC_ENDURANCE_PRO or ENABLE_BIT
    }

    private fun writeNode(value: Int): Boolean {
        return try {
            SYSFS_NODE.writeText(value.toString())
            true
        } catch (e: IOException) {
            Log.e(TAG, "Failed to write $SYSFS_NODE=$value (0x${value.toString(16)})", e)
            false
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied writing $SYSFS_NODE", e)
            false
        }
    }
}
