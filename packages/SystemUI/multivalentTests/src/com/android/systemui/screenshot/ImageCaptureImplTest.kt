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

package com.android.systemui.screenshot

import android.app.IActivityTaskManager
import android.provider.Settings
import android.view.IWindowManager
import android.window.ScreenCapture.ScreenCaptureParams
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@SmallTest
@RunWith(AndroidJUnit4::class)
class ImageCaptureImplTest : SysuiTestCase() {

    private val windowManager = mock<IWindowManager>()
    private val atmService = mock<IActivityTaskManager>()
    private lateinit var imageCapture: ImageCaptureImpl
    private var previousSettingValue: String? = null

    @Before
    fun setUp() {
        previousSettingValue =
            Settings.Global.getString(
                context.contentResolver,
                Settings.Global.FORCE_SCREENSHOT_SECURE_WINDOWS,
            )
        imageCapture = ImageCaptureImpl(context, windowManager, atmService, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Settings.Global.putString(
            context.contentResolver,
            Settings.Global.FORCE_SCREENSHOT_SECURE_WINDOWS,
            previousSettingValue,
        )
    }

    @Test
    fun buildCaptureArgs_settingDisabled_redactsSecureLayers() {
        Settings.Global.putInt(
            context.contentResolver,
            Settings.Global.FORCE_SCREENSHOT_SECURE_WINDOWS,
            0,
        )

        val args =
            imageCapture.buildCaptureArgs(crop = null, exclusionMask = 0, allowSecureLayers = true)

        assertThat(args.mSecureContentPolicy)
            .isEqualTo(ScreenCaptureParams.SECURE_CONTENT_POLICY_REDACT)
    }

    @Test
    fun buildCaptureArgs_settingEnabled_allowSecureLayersTrue_capturesSecureLayers() {
        Settings.Global.putInt(
            context.contentResolver,
            Settings.Global.FORCE_SCREENSHOT_SECURE_WINDOWS,
            1,
        )

        val args =
            imageCapture.buildCaptureArgs(crop = null, exclusionMask = 0, allowSecureLayers = true)

        assertThat(args.mSecureContentPolicy)
            .isEqualTo(ScreenCaptureParams.SECURE_CONTENT_POLICY_CAPTURE)
    }

    @Test
    fun buildCaptureArgs_settingEnabled_allowSecureLayersFalse_redactsSecureLayers() {
        Settings.Global.putInt(
            context.contentResolver,
            Settings.Global.FORCE_SCREENSHOT_SECURE_WINDOWS,
            1,
        )

        val args =
            imageCapture.buildCaptureArgs(crop = null, exclusionMask = 0, allowSecureLayers = false)

        assertThat(args.mSecureContentPolicy)
            .isEqualTo(ScreenCaptureParams.SECURE_CONTENT_POLICY_REDACT)
    }
}
