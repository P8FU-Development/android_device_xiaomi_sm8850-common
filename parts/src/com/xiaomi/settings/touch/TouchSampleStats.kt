/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import java.util.ArrayDeque
import kotlin.math.roundToInt

/** Estimates Android motion sample delivery, not the touchscreen hardware polling rate. */
internal class TouchSampleStats {
    private val times = ArrayDeque<Long>()
    private var totalIntervals = 0L
    private var totalDuration = 0L

    var current: Int? = null
        private set
    var average: Int? = null
        private set
    var peak: Int? = null
        private set

    fun beginGesture() {
        times.clear()
        current = null
    }

    fun reset() {
        beginGesture()
        totalIntervals = 0L
        totalDuration = 0L
        average = null
        peak = null
    }

    fun addSample(time: Long) {
        val previous = times.peekLast()
        if (previous != null) {
            val delta = time - previous
            if (delta <= 0L) return
            if (delta > MAX_GAP_NS) {
                beginGesture()
            } else {
                totalIntervals++
                totalDuration += delta
            }
        }
        times.addLast(time)
        while (time - times.first > WINDOW_NS) times.removeFirst()
    }

    fun update() {
        val duration = if (times.size > 1) times.last - times.first else 0L
        val windowRate = if (duration >= MIN_WINDOW_NS) rate(times.size - 1L, duration) else null
        current = windowRate
        if (windowRate != null) peak = maxOf(peak ?: windowRate, windowRate)
        average = if (totalDuration >= MIN_WINDOW_NS) rate(totalIntervals, totalDuration) else null
    }

    private fun rate(intervals: Long, duration: Long): Int =
        (intervals * 1_000_000_000.0 / duration).roundToInt()

    private companion object {
        const val WINDOW_NS = 1_000_000_000L
        const val MIN_WINDOW_NS = 200_000_000L
        const val MAX_GAP_NS = 200_000_000L
    }
}
