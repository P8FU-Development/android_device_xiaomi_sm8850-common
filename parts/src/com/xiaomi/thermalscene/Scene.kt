/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.thermalscene

import com.xiaomi.settings.R

enum class Scene(val config: Int, val label: Int) {
    NORMAL(0, R.string.scene_normal),
    PHONE(5, R.string.scene_phone),
    NAVIGATION(10, R.string.scene_navigation),
    VIDEO(11, R.string.scene_video),
    VIDEOCHAT(14, R.string.scene_videochat),
    CAMERA(15, R.string.scene_camera),
    MGAME(19, R.string.scene_game),
    CHARGE(27, R.string.scene_charge),
}

internal fun sceneLabel(scene: String?): Int =
    Scene.entries.firstOrNull { it.name == scene }?.label ?: R.string.scene_unknown
