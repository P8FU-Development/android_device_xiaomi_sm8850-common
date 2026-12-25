/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.visdisplay

import com.xiaomi.settings.R

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView

/** Preference base with rounded cards for D2 controls and tuning options. */
abstract class VisDisplayPreferenceFragment : PreferenceFragmentCompat() {
    override fun onCreateAdapter(screen: PreferenceScreen): RecyclerView.Adapter<*> =
        object : PreferenceGroupAdapter(screen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val view = holder.itemView
                val padding = view.resources.getDimensionPixelSize(R.dimen.visdisplay_content_padding)
                view.setPaddingRelative(padding, view.paddingTop, padding, view.paddingBottom)

                val layoutParams = view.layoutParams as? RecyclerView.LayoutParams
                val horizontalMargin = view.resources.getDimensionPixelSize(R.dimen.visdisplay_card_margin_horizontal)
                val verticalMargin = view.resources.getDimensionPixelSize(
                    if (getItem(position) is PreferenceCategory) {
                        R.dimen.visdisplay_category_margin_vertical
                    } else {
                        R.dimen.visdisplay_card_margin_vertical
                    },
                )
                layoutParams?.let {
                    it.marginStart = horizontalMargin
                    it.marginEnd = horizontalMargin
                    it.topMargin = verticalMargin
                    it.bottomMargin = verticalMargin
                    view.layoutParams = it
                }

                if (getItem(position) is PreferenceCategory) {
                    view.background = null
                    return
                }

                val surface = resolveColor(android.R.attr.colorBackgroundFloating)
                val cardDrawable = GradientDrawable().apply {
                    this.shape = GradientDrawable.RECTANGLE
                    cornerRadius = view.resources.getDimension(R.dimen.visdisplay_card_corner_radius)
                    setColor(surface)
                }
                holder.itemView.background = if (getItem(position)?.isSelectable == true) {
                    RippleDrawable(
                        ColorStateList.valueOf(resolveColor(android.R.attr.colorControlHighlight)),
                        cardDrawable,
                        null,
                    )
                } else {
                    cardDrawable
                }
            }
        }

    private fun resolveColor(attribute: Int): Int {
        val value = TypedValue()
        return if (requireContext().theme.resolveAttribute(attribute, value, true)) {
            if (value.resourceId != 0) requireContext().getColor(value.resourceId) else value.data
        } else {
            requireContext().getColor(android.R.color.darker_gray)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setDivider(null)
        removeEmptyIconSpace(preferenceScreen)
    }

    private fun removeEmptyIconSpace(group: PreferenceGroup) {
        for (index in 0 until group.preferenceCount) {
            val preference = group.getPreference(index)
            if (preference.icon == null) {
                preference.isIconSpaceReserved = false
            }
            if (preference is PreferenceGroup) removeEmptyIconSpace(preference)
        }
    }
}
