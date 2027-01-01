/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.gpu

import java.io.File
import java.io.IOException

internal object GpuStatusReader {
    private val whitespace = Regex("""\s+""")

    data class Snapshot(
        val model: String?,
        val clockMhz: Int?,
        val busyPercent: Int?,
        val temperatureMilliCelsius: Int?,
        val minClockMhz: Int?,
        val maxClockMhz: Int?,
        val availableClocksMhz: List<Int>,
    )

    fun read(root: File = File("/sys/kernel/gpu")): Snapshot {
        fun read(name: String): String? = try {
            root.resolve(name).readText().trim().ifEmpty { null }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }

        fun clock(name: String) = read(name)?.toIntOrNull()?.takeIf { it > 0 }

        return Snapshot(
            model = read("gpu_model"),
            clockMhz = clock("gpu_clock"),
            // KGSL reports a percentage with a trailing percent sign.
            busyPercent = read("gpu_busy")?.removeSuffix("%")?.trim()?.toIntOrNull()
                ?.takeIf { it in 0..100 },
            // KGSL also returns zero when no GPU thermal zone yields a sample.
            temperatureMilliCelsius = read("gpu_tmu")?.toIntOrNull()?.takeIf { it > 0 },
            minClockMhz = clock("gpu_min_clock"),
            maxClockMhz = clock("gpu_max_clock"),
            availableClocksMhz = read("gpu_freq_table")?.split(whitespace).orEmpty()
                .mapNotNull { it.toIntOrNull()?.takeIf { mhz -> mhz > 0 } }
                .distinct().sorted(),
        )
    }
}
