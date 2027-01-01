/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import com.google.android.material.color.MaterialColors
import com.xiaomi.settings.R
import java.util.ArrayDeque
import kotlin.math.roundToInt

class TouchTestDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val stats = TextView(context)
        val pad = TestPad(context) { peak, rate ->
            stats.text = context.getString(
                R.string.touch_test_stats,
                peak,
                rate?.let { context.getString(R.string.touch_test_events_per_sec, it) }
                    ?: context.getString(R.string.touch_test_no_samples),
            )
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), 0, context.dp(24), 0)
            addView(TextView(context).apply {
                setText(R.string.touch_test_instructions)
                setPadding(0, context.dp(8), 0, context.dp(12))
            })
            val metrics = resources.displayMetrics
            addView(pad, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                minOf(context.dp(224), metrics.heightPixels / 3),
            ))
            stats.setPadding(0, context.dp(12), 0, context.dp(4))
            addView(stats)
        }
        pad.reset()
        return AlertDialog.Builder(context)
            .setTitle(R.string.touch_test_title)
            .setView(ScrollView(context).apply { addView(content) })
            .setNeutralButton(R.string.touch_test_clear, null)
            .setPositiveButton(android.R.string.ok, null)
            .create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { pad.reset() }
                }
            }
    }

    private class TestPad(context: Context, private val report: (Int, Int?) -> Unit) : View(context) {
        private val points = mutableListOf<PointF>()
        private val times = ArrayDeque<Long>()
        private val accent = MaterialColors.getColor(this, android.R.attr.colorAccent, Color.CYAN)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2).toFloat()
        }
        private var peak = 0
        private var rate: Int? = null
        private var lastReport = 0L

        init {
            contentDescription = context.getString(R.string.touch_test_area)
            background = GradientDrawable().apply {
                cornerRadius = context.dp(16).toFloat()
                setStroke(context.dp(1), accent)
            }
        }

        fun reset() {
            points.clear()
            times.clear()
            peak = 0
            rate = null
            lastReport = 0
            report(peak, rate)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            for (point in points) {
                canvas.drawCircle(point.x, point.y, context.dp(18).toFloat(), paint)
                canvas.drawCircle(point.x, point.y, context.dp(3).toFloat(), paint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                parent.requestDisallowInterceptTouchEvent(true)
                times.clear()
                rate = null
            }
            if (action == MotionEvent.ACTION_MOVE) {
                // Android can deliver several samples in one MotionEvent.
                for (index in 0 until event.historySize) {
                    addSample(event.getHistoricalEventTimeNanos(index))
                }
                addSample(event.eventTimeNanos)
                val interval = if (times.size >= 2) times.last - times.first else 0L
                if (interval >= 200_000_000L) {
                    rate = ((times.size - 1) * 1_000_000_000.0 / interval).roundToInt()
                }
            }
            points.clear()
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
                for (index in 0 until event.pointerCount) {
                    if (action == MotionEvent.ACTION_POINTER_UP && index == event.actionIndex) {
                        continue
                    }
                    val x = event.getX(index)
                    val y = event.getY(index)
                    points.add(PointF(x, y))
                }
                peak = maxOf(peak, points.size)
            } else {
                parent.requestDisallowInterceptTouchEvent(false)
            }
            val now = SystemClock.uptimeMillis()
            if (action != MotionEvent.ACTION_MOVE || now - lastReport >= 200L) {
                report(peak, rate)
                lastReport = now
            }
            invalidate()
            return true
        }

        private fun addSample(time: Long) {
            if (times.isNotEmpty() && time <= times.last) return
            times.addLast(time)
            while (time - times.first > 1_000_000_000L) times.removeFirst()
        }
    }
}

private fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
