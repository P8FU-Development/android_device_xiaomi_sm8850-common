/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.battery

import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.IOException

object ChargingThermalUtils {
    private const val TAG = "ChargingThermalUtils"
    const val SETTING_KEY = "charging_temp_cutoff"
    private val SYSFS_NODE = File("/sys/class/xm_power/charger/charger_thermal/charge_temp_cutoff")

    fun isSupported(): Boolean = SYSFS_NODE.exists() && SYSFS_NODE.canWrite()

    fun getCutoff(context: Context): Int {
        return Settings.System.getIntForUser(
            context.contentResolver,
            SETTING_KEY,
            0,
            UserHandle.USER_CURRENT,
        )
    }

    fun setCutoff(context: Context, tempC: Int): Boolean {
        val previous = try {
            SYSFS_NODE.readText().trim().toInt()
        } catch (e: IOException) {
            Log.e(TAG, "Failed to read $SYSFS_NODE", e)
            return false
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied reading $SYSFS_NODE", e)
            return false
        } catch (e: NumberFormatException) {
            Log.e(TAG, "Invalid value in $SYSFS_NODE", e)
            return false
        }
        if (!writeNode(tempC)) return false
        val saved = try {
            Settings.System.putIntForUser(
                context.contentResolver,
                SETTING_KEY,
                tempC,
                UserHandle.USER_CURRENT,
            )
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to save charging cutoff temperature", e)
            false
        }
        if (!saved) {
            Log.e(TAG, "Failed to save charging cutoff temperature; restoring $previous C")
            if (!writeNode(previous)) {
                Log.e(TAG, "Failed to restore charging cutoff temperature")
            }
        }
        return saved
    }

    fun restore(context: Context) {
        if (!SYSFS_NODE.exists()) return
        val saved = getCutoff(context)
        if (saved > 0) {
            Log.i(TAG, "Restoring charging cutoff temperature: $saved C")
            writeNode(saved)
        }
    }

    private fun writeNode(tempC: Int): Boolean {
        return try {
            SYSFS_NODE.writeText(tempC.toString())
            true
        } catch (e: IOException) {
            Log.e(TAG, "Failed to write $SYSFS_NODE=$tempC", e)
            false
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied writing $SYSFS_NODE", e)
            false
        }
    }
}
