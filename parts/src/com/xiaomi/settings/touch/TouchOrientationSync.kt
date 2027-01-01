/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.Surface

internal object TouchOrientationSync {
    const val KEY = "touch_sync_panel_orientation"
    private const val TOUCH_ID = 0
    private const val MODE_PANEL_ORIENTATION = 8
    private const val STANDARD = 0

    fun isSupportedDevice(): Boolean = Build.DEVICE == "myron"

    fun isEnabled(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, KEY, 0) == 1

    fun setEnabled(context: Context, enabled: Boolean): Boolean =
        Settings.Global.putInt(context.contentResolver, KEY, if (enabled) 1 else 0)

    fun isAvailable(): Boolean = isSupportedDevice() && readMode() != null

    fun readMode(): Int? =
        TouchFeatureWrapper.getModeCurValue(TOUCH_ID, MODE_PANEL_ORIENTATION)?.takeIf { it in 0..3 }

    fun applyMode(desired: Int): Boolean {
        if (desired !in 0..3) return false
        val current = readMode() ?: return false
        if (current == desired) return true
        return TouchFeatureWrapper.setModeValue(TOUCH_ID, MODE_PANEL_ORIENTATION, desired) &&
            readMode() == desired
    }

    internal fun filterOrientation(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_90 -> 1
        Surface.ROTATION_270 -> 3
        // The FocalTech controller uses the same grip layout for both portrait rotations.
        else -> STANDARD
    }
}
