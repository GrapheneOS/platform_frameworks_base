/*
 * Copyright (C) 2026 GraphiumOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.dynamicisland.domain.model

/**
 * What comes first in the island, highest first. When several things happen at once the most
 * important one is in front; short events of the same importance show in the order they came.
 */
object IslandPriority {
    const val INCOMING_CALL = 110
    const val ONGOING_CALL = 100
    const val LOCKDOWN = 95
    const val CAMERA = 92
    const val MICROPHONE = 91
    const val SCREEN_RECORDING = 90
    const val VOICE_RECORDING = 90
    const val SCREEN_SHARING = 89
    const val LOCATION = 88
    const val ALERT = 86
    const val FIREWALL = 85
    const val ALARM_OR_TIMER = 80
    const val USB_DATA = 75
    const val CODE = 70
    const val EVENT = 60
    const val LOW_BATTERY = 55
    const val MEDIA = 50
    const val WORKOUT = 45
    const val UPDATE = 42
    const val NAVIGATION = 40
    const val DOWNLOAD = 35
    const val CHARGING = 30
    const val CONNECTION = 25
    const val HOTSPOT = 20
    const val STATUS = 15
}
