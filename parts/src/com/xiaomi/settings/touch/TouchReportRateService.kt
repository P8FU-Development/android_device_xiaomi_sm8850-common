/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Surface

class TouchReportRateService : Service() {

    enum class Mode { STANDARD, HIGH, MIXED, UNAVAILABLE }

    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var settingObserver: ContentObserver
    private lateinit var displayManager: DisplayManager
    private lateinit var powerManager: PowerManager

    private var retryCount = 0
    private var orientationRetries = 0
    private var requestedRotation: Int? = null
    private var listeningForRotation = false
    private val orientationState by lazy {
        createDeviceProtectedStorageContext()
            .getSharedPreferences("touch_orientation_state", Context.MODE_PRIVATE)
    }

    private val syncOrientation = object : Runnable {
        override fun run() {
            if (!powerManager.isInteractive) return
            val enabled = TouchOrientationSync.isEnabled(this@TouchReportRateService)
            val rotation = if (enabled) {
                displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return
            } else {
                if (!orientationState.contains(ORIGINAL_ORIENTATION)) return
                Surface.ROTATION_0
            }
            if (requestedRotation != rotation) {
                requestedRotation = rotation
                orientationRetries = 0
            }
            if (enabled && !orientationState.contains(ORIGINAL_ORIENTATION)) {
                val original = TouchOrientationSync.readMode()
                if (original == null) {
                    retryOrientation()
                    return
                }
                orientationState.edit().putInt(ORIGINAL_ORIENTATION, original).apply()
            }
            val desired = if (enabled) {
                TouchOrientationSync.filterOrientation(rotation)
            } else {
                orientationState.getInt(ORIGINAL_ORIENTATION, 0)
            }
            if (TouchOrientationSync.applyMode(desired)) {
                if (!enabled) orientationState.edit().remove(ORIGINAL_ORIENTATION).apply()
            } else {
                retryOrientation()
            }
        }
    }

    private fun retryOrientation() {
        if (orientationRetries++ < MAX_RETRIES) {
            handler.postDelayed(syncOrientation, RETRY_DELAY_MS)
        } else {
            Log.w(TAG, "Could not confirm touch orientation in the HAL")
        }
    }

    private val orientationListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            val rotation = displayManager.getDisplay(displayId)?.rotation ?: return
            if (rotation != requestedRotation && powerManager.isInteractive &&
                !handler.hasCallbacks(syncOrientation)
            ) {
                handler.post(syncOrientation)
            }
        }
    }

    private val applyRunnable = object : Runnable {
        override fun run() {
            if (applyReportRate(this@TouchReportRateService)) {
                retryCount = 0
            } else if (retryCount < MAX_RETRIES) {
                retryCount++
                handler.postDelayed(this, RETRY_DELAY_MS)
            }
        }
    }

    private val stateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (DEBUG) Log.d(TAG, "onReceive: ${intent.action}")
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON,
                    Intent.ACTION_USER_SWITCHED -> {
                        retryCount = 0
                        handler.removeCallbacks(applyRunnable)
                        applyRunnable.run()
                        updateOrientationTracking()
                    }
                }
            }
        }

    override fun onCreate() {
        super.onCreate()
        if (DEBUG) Log.d(TAG, "onCreate")
        handlerThread = HandlerThread(TAG).apply { start() }
        handler = Handler(handlerThread.looper)
        displayManager = getSystemService(DisplayManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        settingObserver =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                    if (uri == Settings.Global.getUriFor(TouchOrientationSync.KEY)) {
                        updateOrientationTracking()
                    } else {
                        onChange(selfChange)
                    }
                }

                override fun onChange(selfChange: Boolean) {
                    if (DEBUG) Log.d(TAG, "SettingObserver: onChange")
                    retryCount = 0
                    handler.removeCallbacks(applyRunnable)
                    handler.post(applyRunnable)
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(SETTING_KEY),
            false,
            settingObserver,
            UserHandle.USER_CURRENT,
        )
        if (TouchOrientationSync.isSupportedDevice()) {
            contentResolver.registerContentObserver(
                Settings.Global.getUriFor(TouchOrientationSync.KEY), false, settingObserver,
            )
        }
        registerReceiver(
            stateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_SWITCHED)
            },
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (DEBUG) Log.d(TAG, "onStartCommand")
        handler.post {
            retryCount = 0
            handler.removeCallbacks(applyRunnable)
            applyRunnable.run()
            updateOrientationTracking()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (DEBUG) Log.d(TAG, "onDestroy")
        handler.removeCallbacks(applyRunnable)
        contentResolver.unregisterContentObserver(settingObserver)
        unregisterReceiver(stateReceiver)
        handler.post {
            handler.removeCallbacks(syncOrientation)
            if (listeningForRotation) displayManager.unregisterDisplayListener(orientationListener)
            listeningForRotation = false
        }
        handlerThread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateOrientationTracking() {
        if (!TouchOrientationSync.isSupportedDevice()) return
        val enabled = TouchOrientationSync.isEnabled(this)
        if (enabled != listeningForRotation) {
            if (enabled) {
                displayManager.registerDisplayListener(orientationListener, handler)
            } else {
                displayManager.unregisterDisplayListener(orientationListener)
            }
            listeningForRotation = enabled
        }
        requestedRotation = null
        orientationRetries = 0
        handler.removeCallbacks(syncOrientation)
        handler.post(syncOrientation)
    }

    companion object {
        private const val TAG = "TouchReportRateService"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)

        const val SETTING_KEY = "touch_high_sampling_rate"
        private const val DEFAULT_VALUE = 0
        private const val TOUCH_ID = 0

        private const val MODE_GAME_MODE = 0
        private const val MODE_ACTIVE_MODE = 202
        private const val RETRY_DELAY_MS = 500L
        private const val MAX_RETRIES = 10
        private const val ORIGINAL_ORIENTATION = "original"

        fun isReportRateWritable(): Boolean = TouchFeatureWrapper.isServiceAvailable()

        fun readMode(): Mode {
            val game = TouchFeatureWrapper.getModeCurValue(TOUCH_ID, MODE_GAME_MODE)
            val active = TouchFeatureWrapper.getModeCurValue(TOUCH_ID, MODE_ACTIVE_MODE)
            return when {
                (game != 0 && game != 1) || (active != 0 && active != 1) -> Mode.UNAVAILABLE
                game != active -> Mode.MIXED
                game == 1 -> Mode.HIGH
                else -> Mode.STANDARD
            }
        }

        fun isHighRateSelected(context: Context): Boolean =
            Settings.System.getIntForUser(
                context.contentResolver,
                SETTING_KEY,
                DEFAULT_VALUE,
                UserHandle.USER_CURRENT,
            ) == 1

        fun setHighRateSelected(context: Context, high: Boolean): Boolean =
            Settings.System.putIntForUser(
                context.contentResolver,
                SETTING_KEY,
                if (high) 1 else 0,
                UserHandle.USER_CURRENT,
            )

        private fun applyReportRate(context: Context): Boolean {
            val highRate = isHighRateSelected(context)
            if (DEBUG) Log.d(TAG, "applyReportRate: highRate=$highRate")

            return if (highRate) {
                TouchFeatureWrapper.setModeValue(TOUCH_ID, MODE_GAME_MODE, 1) &&
                    TouchFeatureWrapper.setModeValue(TOUCH_ID, MODE_ACTIVE_MODE, 1)
            } else {
                TouchFeatureWrapper.setModeValue(TOUCH_ID, MODE_ACTIVE_MODE, 0) &&
                    TouchFeatureWrapper.setModeValue(TOUCH_ID, MODE_GAME_MODE, 0)
            }
        }

        fun startService(context: Context) {
            context.startServiceAsUser(
                Intent(context, TouchReportRateService::class.java),
                UserHandle.SYSTEM,
            )
        }
    }
}
