/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.touch

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as SettingsLibR
import com.xiaomi.settings.R

class TouchSettingsActivity : CollapsingToolbarBaseActivity() {

    companion object {
        private const val TAG = "TouchSettingsActivity"
        private const val RESET_ID = 1
    }

    private var resetAvailable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.touch_title)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(SettingsLibR.id.content_frame, TouchSettingsFragment(), TAG)
                .commit()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, RESET_ID, Menu.NONE, R.string.touch_reset_title).apply {
            setIcon(R.drawable.ic_touch_reset)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            isEnabled = resetAvailable
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == RESET_ID) {
            (supportFragmentManager.findFragmentByTag(TAG) as? TouchSettingsFragment)
                ?.restoreStandardMode()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    fun setResetAvailable(available: Boolean) {
        if (resetAvailable != available) {
            resetAvailable = available
            invalidateOptionsMenu()
        }
    }
}
