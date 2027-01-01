/*
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.kernel

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.system.Os
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R

class KernelInfoActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.kernel_info_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(SettingsLibR.id.content_frame, KernelInfoFragment())
                .commit()
        }
    }
}

class KernelInfoFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(context)

        val kernel = Os.uname()
        val sections = listOf(
            R.string.kernel_info_kernel to listOf(
                R.string.kernel_info_release to kernel.release,
                R.string.kernel_info_kernel_build to kernel.version,
                R.string.kernel_info_arch to kernel.machine,
            ),
            R.string.kernel_info_device to listOf(
                R.string.kernel_info_model to Build.MODEL,
                R.string.kernel_info_codename to Build.DEVICE,
                R.string.kernel_info_soc to Build.SOC_MODEL,
                R.string.kernel_info_android to Build.VERSION.RELEASE,
                R.string.kernel_info_android_build to Build.ID,
            ),
        )

        val report = buildString {
            for ((heading, entries) in sections) {
                val category = PreferenceCategory(context).apply {
                    setTitle(heading)
                    isIconSpaceReserved = false
                }
                preferenceScreen.addPreference(category)
                appendLine(getString(heading))
                for ((label, value) in entries) {
                    val reading = value.takeUnless { it.isNullOrBlank() || it == Build.UNKNOWN }
                        ?: getString(R.string.cpu_status_unavailable)
                    category.addPreference(Preference(context).apply {
                        setTitle(label)
                        summary = reading
                        isSelectable = false
                        isIconSpaceReserved = false
                    })
                    appendLine("${getString(label)}: $reading")
                }
                appendLine()
            }
        }.trimEnd()

        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        preferenceScreen.addPreference(Preference(context).apply {
            setTitle(R.string.kernel_info_copy)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.kernel_info_title), report))
                true
            }
        })
    }
}
