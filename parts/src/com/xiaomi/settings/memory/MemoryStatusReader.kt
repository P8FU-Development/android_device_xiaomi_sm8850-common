/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.memory

import java.io.File
import java.io.IOException

internal object MemoryStatusReader {
    data class Zram(
        val originalBytes: Long,
        val compressedBytes: Long,
        val ramBytes: Long,
    )

    data class Snapshot(
        val totalRamBytes: Long?,
        val availableRamBytes: Long?,
        val totalSwapBytes: Long?,
        val usedSwapBytes: Long?,
        val zram: Zram?,
        val algorithm: String?,
    )

    private val memLine = Regex("""^(MemTotal|MemAvailable|SwapTotal|SwapFree):\s+(\d+)\s+kB$""")
    private val whitespace = Regex("""\s+""")
    private val selectedAlgorithm = Regex("""\[([^\s\[\]]+)\]""")

    fun read(
        meminfo: File = File("/proc/meminfo"),
        zram: File = File("/sys/devices/virtual/block/zram0"),
    ): Snapshot {
        val memory = readText(meminfo).orEmpty().lineSequence().mapNotNull { line ->
            val match = memLine.matchEntire(line.trimEnd()) ?: return@mapNotNull null
            val kb = match.groupValues[2].toLongOrNull()
                ?.takeIf { it <= Long.MAX_VALUE / 1024 } ?: return@mapNotNull null
            match.groupValues[1] to kb * 1024
        }.toMap()
        val swap = memory["SwapTotal"]
        val freeSwap = memory["SwapFree"]
        val zramStats = readText(zram.resolve("mm_stat"))?.split(whitespace, limit = 4)
        val stats = zramStats?.take(3)?.map { it.toLongOrNull()?.takeIf { bytes -> bytes >= 0 } }
        val zramSnapshot = if (stats != null && stats.size == 3) {
            val (original, compressed, used) = stats
            if (original != null && compressed != null && used != null) {
                Zram(original, compressed, used)
            } else null
        } else null
        return Snapshot(
            totalRamBytes = memory["MemTotal"]?.takeIf { it > 0 },
            availableRamBytes = memory["MemAvailable"],
            totalSwapBytes = swap,
            usedSwapBytes = if (swap != null && freeSwap != null && freeSwap <= swap) swap - freeSwap else null,
            zram = zramSnapshot,
            algorithm = readText(zram.resolve("comp_algorithm"))
                ?.let { selectedAlgorithm.find(it)?.groupValues?.get(1) },
        )
    }

    private fun readText(file: File): String? = try {
        file.readText().trim()
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
