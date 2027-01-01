/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import com.xiaomi.settings.R

class TouchReportRateTileService : TileService() {
    private var listening = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (listening) updateTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        if (!listening) {
            contentResolver.registerContentObserver(
                Settings.System.getUriFor(TouchReportRateService.SETTING_KEY),
                false,
                observer,
                UserHandle.USER_CURRENT,
            )
            listening = true
        }
        updateTile()
    }

    override fun onStopListening() {
        stopObserving()
        super.onStopListening()
    }

    override fun onDestroy() {
        stopObserving()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!isSupported()) {
            updateTile()
            return
        }
        val saved = try {
            val high = !TouchReportRateService.isHighRateSelected(this)
            TouchReportRateService.setHighRateSelected(this, high)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not save touch mode", e)
            false
        }
        if (saved) {
            try {
                TouchReportRateService.startService(this)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not request touch mode change", e)
                Toast.makeText(this, R.string.touch_apply_failed, Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, R.string.touch_save_failed, Toast.LENGTH_SHORT).show()
        }
        updateTile()
    }

    private fun isSupported(): Boolean = try {
        TouchReportRateService.isReportRateWritable()
    } catch (e: RuntimeException) {
        Log.w(TAG, "Could not check touch mode support", e)
        false
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        tile.state = when {
            !isSupported() -> Tile.STATE_UNAVAILABLE
            TouchReportRateService.isHighRateSelected(this) -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    private fun stopObserving() {
        if (!listening) return
        listening = false
        contentResolver.unregisterContentObserver(observer)
    }

    companion object {
        private const val TAG = "TouchReportRateTile"
    }
}
