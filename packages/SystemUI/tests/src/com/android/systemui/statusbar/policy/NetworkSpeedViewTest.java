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

package com.android.systemui.statusbar.policy;

import static org.junit.Assert.assertEquals;

import androidx.test.filters.SmallTest;

import org.junit.Test;

@SmallTest
public class NetworkSpeedViewTest {

    @Test
    public void formatSpeed_belowOneMegabyte_isKilobytes() {
        assertEquals("0 KB/s", NetworkSpeedView.formatSpeed(0).replace(' ', ' '));
        assertEquals("340 KB/s", NetworkSpeedView.formatSpeed(340 * 1024));
        assertEquals("1023 KB/s", NetworkSpeedView.formatSpeed(1024 * 1024 - 1));
    }

    @Test
    public void formatSpeed_fromOneMegabyte_isMegabytes() {
        assertEquals("1.0 MB/s", NetworkSpeedView.formatSpeed(1024 * 1024));
        assertEquals("12.5 MB/s", NetworkSpeedView.formatSpeed((long) (12.5 * 1024 * 1024)));
    }

    @Test
    public void format_isDownloadOverUpload() {
        assertEquals("↓ 1.0 MB/s\n↑ 2 KB/s",
                NetworkSpeedView.format(1024 * 1024, 2 * 1024));
    }
}
