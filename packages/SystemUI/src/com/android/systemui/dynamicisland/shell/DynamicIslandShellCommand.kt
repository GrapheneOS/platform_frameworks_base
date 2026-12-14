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

package com.android.systemui.dynamicisland.shell

import android.os.Build
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dynamicisland.data.repository.DynamicIslandSettingsRepository
import com.android.systemui.dynamicisland.data.repository.IslandAppearance
import com.android.systemui.dynamicisland.data.repository.IslandSourceType
import com.android.systemui.dynamicisland.data.source.DemoIslandSource
import com.android.systemui.dynamicisland.domain.interactor.DynamicIslandInteractor
import com.android.systemui.statusbar.commandline.Command
import com.android.systemui.statusbar.commandline.CommandRegistry
import java.io.PrintWriter
import javax.inject.Inject

/**
 * Debug shell command for trying the island without real events:
 * `adb shell cmd statusbar island <on|off|demo <type>|hide <type>|clear|expand|collapse>`.
 * Only registered on debuggable builds.
 */
@SysUISingleton
class DynamicIslandShellCommand
@Inject
constructor(
    private val commandRegistry: CommandRegistry,
    private val demo: DemoIslandSource,
    private val interactor: DynamicIslandInteractor,
    private val settings: DynamicIslandSettingsRepository,
) {
    fun register() {
        if (!Build.IS_DEBUGGABLE) return
        commandRegistry.registerCommand(NAME) { IslandCommand() }
    }

    private inner class IslandCommand : Command {
        override fun execute(pw: PrintWriter, args: List<String>) {
            when (args.getOrNull(0)?.lowercase()) {
                "on" -> settings.setForceEnabled(true)
                "off" -> settings.setForceEnabled(false)
                "clear" -> demo.clear()
                "expand" -> interactor.expand()
                "collapse" -> interactor.collapse()
                "peek" -> interactor.peek()
                "appearance" -> {
                    val v = args.drop(1).mapNotNull { it.toIntOrNull() }
                    if (v.size == 5) {
                        settings.setForceEnabled(true)
                        settings.setAppearanceOverride(IslandAppearance(v[0], v[1], v[2], v[3], v[4]))
                    } else {
                        settings.setAppearanceOverride(null)
                        pw.println("appearance reset; to set: appearance <animation 0-100> <width %> <height %> <x %> <y dp>")
                    }
                }
                "corner" -> {
                    val dp = args.getOrNull(1)?.toIntOrNull()
                    if (dp != null && dp in 0..80) {
                        settings.setCornerOverride(dp)
                        pw.println("card corner radius: $dp dp (open the card to see it)")
                    } else {
                        settings.setCornerOverride(null)
                        pw.println("card corner radius reset to 48 dp; to set: corner <0-80 dp>")
                    }
                }
                "demo" -> withType(pw, args) { demo.show(it) }
                "hide" -> withType(pw, args) { demo.hide(it) }
                else -> help(pw)
            }
        }

        private fun withType(pw: PrintWriter, args: List<String>, block: (IslandSourceType) -> Unit) {
            val type = TYPES[args.getOrNull(1)?.lowercase()]
            if (type == null) {
                help(pw)
                return
            }
            // The island has to be on for the demo to show, so turn it on for the test too.
            settings.setForceEnabled(true)
            block(type)
        }

        override fun help(pw: PrintWriter) {
            pw.println("Usage: adb shell cmd statusbar $NAME <command>")
            pw.println("  on | off          force the island on or off (debug builds)")
            pw.println("  demo <type>       show fake content; type is ${TYPES.keys.joinToString("|")}")
            pw.println("  hide <type>       remove one fake content")
            pw.println("  clear             remove all fake content")
            pw.println("  appearance <animation> <width%> <height%> <x%> <ydp>   try values (no arguments resets)")
            pw.println("  corner <dp>       corner radius of the opened card, 0-80 (no argument resets to 48)")
            pw.println("  peek | expand | collapse   show the details, show the details and buttons, or back to the small pill")
        }
    }

    private companion object {
        const val NAME = "island"
        val TYPES =
            mapOf(
                "calls" to IslandSourceType.CALLS,
                "media" to IslandSourceType.MEDIA,
                "timer" to IslandSourceType.TIMER_ALARM,
                "charging" to IslandSourceType.CHARGING,
                "privacy" to IslandSourceType.PRIVACY_RECORDING,
                "notifications" to IslandSourceType.NOTIFICATIONS,
                "connectivity" to IslandSourceType.CONNECTIVITY,
            )
    }
}
