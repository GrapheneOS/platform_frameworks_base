/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.graphics.drawable;

import android.content.ComponentCallbacks;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.ArraySet;

/** @hide */
public final class GraphiumGlassCustomization {
    public static final String TINT_ENABLED = "graphium_glass_tint_override_enabled";
    public static final String TINT_MODE = "graphium_glass_tint_override_mode";
    public static final String TINT_COLOR = "graphium_glass_tint_override_color";
    public static final String TINT_ALPHA = "graphium_glass_tint_override_alpha";
    public static final String RADIUS_ENABLED = "graphium_glass_radius_override_enabled";
    public static final String RADIUS_DP = "graphium_glass_radius_override_dp";
    public static final String RIM_ENABLED = "graphium_glass_rim_enabled";
    public static final String RIM_COLOR = "graphium_glass_rim_color";
    public static final String RIM_STRENGTH = "graphium_glass_rim_strength";
    public static final String RIM_TOP_ALPHA = "graphium_glass_rim_top_alpha";
    public static final String RIM_BOTTOM_ALPHA = "graphium_glass_rim_bottom_alpha";
    public static final String RIM_SIDE_ALPHA = "graphium_glass_rim_side_alpha";
    public static final String RIM_EDGE_WIDTH = "graphium_glass_rim_edge_width";
    public static final String RIM_GLOW_DEPTH = "graphium_glass_rim_glow_depth";
    public static final String RIM_GLOW_ALPHA = "graphium_glass_rim_glow_alpha";
    public static final String RIM_CORNER_WIDTH_SCALE = "graphium_glass_rim_corner_width_scale";
    public static final String RIM_CORNER_ALPHA_SCALE = "graphium_glass_rim_corner_alpha_scale";
    public static final String RIM_CORNER_TAPER_POWER = "graphium_glass_rim_corner_taper_power";
    public static final String RIM_STYLE = "graphium_glass_rim_style";
    public static final String RIM_LIGHT_ANGLE = "graphium_glass_rim_light_angle";
    public static final String RIM_LIGHT_INTENSITY = "graphium_glass_rim_light_intensity";
    public static final String RIM_OPPOSITE_INTENSITY = "graphium_glass_rim_opposite_intensity";
    public static final String RIM_LIGHT_ANGLE_RANGE = "graphium_glass_rim_light_angle_range";
    public static final String RIM_GLASS_EDGE_WIDTH = "graphium_glass_rim_glass_edge_width";
    public static final String RIM_GLASS_EDGE_POW = "graphium_glass_rim_glass_edge_pow";
    public static final int TINT_ACCENT = 0;
    public static final int TINT_SECONDARY = 1;
    public static final int TINT_CUSTOM = 2;
    public static final int RIM_STYLE_CLASSIC = 0;
    public static final int RIM_STYLE_DIRECTIONAL_GLASS = 1;

    public static final int DEFAULT_RIM_COLOR = 0xffffffff;
    public static final int DEFAULT_RIM_STRENGTH = 100;
    public static final int DEFAULT_RIM_TOP_ALPHA = 14;
    public static final int DEFAULT_RIM_BOTTOM_ALPHA = 50;
    public static final int DEFAULT_RIM_SIDE_ALPHA = 0;
    public static final int DEFAULT_RIM_EDGE_WIDTH_TENTHS = 8;
    public static final int DEFAULT_RIM_GLOW_DEPTH_TENTHS = 125;
    public static final int DEFAULT_RIM_GLOW_ALPHA = 30;
    public static final int DEFAULT_RIM_CORNER_WIDTH_SCALE = 100;
    public static final int DEFAULT_RIM_CORNER_ALPHA_SCALE = 80;
    public static final int DEFAULT_RIM_CORNER_TAPER_POWER_TENTHS = 68;
    public static final int DEFAULT_RIM_STYLE = RIM_STYLE_CLASSIC;
    public static final int DEFAULT_RIM_LIGHT_ANGLE = 131;
    public static final int DEFAULT_RIM_LIGHT_INTENSITY = 180;
    public static final int DEFAULT_RIM_OPPOSITE_INTENSITY = 120;
    public static final int DEFAULT_RIM_LIGHT_ANGLE_RANGE = 70;
    public static final int DEFAULT_RIM_GLASS_EDGE_WIDTH_TENTHS = 80;
    public static final int DEFAULT_RIM_GLASS_EDGE_POW_TENTHS = 30;

    private static final String[] KEYS = {
            TINT_ENABLED, TINT_MODE, TINT_COLOR, TINT_ALPHA, RADIUS_ENABLED, RADIUS_DP,
            RIM_ENABLED, RIM_COLOR, RIM_STRENGTH, RIM_TOP_ALPHA, RIM_BOTTOM_ALPHA,
            RIM_SIDE_ALPHA, RIM_EDGE_WIDTH, RIM_GLOW_DEPTH, RIM_GLOW_ALPHA,
            RIM_CORNER_WIDTH_SCALE, RIM_CORNER_ALPHA_SCALE, RIM_CORNER_TAPER_POWER,
            RIM_STYLE, RIM_LIGHT_ANGLE, RIM_LIGHT_INTENSITY, RIM_OPPOSITE_INTENSITY,
            RIM_LIGHT_ANGLE_RANGE, RIM_GLASS_EDGE_WIDTH, RIM_GLASS_EDGE_POW,
    };
    private static GraphiumGlassCustomization sInstance;

    private final Context mContext;
    private final ContentResolver mResolver;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ArraySet<Runnable> mListeners = new ArraySet<>();
    private final Runnable mRefresh = this::refresh;
    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            mHandler.removeCallbacks(mRefresh);
            mHandler.post(mRefresh);
        }
    };
    private final ComponentCallbacks mConfigurationListener = new ComponentCallbacks() {
        @Override
        public void onConfigurationChanged(Configuration configuration) {
            if (mState.tintEnabled || mState.radiusEnabled || mState.rim.enabled) refresh();
        }

        @Override
        public void onLowMemory() {}
    };
    private volatile State mState;
    private volatile boolean mObserving;
    private int mResolvedTint;
    private float mDensity;

    private GraphiumGlassCustomization(Context context) {
        mContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        mResolver = mContext.getContentResolver();
        mState = readState();
        mResolvedTint = mState.resolveTint(mContext, 0);
        mDensity = mContext.getResources().getDisplayMetrics().density;
    }

    public static synchronized GraphiumGlassCustomization getInstance(Context context) {
        if (sInstance == null) sInstance = new GraphiumGlassCustomization(context);
        return sInstance;
    }

    public State getState() {
        if (!mObserving) mState = readState();
        return mState;
    }

    public void addListener(Runnable listener) {
        if (Looper.myLooper() != mHandler.getLooper()) {
            mHandler.post(() -> addListener(listener));
            return;
        }
        if (mListeners.contains(listener)) return;
        if (mListeners.isEmpty()) {
            for (String key : KEYS) {
                mResolver.registerContentObserver(Settings.Global.getUriFor(key), false, mObserver);
                mResolver.registerContentObserver(
                        Settings.Global.getUriFor(key.replaceFirst("^graphium_glass_", CLEAR_PREFIX)),
                        false, mObserver);
            }
            mResolver.registerContentObserver(
                    Settings.Global.getUriFor(STYLE_KEY), false, mObserver);
            mContext.registerComponentCallbacks(mConfigurationListener);
            mState = readState();
            mResolvedTint = mState.resolveTint(mContext, 0);
            mDensity = mContext.getResources().getDisplayMetrics().density;
            mObserving = true;
        }
        mListeners.add(listener);
        listener.run();
    }

    public void removeListener(Runnable listener) {
        if (Looper.myLooper() != mHandler.getLooper()) {
            mHandler.post(() -> removeListener(listener));
            return;
        }
        if (!mListeners.remove(listener) || !mListeners.isEmpty()) return;
        mObserving = false;
        mResolver.unregisterContentObserver(mObserver);
        mContext.unregisterComponentCallbacks(mConfigurationListener);
        mHandler.removeCallbacks(mRefresh);
    }

    private void refresh() {
        final State next = readState();
        final int tint = next.resolveTint(mContext, 0);
        final float density = mContext.getResources().getDisplayMetrics().density;
        if (mState.matches(next) && mResolvedTint == tint
                && (!(next.radiusEnabled || next.rim.enabled) || mDensity == density)) return;
        mState = next;
        mResolvedTint = tint;
        mDensity = density;
        final Runnable[] listeners = mListeners.toArray(new Runnable[0]);
        for (Runnable listener : listeners) {
            if (mListeners.contains(listener)) listener.run();
        }
    }

    private static final String STYLE_KEY = "graphium_glass_style";
    private static final String CLEAR_PREFIX = "graphium_glass_clear_";

    private boolean clear() {
        return Settings.Global.getInt(mResolver, STYLE_KEY, 2) == 1;
    }

    /** Frosted and Clear each keep their own values: Clear's keys have the extra word. */
    private String k(String key) {
        return clear() ? key.replaceFirst("^graphium_glass_", CLEAR_PREFIX) : key;
    }

    private State readState() {
        final boolean tintEnabled = Settings.Global.getInt(mResolver, k(TINT_ENABLED), 0) != 0;
        final boolean radiusEnabled = Settings.Global.getInt(mResolver, k(RADIUS_ENABLED), 0) != 0;
        final int mode = tintEnabled
                ? Math.max(TINT_ACCENT, Math.min(TINT_CUSTOM,
                        Settings.Global.getInt(mResolver, k(TINT_MODE), TINT_ACCENT))) : TINT_ACCENT;
        final int color = tintEnabled && mode == TINT_CUSTOM
                ? Settings.Global.getInt(mResolver, k(TINT_COLOR), 0xff448aff) & 0x00ffffff : 0;
        final int alpha = tintEnabled
                ? Math.max(0, Math.min(100, Settings.Global.getInt(mResolver, k(TINT_ALPHA), clear() ? 30 : 50))) : 0;
        final float radius = radiusEnabled
                ? Settings.Global.getFloat(mResolver, k(RADIUS_DP), 34f) : 0f;
        return new State(tintEnabled, mode, color, alpha, radiusEnabled,
                Float.isFinite(radius) ? Math.max(0f, Math.min(60f, radius)) : 34f,
                readRim());
    }

    private Rim readRim() {
        if (Settings.Global.getInt(mResolver, k(RIM_ENABLED), 0) == 0) return Rim.NONE;
        final int style = Math.max(RIM_STYLE_CLASSIC, Math.min(RIM_STYLE_DIRECTIONAL_GLASS,
                Settings.Global.getInt(mResolver, k(RIM_STYLE), DEFAULT_RIM_STYLE)));
        final int rawAngle = Settings.Global.getInt(
                mResolver, k(RIM_LIGHT_ANGLE), DEFAULT_RIM_LIGHT_ANGLE);
        final float lightAngleDeg = ((rawAngle % 360) + 360) % 360;
        return new Rim(true, Settings.Global.getInt(mResolver, k(RIM_COLOR), DEFAULT_RIM_COLOR),
                percent(RIM_STRENGTH, DEFAULT_RIM_STRENGTH),
                percent(RIM_TOP_ALPHA, DEFAULT_RIM_TOP_ALPHA),
                percent(RIM_BOTTOM_ALPHA, DEFAULT_RIM_BOTTOM_ALPHA),
                percent(RIM_SIDE_ALPHA, DEFAULT_RIM_SIDE_ALPHA),
                tenths(RIM_EDGE_WIDTH, DEFAULT_RIM_EDGE_WIDTH_TENTHS, 0, 200),
                tenths(RIM_GLOW_DEPTH, DEFAULT_RIM_GLOW_DEPTH_TENTHS, 0, 300),
                percent(RIM_GLOW_ALPHA, DEFAULT_RIM_GLOW_ALPHA),
                percent(RIM_CORNER_WIDTH_SCALE, DEFAULT_RIM_CORNER_WIDTH_SCALE),
                percent(RIM_CORNER_ALPHA_SCALE, DEFAULT_RIM_CORNER_ALPHA_SCALE),
                tenths(RIM_CORNER_TAPER_POWER, DEFAULT_RIM_CORNER_TAPER_POWER_TENTHS, 1, 80),
                style,
                lightAngleDeg,
                percentRange(RIM_LIGHT_INTENSITY, DEFAULT_RIM_LIGHT_INTENSITY, 0, 250),
                percentRange(RIM_OPPOSITE_INTENSITY, DEFAULT_RIM_OPPOSITE_INTENSITY, 0, 250),
                percentRange(RIM_LIGHT_ANGLE_RANGE, DEFAULT_RIM_LIGHT_ANGLE_RANGE, 15, 100),
                tenths(RIM_GLASS_EDGE_WIDTH, DEFAULT_RIM_GLASS_EDGE_WIDTH_TENTHS, 10, 240),
                tenths(RIM_GLASS_EDGE_POW, DEFAULT_RIM_GLASS_EDGE_POW_TENTHS, 5, 80));
    }

    private float percent(String key, int fallback) {
        return percentRange(key, fallback, 0, 100);
    }

    private float percentRange(String key, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, Settings.Global.getInt(mResolver, k(key), fallback)))
                / 100f;
    }

    private float tenths(String key, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, Settings.Global.getInt(mResolver, k(key), fallback))) / 10f;
    }

    public static final class Rim {
        public static final Rim NONE = new Rim(false, DEFAULT_RIM_COLOR,
                DEFAULT_RIM_STRENGTH / 100f, DEFAULT_RIM_TOP_ALPHA / 100f,
                DEFAULT_RIM_BOTTOM_ALPHA / 100f, DEFAULT_RIM_SIDE_ALPHA / 100f,
                DEFAULT_RIM_EDGE_WIDTH_TENTHS / 10f, DEFAULT_RIM_GLOW_DEPTH_TENTHS / 10f,
                DEFAULT_RIM_GLOW_ALPHA / 100f, DEFAULT_RIM_CORNER_WIDTH_SCALE / 100f,
                DEFAULT_RIM_CORNER_ALPHA_SCALE / 100f,
                DEFAULT_RIM_CORNER_TAPER_POWER_TENTHS / 10f,
                DEFAULT_RIM_STYLE, DEFAULT_RIM_LIGHT_ANGLE,
                DEFAULT_RIM_LIGHT_INTENSITY / 100f, DEFAULT_RIM_OPPOSITE_INTENSITY / 100f,
                DEFAULT_RIM_LIGHT_ANGLE_RANGE / 100f,
                DEFAULT_RIM_GLASS_EDGE_WIDTH_TENTHS / 10f,
                DEFAULT_RIM_GLASS_EDGE_POW_TENTHS / 10f);

        public final boolean enabled;
        public final int color;
        public final float strength;
        public final float topAlpha;
        public final float bottomAlpha;
        public final float sideAlpha;
        public final float edgeWidthDp;
        public final float glowDepthDp;
        public final float glowAlpha;
        public final float cornerWidthScale;
        public final float cornerAlphaScale;
        public final float cornerTaperPower;
        public final int style;
        public final float lightAngleDeg;
        public final float lightIntensity;
        public final float oppositeLightIntensity;
        public final float lightAngleRange;
        public final float glassEdgeWidthDp;
        public final float glassEdgePower;

        public Rim(boolean enabled, int color, float strength, float topAlpha,
                float bottomAlpha, float sideAlpha, float edgeWidthDp, float glowDepthDp,
                float glowAlpha, float cornerWidthScale, float cornerAlphaScale,
                float cornerTaperPower) {
            this(enabled, color, strength, topAlpha, bottomAlpha, sideAlpha, edgeWidthDp,
                    glowDepthDp, glowAlpha, cornerWidthScale, cornerAlphaScale, cornerTaperPower,
                    DEFAULT_RIM_STYLE, DEFAULT_RIM_LIGHT_ANGLE,
                    DEFAULT_RIM_LIGHT_INTENSITY / 100f, DEFAULT_RIM_OPPOSITE_INTENSITY / 100f,
                    DEFAULT_RIM_LIGHT_ANGLE_RANGE / 100f,
                    DEFAULT_RIM_GLASS_EDGE_WIDTH_TENTHS / 10f,
                    DEFAULT_RIM_GLASS_EDGE_POW_TENTHS / 10f);
        }

        public Rim(boolean enabled, int color, float strength, float topAlpha,
                float bottomAlpha, float sideAlpha, float edgeWidthDp, float glowDepthDp,
                float glowAlpha, float cornerWidthScale, float cornerAlphaScale,
                float cornerTaperPower, int style, float lightAngleDeg, float lightIntensity,
                float oppositeLightIntensity, float lightAngleRange, float glassEdgeWidthDp,
                float glassEdgePower) {
            this.enabled = enabled;
            this.color = color;
            this.strength = strength;
            this.topAlpha = topAlpha;
            this.bottomAlpha = bottomAlpha;
            this.sideAlpha = sideAlpha;
            this.edgeWidthDp = edgeWidthDp;
            this.glowDepthDp = glowDepthDp;
            this.glowAlpha = glowAlpha;
            this.cornerWidthScale = cornerWidthScale;
            this.cornerAlphaScale = cornerAlphaScale;
            this.cornerTaperPower = cornerTaperPower;
            this.style = style;
            this.lightAngleDeg = lightAngleDeg;
            this.lightIntensity = lightIntensity;
            this.oppositeLightIntensity = oppositeLightIntensity;
            this.lightAngleRange = lightAngleRange;
            this.glassEdgeWidthDp = glassEdgeWidthDp;
            this.glassEdgePower = glassEdgePower;
        }

        public boolean matches(Rim other) {
            if (other == null) return false;
            return enabled == other.enabled && color == other.color && strength == other.strength
                    && topAlpha == other.topAlpha && bottomAlpha == other.bottomAlpha
                    && sideAlpha == other.sideAlpha && edgeWidthDp == other.edgeWidthDp
                    && glowDepthDp == other.glowDepthDp && glowAlpha == other.glowAlpha
                    && cornerWidthScale == other.cornerWidthScale
                    && cornerAlphaScale == other.cornerAlphaScale
                    && cornerTaperPower == other.cornerTaperPower
                    && style == other.style && lightAngleDeg == other.lightAngleDeg
                    && lightIntensity == other.lightIntensity
                    && oppositeLightIntensity == other.oppositeLightIntensity
                    && lightAngleRange == other.lightAngleRange
                    && glassEdgeWidthDp == other.glassEdgeWidthDp
                    && glassEdgePower == other.glassEdgePower;
        }
    }

    public static final class State {
        public final boolean tintEnabled;
        public final boolean radiusEnabled;
        public final Rim rim;
        private final int mTintMode;
        private final int mTintColor;
        private final int mTintAlphaPercent;
        private final int mTintAlpha;
        private final float mRadiusDp;

        private State(boolean tintEnabled, int mode, int color, int alpha,
                boolean radiusEnabled, float radiusDp, Rim rim) {
            this.tintEnabled = tintEnabled;
            this.radiusEnabled = radiusEnabled;
            mTintMode = mode;
            mTintColor = color;
            mTintAlphaPercent = alpha;
            mTintAlpha = Math.round(alpha * 255f / 100f);
            mRadiusDp = radiusDp;
            this.rim = rim;
        }

        public int getTintMode() {
            return mTintMode;
        }

        public int getTintColor() {
            return mTintColor;
        }

        public int getTintAlphaPercent() {
            return mTintAlphaPercent;
        }

        public float getRadiusDp() {
            return mRadiusDp;
        }

        public int resolveTint(Context context, int originalColor) {
            if (!tintEnabled) return originalColor;
            final int color;
            if (mTintMode == TINT_CUSTOM) {
                color = mTintColor;
            } else {
                color = context.getColor(mTintMode == TINT_SECONDARY
                        ? android.R.color.system_accent2_500 : android.R.color.system_accent1_500);
            }
            return (color & 0x00ffffff) | (mTintAlpha << 24);
        }

        public float resolveRadius(Context context, float originalRadiusPx) {
            return radiusEnabled
                    ? mRadiusDp * context.getResources().getDisplayMetrics().density
                    : originalRadiusPx;
        }

        private boolean matches(State other) {
            return tintEnabled == other.tintEnabled && radiusEnabled == other.radiusEnabled
                    && mTintMode == other.mTintMode && mTintColor == other.mTintColor
                    && mTintAlpha == other.mTintAlpha && mRadiusDp == other.mRadiusDp
                    && rim.matches(other.rim);
        }
    }
}
