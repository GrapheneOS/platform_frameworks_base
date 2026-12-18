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

package com.android.systemui.qs.tiles

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import com.android.systemui.res.R

/**
 * Asks for the screen lock before the USB-C port is opened up, also when the device is unlocked,
 * like Settings does. Without a screen lock, there is nothing to ask and the change is made.
 */
class UsbPortConfirmActivity : Activity() {
    private var mode = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getIntExtra(EXTRA_MODE, -1)
        if (mode !in UsbPortTile.MODES) {
            finish()
            return
        }
        if (savedInstanceState != null) return
        val km = getSystemService(KeyguardManager::class.java)
        val confirm =
            if (km?.isDeviceSecure == true) {
                km.createConfirmDeviceCredentialIntent(
                    getString(R.string.qs_usb_port_label),
                    getString(R.string.qs_usb_port_confirm, getString(UsbPortTile.nameOf(mode))),
                )
            } else {
                null
            }
        if (confirm == null) {
            UsbPortState.apply(this, mode)
            finish()
        } else {
            startActivityForResult(confirm, REQUEST_CONFIRM)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CONFIRM && resultCode == RESULT_OK) {
            UsbPortState.apply(this, mode)
        }
        finish()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        private const val REQUEST_CONFIRM = 1
    }
}
