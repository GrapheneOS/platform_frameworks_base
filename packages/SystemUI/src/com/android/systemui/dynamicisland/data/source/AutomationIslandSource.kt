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

package com.android.systemui.dynamicisland.data.source

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.ext.settings.ExtSettings
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.domain.IslandSource
import com.android.systemui.dynamicisland.domain.model.IslandAction
import com.android.systemui.dynamicisland.domain.model.IslandAnimation
import com.android.systemui.dynamicisland.domain.model.IslandContent
import com.android.systemui.dynamicisland.domain.model.IslandPriority
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.res.R
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Brief confirmation pill whenever a Graphium Automation rule runs in [AutomationManagerService].
 */
@SysUISingleton
class AutomationIslandSource
@Inject
constructor(
    private val context: Context,
    private val activityStarter: ActivityStarter,
    @Application private val scope: CoroutineScope,
) : IslandSource {

    private val current = MutableStateFlow<List<IslandContent>>(emptyList())
    override val content: Flow<List<IslandContent>> = current

    private var clearJob: Job? = null
    private var seq = 0

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != ACTION_AUTOMATION_EXECUTED) return
                if (!ExtSettings.DYNAMIC_ISLAND_AUTOMATION.get(context)) return

                val ruleName =
                    intent.getStringExtra(EXTRA_RULE_NAME)?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.dynamic_island_automation_default_title)
                val success = intent.getBooleanExtra(EXTRA_SUCCESS, true)
                val message = intent.getStringExtra(EXTRA_MESSAGE)?.takeIf { it.isNotBlank() }
                val subtitle =
                    when {
                        !success && message != null -> message
                        !success -> context.getString(R.string.dynamic_island_automation_partial)
                        else -> context.getString(R.string.dynamic_island_automation_ran)
                    }

                val item =
                    IslandContent(
                        key = "automation-${++seq}",
                        source = IslandSourceType.CONNECTIVITY,
                        priority = IslandPriority.EVENT,
                        transientMs = TRANSIENT_MS,
                        ignoreSourceSwitch = true,
                        title = ruleName,
                        subtitle = subtitle,
                        icon = context.getDrawable(R.drawable.ic_notifications_automatic),
                        accentColor = if (success) COLOR_SUCCESS else COLOR_WARN,
                        animation = IslandAnimation.CheckBurst,
                        onTap = { openAutomationApp() },
                        actions =
                            listOf(
                                IslandAction(
                                    context.getString(R.string.dynamic_island_automation_open),
                                    null,
                                ) {
                                    openAutomationApp()
                                }
                            ),
                    )
                current.value = listOf(item)
                clearJob?.cancel()
                clearJob =
                    scope.launch {
                        delay(QUEUE_LIFETIME_MS)
                        current.value = emptyList()
                    }
            }
        }

    init {
        context.registerReceiver(
            receiver,
            IntentFilter(ACTION_AUTOMATION_EXECUTED),
            Manifest.permission.STATUS_BAR_SERVICE,
            null,
            Context.RECEIVER_EXPORTED,
        )
    }

    private fun openAutomationApp() {
        val intent =
            Intent()
                .setComponent(
                    ComponentName(
                        "com.android.automation",
                        "com.android.automation.AutomationRuleListActivity",
                    )
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activityStarter.postStartActivityDismissingKeyguard(intent, 0)
    }

    companion object {
        const val ACTION_AUTOMATION_EXECUTED =
            "com.android.systemui.dynamicisland.ACTION_AUTOMATION_EXECUTED"
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_RULE_NAME = "rule_name"
        const val EXTRA_SUCCESS = "success"
        const val EXTRA_MESSAGE = "message"
        private const val TRANSIENT_MS = 4_000L
        private const val QUEUE_LIFETIME_MS = 60_000L
        private const val COLOR_SUCCESS = 0xFF34C759.toInt()
        private const val COLOR_WARN = 0xFFFF9F0A.toInt()
    }
}
