/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.dynamicisland.data.source

import android.content.Context
import android.os.SystemClock
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.privacy.PrivacyItem
import com.android.systemui.privacy.PrivacyItemController
import com.android.systemui.privacy.PrivacyType
import com.android.systemui.res.R
import com.android.systemui.screenrecord.data.model.ScreenRecordModel
import com.android.systemui.screenrecord.data.repository.ScreenRecordRepository
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Camera, microphone and location use, screen sharing and screen recording (sensors are not shown): one entry
 * per kind, with its icon and the apps that use it. While the island shows these, the status bar
 * shows no privacy chip or dot beside the battery (see IslandPrivacyRouting), and the pill keeps a
 * privacy dot while something else is in front.
 */
@SysUISingleton
class PrivacyIslandSource
@Inject
constructor(
    private val context: Context,
    private val privacyItemController: PrivacyItemController,
    screenRecordRepository: ScreenRecordRepository,
    notificationIslandSource: NotificationIslandSource,
    private val activityStarter: ActivityStarter,
) : IslandSource {

    private val privacyItems: Flow<List<PrivacyItem>> = callbackFlow {
        val callback =
            object : PrivacyItemController.Callback {
                override fun onPrivacyItemsChanged(privacyItems: List<PrivacyItem>) {
                    trySend(privacyItems)
                }
            }
        privacyItemController.addCallback(callback)
        awaitClose { privacyItemController.removeCallback(callback) }
    }

    // When the current recording was first seen, for its timer
    private var recordingSince: Long? = null

    // Whether the recorder's own card, which has the buttons, stands for its current recording
    private var isRecorderCovered = false

    private val hasRecorderCard: Flow<Boolean> =
        notificationIslandSource.content
            .map { contents ->
                contents.any {
                    it.source == IslandSourceType.PRIVACY_RECORDING && RECORDER_KEY in it.key
                }
            }
            .distinctUntilChanged()

    override val content: Flow<List<IslandContent>> =
        combine(
            privacyItems.onStart { emit(emptyList()) },
            screenRecordRepository.screenRecordState.onStart { emit(ScreenRecordModel.DoingNothing) },
            hasRecorderCard,
        ) { items, recording, hasCard ->
            // The recorder's microphone and screen use would hide its card, and lingers for some
            // seconds after it stops. Without a card, such as with its notifications off, the use
            // shows as for any app
            val isRecorderUse = { item: PrivacyItem ->
                item.application.packageName == RECORDER_PACKAGE &&
                    (item.privacyType == PrivacyType.TYPE_MICROPHONE ||
                        item.privacyType == PrivacyType.TYPE_MEDIA_PROJECTION)
            }
            if (hasCard) {
                isRecorderCovered = true
            } else if (items.none(isRecorderUse)) {
                isRecorderCovered = false
            }
            val contents = mutableListOf<IslandContent>()
            // One entry per kind of use, with its icon, and the apps that use it
            items
                .filterNot { it.paused }
                .filterNot { isRecorderCovered && isRecorderUse(it) }
                // Sensors use is not shown in the island
                .filterNot { it.privacyType == PrivacyType.TYPE_SENSORS }
                .groupBy { it.privacyType }
                .forEach { (type, used) ->
                    val apps = used.map { it.application.packageName }.distinct()
                    contents +=
                        IslandContent(
                            key = "privacy-$type",
                            source = IslandSourceType.PRIVACY_RECORDING,
                            priority = type.islandPriority(),
                            title = context.getString(type.islandTitle()),
                            subtitle = apps.joinToString(", ") { context.appLabel(it) },
                            shortLabel =
                                if (apps.size == 1) context.appLabel(apps.first()).toString()
                                else "${apps.size}",
                            // the kind of use, and the app (the first one when there are several)
                            icon = type.getIcon(context),
                            badge = context.appIcon(apps.first()),
                            iconIsMonochrome = true,
                            accentColor = COLOR_PRIVACY_GREEN,
                            animation = IslandAnimation.RecordingDot,
                            onTap = { openPrivacyDashboard() },
                        )
                }
            when (recording) {
                is ScreenRecordModel.Recording -> {
                    val since = recordingSince ?: SystemClock.elapsedRealtime().also { recordingSince = it }
                    contents +=
                        IslandContent(
                            key = "screen-record",
                            source = IslandSourceType.PRIVACY_RECORDING,
                            priority = IslandPriority.SCREEN_RECORDING,
                            title = context.getString(R.string.dynamic_island_screen_recording),
                            icon = context.getDrawable(android.R.drawable.ic_menu_camera),
                            accentColor = COLOR_RECORDING_RED,
                            animation = IslandAnimation.RecordingDot,
                            chronometerBase = since,
                        )
                }
                is ScreenRecordModel.Starting -> {
                    recordingSince = null
                    contents +=
                        IslandContent(
                            key = "screen-record",
                            source = IslandSourceType.PRIVACY_RECORDING,
                            priority = IslandPriority.SCREEN_RECORDING,
                            title = context.getString(R.string.dynamic_island_screen_recording),
                            subtitle =
                                context.getString(
                                    R.string.dynamic_island_screen_recording_starting,
                                    recording.countdownSeconds.toInt(),
                                ),
                            icon = context.getDrawable(android.R.drawable.ic_menu_camera),
                        )
                }
                is ScreenRecordModel.DoingNothing -> recordingSince = null
            }
            contents
        }

    private fun PrivacyType.islandTitle(): Int =
        when (this) {
            PrivacyType.TYPE_CAMERA -> R.string.dynamic_island_camera_in_use
            PrivacyType.TYPE_MICROPHONE -> R.string.dynamic_island_microphone_in_use
            PrivacyType.TYPE_LOCATION -> R.string.dynamic_island_location_in_use
            PrivacyType.TYPE_MEDIA_PROJECTION -> R.string.dynamic_island_screen_sharing
            // not shown (filtered out above)
            PrivacyType.TYPE_SENSORS -> R.string.privacy_type_sensors
        }

    // Camera and microphone first: they matter most
    private fun PrivacyType.islandPriority(): Int =
        when (this) {
            PrivacyType.TYPE_CAMERA -> IslandPriority.CAMERA
            PrivacyType.TYPE_MICROPHONE -> IslandPriority.MICROPHONE
            PrivacyType.TYPE_MEDIA_PROJECTION -> IslandPriority.SCREEN_SHARING
            PrivacyType.TYPE_LOCATION -> IslandPriority.LOCATION
            PrivacyType.TYPE_SENSORS -> IslandPriority.STATUS
        }

    /** The privacy dashboard lists which app used what, and when. */
    private fun openPrivacyDashboard() {
        activityStarter.postStartActivityDismissingKeyguard(
            android.content.Intent(android.content.Intent.ACTION_REVIEW_PERMISSION_USAGE)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            0,
        )
    }

    private companion object {
        const val RECORDER_PACKAGE = "com.graphium.recorder"
        // The package as it appears in a notification key
        const val RECORDER_KEY = "|$RECORDER_PACKAGE|"
        const val COLOR_PRIVACY_GREEN = 0xFF3DDC84.toInt()
        const val COLOR_RECORDING_RED = 0xFFFF3B30.toInt()
    }
}
