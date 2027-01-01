/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.cpu

import java.io.File
import java.io.IOException

internal object CpuStatusReader {
    private val separator = Regex("""\s*,\s*|\s+""")
    private val policyName = Regex("""policy\d+""")
    private const val MAX_CPU_ID = 4095

    data class Group(
        val cpus: Set<Int>,
        val hardwareMaxKhz: Long?,
        val driver: String?,
        val governor: String?,
        val scalingMinKhz: Long?,
        val scalingMaxKhz: Long?,
    )
    data class Snapshot(val present: Set<Int>?, val online: Set<Int>?, val groups: List<Group>)

    // Kernel CPU masks use ranges and commas; cpufreq's related_cpus uses spaces.
    internal fun parseCpuList(value: String): Set<Int>? {
        val cpus = sortedSetOf<Int>()
        for (token in value.trim().split(separator)) {
            val first = token.substringBefore('-').toIntOrNull() ?: return null
            val last = token.substringAfter('-', token).toIntOrNull() ?: return null
            if (first !in 0..MAX_CPU_ID || last !in first..MAX_CPU_ID) return null
            cpus.addAll(first..last)
        }
        return cpus
    }

    fun read(root: File = File("/sys/devices/system/cpu")): Snapshot {
        val present = readMask(root.resolve("present"))
        val online = readMask(root.resolve("online"))
        val groups = listFiles(root.resolve("cpufreq")).mapNotNull { policy ->
            if (!policyName.matches(policy.name)) return@mapNotNull null
            val cpus = readMask(policy.resolve("related_cpus")) ?: return@mapNotNull null
            Group(
                cpus = cpus,
                hardwareMaxKhz = readFrequency(policy.resolve("cpuinfo_max_freq")),
                driver = readText(policy.resolve("scaling_driver")),
                governor = readText(policy.resolve("scaling_governor")),
                scalingMinKhz = readFrequency(policy.resolve("scaling_min_freq")),
                scalingMaxKhz = readFrequency(policy.resolve("scaling_max_freq")),
            )
        }.sortedBy { it.cpus.first() }
        return Snapshot(present, online, groups)
    }

    private fun readMask(file: File) = readText(file)?.let(::parseCpuList)

    private fun readFrequency(file: File) = readText(file)?.toLongOrNull()?.takeIf { it > 0 }

    private fun listFiles(dir: File): Array<out File> = try {
        dir.listFiles().orEmpty()
    } catch (_: SecurityException) {
        emptyArray()
    }

    private fun readText(file: File): String? = try {
        file.readText().trim().ifEmpty { null }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
