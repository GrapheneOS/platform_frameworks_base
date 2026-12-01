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

package com.android.server.pm;

import static com.google.common.truth.Truth.assertThat;

import android.content.pm.ArchivedActivityInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.platform.test.annotations.Presubmit;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
@Presubmit
public class ArchivedActivityInfoRoboTest {

    @Test
    public void drawableToBitmap_oversizedBitmapDrawableScaledTwice_doesNotRecycleSource() {
        Bitmap source = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        BitmapDrawable drawable = new BitmapDrawable((Resources) null, source);

        Bitmap first = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);
        assertThat(source.isRecycled()).isFalse();
        assertThat(first.isRecycled()).isFalse();
        assertThat(first.getWidth()).isEqualTo(100);
        assertThat(first.getHeight()).isEqualTo(100);

        Bitmap second = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);
        assertThat(source.isRecycled()).isFalse();
        assertThat(second.isRecycled()).isFalse();
        assertThat(second.getWidth()).isEqualTo(100);
        assertThat(second.getHeight()).isEqualTo(100);
    }

    @Test
    public void drawableToBitmap_undersizedBitmapDrawableScaledTwice_doesNotRecycleSource() {
        Bitmap source = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        BitmapDrawable drawable = new BitmapDrawable((Resources) null, source);

        Bitmap first = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);
        Bitmap second = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);

        assertThat(source.isRecycled()).isFalse();
        assertThat(first.getWidth()).isEqualTo(100);
        assertThat(second.getWidth()).isEqualTo(100);
    }

    @Test
    public void drawableToBitmap_nullBitmapDrawable_handlesGracefully() {
        BitmapDrawable drawable = new BitmapDrawable((Resources) null, (Bitmap) null);

        Bitmap result = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);
        assertThat(result).isNotNull();
        assertThat(result.isRecycled()).isFalse();
        assertThat(result.getWidth()).isEqualTo(100);
        assertThat(result.getHeight()).isEqualTo(100);
    }

    @Test
    public void drawableToBitmap_nonBitmapDrawables_scalesCorrectly() {
        ColorDrawable colorDrawable = new ColorDrawable(Color.BLUE);
        Bitmap fromColor = ArchivedActivityInfo.drawableToBitmap(colorDrawable, /* iconSize= */ 64);
        assertThat(fromColor.isRecycled()).isFalse();
        assertThat(fromColor.getWidth()).isEqualTo(64);
        assertThat(fromColor.getHeight()).isEqualTo(64);

        ShapeDrawable shapeDrawable = new ShapeDrawable();
        shapeDrawable.setIntrinsicWidth(300);
        shapeDrawable.setIntrinsicHeight(300);
        Bitmap fromShape = ArchivedActivityInfo.drawableToBitmap(shapeDrawable, /* iconSize= */ 64);
        assertThat(fromShape.isRecycled()).isFalse();
        assertThat(fromShape.getWidth()).isEqualTo(64);
        assertThat(fromShape.getHeight()).isEqualTo(64);
    }

    @Test
    public void drawableToBitmap_bitmapDrawableWithinRange_returnsSourceUnrecycled() {
        Bitmap source = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        BitmapDrawable drawable = new BitmapDrawable((Resources) null, source);

        Bitmap result = ArchivedActivityInfo.drawableToBitmap(drawable, /* iconSize= */ 100);
        assertThat(result).isSameInstanceAs(source);
        assertThat(source.isRecycled()).isFalse();
    }
}
