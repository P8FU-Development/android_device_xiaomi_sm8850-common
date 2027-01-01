/*
 * SPDX-FileCopyrightText: 2023 Paranoid Android
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.preference.Preference
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class ClearSpeakerActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.clear_speaker_title)
        setVolumeControlStream(AudioManager.STREAM_MUSIC)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, ClearSpeakerFragment())
                .commit()
        }
    }
}

class ClearSpeakerFragment : SettingsBasePreferenceFragment() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var action: Preference
    private lateinit var audio: AudioManager
    private var track: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null
    private var focusGeneration = 0
    private var routeDeadline = 0L
    private var endTime = 0L

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val checkPlayback = Runnable { updatePlayback() }
    private val routingListener = AudioRouting.OnRoutingChangedListener { router ->
        if (router === track) updatePlayback()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_clear_speaker, rootKey)
        audio = requireContext().getSystemService(AudioManager::class.java)
        action = checkNotNull(findPreference("clear_speaker_action"))
        action.setOnPreferenceClickListener {
            if (track == null) startPlayback() else stopPlayback(R.string.clear_speaker_stopped)
            true
        }
    }

    override fun onStop() {
        if (track != null) stopPlayback(R.string.clear_speaker_stopped)
        super.onStop()
    }

    private fun startPlayback() {
        try {
            if (audio.mode != AudioManager.MODE_NORMAL) {
                stopPlayback(R.string.clear_speaker_audio_busy)
                return
            }
            if (!hasSpeakerRoute()) {
                stopPlayback(R.string.clear_speaker_wrong_output)
                return
            }
            if (audio.isStreamMute(AudioManager.STREAM_MUSIC) ||
                audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
            ) {
                stopPlayback(R.string.clear_speaker_muted)
                return
            }
            val generation = ++focusGeneration
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener({ change ->
                    if (change < 0 && generation == focusGeneration && track != null) {
                        stopPlayback(R.string.clear_speaker_stopped)
                    }
                }, handler)
                .build()
            if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                stopPlayback(R.string.clear_speaker_audio_busy)
                return
            }
            focusRequest = request

            val samples = cleaningPulse
            val player = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
                .build()
            track = player
            check(player.write(samples, 0, samples.size) == samples.size)
            // Bound playback even if the UI timer stalls; allow time for the muted route check.
            check(player.setLoopPoints(0, samples.size, CYCLE_SECONDS + 1) == AudioTrack.SUCCESS)
            check(player.setVolume(0f) == AudioTrack.SUCCESS)
            player.addOnRoutingChangedListener(routingListener, handler)
            routeDeadline = SystemClock.elapsedRealtime() + 1_500L
            endTime = 0L
            action.setTitle(R.string.clear_speaker_stop)
            action.setSummary(R.string.clear_speaker_preparing)
            player.play()
            updatePlayback()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not start speaker cleaning", e)
            stopPlayback(R.string.clear_speaker_error)
        }
    }

    private fun updatePlayback() {
        handler.removeCallbacks(checkPlayback)
        val player = track ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            val routedDevice = player.routedDevice
            when {
                audio.mode != AudioManager.MODE_NORMAL ->
                    stopPlayback(R.string.clear_speaker_audio_busy)
                !hasSpeakerRoute() ||
                    (routedDevice != null && routedDevice.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) ->
                    stopPlayback(R.string.clear_speaker_wrong_output)
                routedDevice == null -> {
                    if (endTime != 0L || now >= routeDeadline) {
                        stopPlayback(R.string.clear_speaker_wrong_output)
                    } else {
                        handler.postDelayed(checkPlayback, 100L)
                    }
                }
                else -> {
                    if (endTime == 0L) {
                        check(player.setVolume(1f) == AudioTrack.SUCCESS)
                        endTime = now + CYCLE_SECONDS * 1_000L
                    }
                    val remaining = endTime - now
                    if (remaining <= 0L) {
                        stopPlayback(R.string.clear_speaker_finished)
                    } else {
                        action.summary = getString(
                            R.string.clear_speaker_remaining, ((remaining + 999L) / 1_000L).toInt(),
                        )
                        handler.postDelayed(checkPlayback, minOf(remaining, 500L))
                    }
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not check speaker cleaning playback", e)
            stopPlayback(R.string.clear_speaker_error)
        }
    }

    private fun hasSpeakerRoute(): Boolean {
        val devices = audio.getAudioDevicesForAttributes(attributes)
        return devices.isNotEmpty() && devices.all { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    private fun stopPlayback(summary: Int) {
        handler.removeCallbacks(checkPlayback)
        focusGeneration++
        val player = track
        track = null
        if (player != null) {
            player.removeOnRoutingChangedListener(routingListener)
            player.release()
        }
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
        action.setTitle(R.string.clear_speaker_start)
        action.setSummary(summary)
    }

    companion object {
        private const val TAG = "ClearSpeaker"
        private const val CYCLE_SECONDS = 30
        private const val SAMPLE_RATE = 48_000
        private const val TONE_HZ = 165.0
        private val cleaningPulse by lazy {
            ShortArray(SAMPLE_RATE) { frame ->
                val time = frame.toDouble() / SAMPLE_RATE
                // Fade the start and end of each pulse to avoid clicks at the loop boundary.
                val envelope = (minOf(time, 0.8 - time) / 0.04).coerceIn(0.0, 1.0)
                (sin(2.0 * PI * TONE_HZ * time) * envelope * 0.7 * Short.MAX_VALUE)
                    .roundToInt().toShort()
            }
        }
    }
}
