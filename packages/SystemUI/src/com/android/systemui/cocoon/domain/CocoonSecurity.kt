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

package com.android.systemui.cocoon.domain

import android.app.ActivityManager
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import com.android.systemui.cocoon.CocoonLockscreenState
import com.android.systemui.cocoon.events.model.CocoonEvent
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.qs.tiles.LockdownModeState
import com.android.systemui.res.R
import com.android.systemui.statusbar.NotificationLockscreenUserManager
import com.android.systemui.statusbar.notification.collection.notifcollection.CommonNotifCollection
import com.android.systemui.statusbar.policy.KeyguardStateController
import javax.inject.Inject

/** Decides what of an event may be shown on the lock screen. */
@SysUISingleton
class CocoonSecurity
@Inject
constructor(
    @Application private val context: Context,
    private val state: CocoonLockscreenState,
    private val keyguardStateController: KeyguardStateController,
    private val lockscreenUserManager: NotificationLockscreenUserManager,
    private val notifCollection: CommonNotifCollection,
) {
    val isLocked: Boolean
        get() =
            keyguardStateController.isMethodSecure && !keyguardStateController.canDismissLockScreen()

    /** The event as it may be shown, or null if it must not be. */
    fun filter(event: CocoonEvent): CocoonEvent? {
        val currentUser = ActivityManager.getCurrentUser()
        if (LockdownModeState.isActive(context, currentUser)) return null

        val owner = event.owner
        val packageName = owner?.packageName ?: (event as? CocoonEvent.Media)?.packageName
        val userId = owner?.userId?.takeIf { it >= 0 } ?: currentUser
        if (!lockscreenUserManager.isCurrentProfile(userId)) return null
        if (!packageName.isNullOrEmpty() && isHiddenApp(packageName, userId)) return null

        if (isLocked && event is CocoonEvent.Clipboard) return null

        val sbn = sbnOf(event) ?: return event
        // A login code is never shown, whatever the settings.
        val hasCode =
            notifCollection.getEntry(sbn.key)?.ranking?.hasSensitiveContent() == true
        if (!isLocked) return event

        val mode = state.options.value.content
        var redact = hasCode || mode == CocoonLockscreenState.CONTENT_NAMES
        if (mode == CocoonLockscreenState.CONTENT_FOLLOW_PHONE) {
            if (!lockscreenUserManager.userAllowsNotificationsInPublic(userId)) return null
            val visibility = sbn.notification.visibility
            if (visibility == Notification.VISIBILITY_SECRET) return null
            redact =
                redact ||
                    (visibility == Notification.VISIBILITY_PRIVATE &&
                        !lockscreenUserManager.userAllowsPrivateNotificationsInPublic(userId))
        }
        return if (redact) redacted(event) else event
    }

    /**
     * Apps the user hid are invisible to every app's package lookups, SystemUI's included. The list
     * itself is a protected setting that SystemUI may not read.
     *
     * App lock needs nothing here: the system strips what a locked app's notifications say before
     * SystemUI receives them.
     */
    private fun isHiddenApp(packageName: String, userId: Int): Boolean =
        try {
            context.packageManager.getApplicationInfoAsUser(packageName, 0, userId)
            false
        } catch (e: PackageManager.NameNotFoundException) {
            true
        }

    private fun sbnOf(event: CocoonEvent): StatusBarNotification? =
        when (event) {
            is CocoonEvent.Notification -> event.sbn
            is CocoonEvent.PromotedOngoing -> event.sbn
            is CocoonEvent.Call -> event.sbn
            else -> null
        }

    /** Keeps which app it is, and drops what it says. */
    private fun redacted(event: CocoonEvent): CocoonEvent {
        val hidden = context.getString(R.string.cocoon_sensitive_content)
        return when (event) {
            is CocoonEvent.Notification ->
                event.copy(
                    title = event.appName,
                    text = hidden,
                    actions = emptyList(),
                    replyAction = null,
                    conversationTitle = null,
                    senderIcon = null,
                    senderName = null,
                    notificationImage = null,
                    isRedacted = true,
                )
            is CocoonEvent.PromotedOngoing ->
                event.copy(title = event.appName, text = hidden, shortText = "")
            // The buttons of a call stay, so that it can still be answered.
            is CocoonEvent.Call -> event.copy(callerName = null, number = null, callerPhoto = null)
            else -> event
        }
    }}
