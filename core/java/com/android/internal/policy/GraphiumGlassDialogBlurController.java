/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.policy;

import android.app.ActivityManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.view.CrossWindowBlurListeners;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewRootImpl;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;

import com.android.internal.R;
import com.android.internal.app.AlertActivity;
import com.android.internal.graphics.drawable.GraphiumGlassCustomization;
import com.android.internal.graphics.drawable.GraphiumGlassRimPainter;
import com.android.internal.graphics.drawable.BackgroundBlurDrawable;
import com.android.internal.util.ArrayUtils;

import java.util.function.Consumer;

/** @hide */
public final class GraphiumGlassDialogBlurController {
    private static final String KEY_STYLE = "graphium_glass_style";
    private static final String KEY_DIALOG_ENABLED = "graphium_glass_dialog_enabled";
    private static final String BLUR_RADIUS = "graphium_glass_system_radius";
    private static final float MAX_BLUR_RADIUS_DP = 34f;
    private static final int SURFACE_ALPHA = 0x8A;
    private static final String[] BLUR_EXCLUDED_PACKAGES = {
            "com.google.android.inputmethod.latin",
	    "com.google.android.projection.gearhead",
            "com.google.android.youtube",
            "com.google.android.apps.maps",
            "ru.yandex.yandexmaps",
            "ru.yandex.yandexnavi",
            "com.waze",
    };

    private final Context mContext;
    private final Window mWindow;
    private final View mRootView;
    private final WindowManager.LayoutParams mToastParams;
    private final ContentResolver mResolver;
    private final WindowManager mWindowManager;
    private final ArrayMap<View, BackgroundRenderer> mBackgrounds = new ArrayMap<>();
    private final ArraySet<BackgroundRenderer> mActiveRenderers = new ArraySet<>();
    private final GraphiumGlassCustomization mCustomization;
    private BlurObservers mObservers;
    private GraphiumGlassCustomization.State mCustomizationState;
    private final ViewTreeObserver.OnPreDrawListener mPreDrawListener = () -> {
        updateBackgrounds();
        // A view that fades takes its blur with it: draw the background again when it changes.
        for (int i = mActiveRenderers.size() - 1; i >= 0; i--) {
            final BackgroundRenderer renderer = mActiveRenderers.valueAt(i);
            final float alpha = viewAlpha(renderer.mView);
            if (alpha != renderer.mLastViewAlpha) {
                renderer.mLastViewAlpha = alpha;
                renderer.mView.invalidate();
            }
        }
        return true;
    };

    /** How see-through the view is by its own alpha and that of the views around it. */
    private static float viewAlpha(View view) {
        float alpha = 1f;
        View current = view;
        while (current != null) {
            alpha *= current.getAlpha();
            final android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return alpha;
    }
    private final View.OnAttachStateChangeListener mAttachListener =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    start();
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                    stop();
                }
            };
    private boolean mCrossWindowBlurEnabled;
    private boolean mBlurEnabled;
    private int mRadius;
    private int mGeneration;

    public static GraphiumGlassDialogBlurController create(Window window, DecorView decor, boolean isDialog) {
        if ((!isDialog && !window.isFloating()
                && !(window.getCallback() instanceof AlertActivity))
                || !isSupported(window.getContext())) {
            return null;
        }
        return new GraphiumGlassDialogBlurController(window.getContext(), decor, window, null,
                window.getWindowManager());
    }

    public static GraphiumGlassDialogBlurController createToast(Context context, View view,
            WindowManager windowManager, WindowManager.LayoutParams params, String packageName) {
        if (params.type != WindowManager.LayoutParams.TYPE_TOAST
                || ArrayUtils.contains(BLUR_EXCLUDED_PACKAGES, packageName)
                || !isSupported(context)) {
            return null;
        }
        return new GraphiumGlassDialogBlurController(context, view, null, params, windowManager);
    }

    private static boolean isSupported(Context context) {
        final ApplicationInfo app = context.getApplicationInfo();
        // SystemUI has its own blur on its dialogs: glass is added there only on request.
        if ("com.android.systemui".equals(app.packageName)
                && Settings.Global.getInt(context.getContentResolver(),
                        "graphium_glass_sysui_dialogs", 0) == 0) {
            return false;
        }
        return (app.isSystemApp() || app.isUpdatedSystemApp())
                && !ArrayUtils.contains(BLUR_EXCLUDED_PACKAGES, app.packageName)
                && CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED
                && ActivityManager.isHighEndGfx()
                && !SystemProperties.getBoolean("persist.sysui.disableBlur", false);
    }

    private GraphiumGlassDialogBlurController(Context context, View rootView, Window window,
            WindowManager.LayoutParams toastParams, WindowManager windowManager) {
        mContext = context;
        mWindow = window;
        mRootView = rootView;
        mToastParams = toastParams;
        mResolver = context.getContentResolver();
        mWindowManager = windowManager;
        mCustomization = GraphiumGlassCustomization.getInstance(context);
        mCustomizationState = mCustomization.getState();
    }

    public void prepare() {
        mCrossWindowBlurEnabled = mWindowManager.isCrossWindowBlurEnabled();
        readSettings();
        updateBackgrounds();
    }

    public void attachToView() {
        mRootView.addOnAttachStateChangeListener(mAttachListener);
        prepare();
        if (mRootView.isAttachedToWindow()) {
            start();
        }
    }

    public void start() {
        final Handler handler = mRootView.getHandler();
        if (mObservers != null || handler == null) return;

        final BlurObservers observers = new BlurObservers(handler);
        mObservers = observers;
        mCrossWindowBlurEnabled = mWindowManager.isCrossWindowBlurEnabled();
        mCustomization.addListener(observers.mCustomizationListener);
        mResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.DISABLE_WINDOW_BLURS), false,
                observers.mSettingsObserver);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(BLUR_RADIUS), false,
                observers.mSettingsObserver);
        mResolver.registerContentObserver(Settings.Global.getUriFor(KEY_STYLE), false,
                observers.mSettingsObserver);
        mResolver.registerContentObserver(
                Settings.Global.getUriFor(KEY_DIALOG_ENABLED), false,
                observers.mSettingsObserver);
        mWindowManager.addCrossWindowBlurEnabledListener(handler::post, observers.mBlurListener);
        mRootView.getViewTreeObserver().addOnPreDrawListener(mPreDrawListener);
        updateSettings();
    }

    public void stop() {
        mRootView.removeOnAttachStateChangeListener(mAttachListener);
        final BlurObservers observers = mObservers;
        if (observers != null) {
            mObservers = null;
            mCustomization.removeListener(observers.mCustomizationListener);
            observers.mHandler.removeCallbacks(observers.mUpdateSettings);
            mResolver.unregisterContentObserver(observers.mSettingsObserver);
            mWindowManager.removeCrossWindowBlurEnabledListener(observers.mBlurListener);
            if (mRootView.getViewTreeObserver().isAlive()) {
                mRootView.getViewTreeObserver().removeOnPreDrawListener(mPreDrawListener);
            }
        }
        mRadius = 0;
        mBlurEnabled = false;
        updateBackgrounds();
        for (int i = mActiveRenderers.size() - 1; i >= 0; i--) {
            final BackgroundRenderer renderer = mActiveRenderers.valueAt(i);
            renderer.clear();
            renderer.mView.invalidate();
        }
    }

    boolean hasBlurBackgrounds() {
        return !mBackgrounds.isEmpty();
    }

    private final class BlurObservers {
        private final Handler mHandler;
        private final ContentObserver mSettingsObserver;
        private final Consumer<Boolean> mBlurListener;
        private final Runnable mCustomizationListener;
        private final Runnable mUpdateSettings = () -> {
            if (mObservers == this) updateSettings();
        };

        BlurObservers(Handler handler) {
            mHandler = handler;
            mCustomizationListener = () -> {
                if (Looper.myLooper() == handler.getLooper()) {
                    mUpdateSettings.run();
                } else {
                    handler.removeCallbacks(mUpdateSettings);
                    handler.post(mUpdateSettings);
                }
            };
            mSettingsObserver = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    mUpdateSettings.run();
                }
            };
            mBlurListener = enabled -> {
                if (mObservers != this) return;
                mCrossWindowBlurEnabled = enabled;
                updateSettings();
            };
        }
    }

    private void updateSettings() {
        readSettings();
        updateBackgrounds();
        for (int i = 0; i < mActiveRenderers.size(); i++) {
            final BackgroundRenderer renderer = mActiveRenderers.valueAt(i);
            renderer.mBlur.setBlurRadius(mRadius);
            renderer.mView.invalidate();
        }
        for (int i = 0; i < mBackgrounds.size(); i++) {
            mBackgrounds.keyAt(i).invalidate();
        }
        mRootView.invalidate();
    }

    private void readSettings() {
        mCustomizationState = mCustomization.getState();
        final int defaultDisabled =
                SystemProperties.getBoolean("ro.graphium.glass.supported", true) ? 0 : 1;
        final int style = Settings.Global.getInt(mResolver, KEY_STYLE, 2);
        final boolean enabled = mCrossWindowBlurEnabled && style != 0
                && Settings.Global.getInt(mResolver, Settings.Global.DISABLE_WINDOW_BLURS,
                        defaultDisabled) == 0
                && Settings.Global.getInt(mResolver, KEY_DIALOG_ENABLED, 1) != 0;
        mBlurEnabled = enabled;
        final float maxRadius = MAX_BLUR_RADIUS_DP
                * mContext.getResources().getDisplayMetrics().density;
        final float radius = Settings.Secure.getFloat(mResolver, BLUR_RADIUS, maxRadius);
        final float originalRadius = Float.isFinite(radius)
                ? Math.max(0f, Math.min(radius, maxRadius)) : maxRadius;
        // Clear keeps the same controls but blurs less than Frosted.
        final float styleScale = style == 1 ? 0.5f : 1f;
        mRadius = enabled
                ? Math.round(mCustomizationState.resolveRadius(mContext, originalRadius)
                        * styleScale) : 0;
    }

    private void updateBackgrounds() {
        final boolean hadBackgrounds = hasBlurBackgrounds();
        mGeneration++;
        if (mRadius > 0
                || (mBlurEnabled && (mCustomizationState.tintEnabled
                        || mCustomizationState.rim.enabled))) {
            addBackgrounds(mRootView);
        }
        for (int i = mBackgrounds.size() - 1; i >= 0; i--) {
            final BackgroundRenderer renderer = mBackgrounds.valueAt(i);
            if (renderer.mGeneration != mGeneration) {
                final View view = mBackgrounds.keyAt(i);
                if (view.getGraphiumGlassDialogRenderer() == renderer) {
                    view.setGraphiumGlassDialogRenderer(null);
                } else {
                    renderer.clear();
                }
                mBackgrounds.removeAt(i);
            }
        }
        if (mWindow != null && hadBackgrounds != hasBlurBackgrounds()) {
            ((DecorView) mRootView).updateSystemDialogBlurOpacity();
        }
    }

    private void addBackgrounds(View view) {
        if (Boolean.TRUE.equals(view.getTag(R.id.graphium_glass_dialog_blur_owned))) return;
        final Drawable background = view.getBackground();
        final boolean fullScreenDecor = mWindow != null && view == mRootView
                && mWindow.getAttributes().width == ViewGroup.LayoutParams.MATCH_PARENT
                && mWindow.getAttributes().height == ViewGroup.LayoutParams.MATCH_PARENT;
        BackgroundRenderer renderer = mBackgrounds.get(view);
        if (!fullScreenDecor && background != null) {
            if (renderer != null && renderer.mBackground == background
                    && view.getGraphiumGlassDialogRenderer() == renderer) {
                renderer.mGeneration = mGeneration;
                return;
            }
            if (background.getOpacity() != PixelFormat.TRANSPARENT) {
                if (surfaceDrawable(background) != null) {
                    renderer = new BackgroundRenderer(view, background);
                    mBackgrounds.put(view, renderer);
                    view.setGraphiumGlassDialogRenderer(renderer);
                    renderer.mGeneration = mGeneration;
                }
                return;
            }
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                final View child = group.getChildAt(i);
                if (child instanceof ViewGroup) {
                    addBackgrounds(child);
                }
            }
        }
    }

    private static Drawable surfaceDrawable(Drawable drawable) {
        if (drawable == null || drawable instanceof BackgroundBlurDrawable) return null;
        if (drawable.getCurrent() != drawable) {
            return surfaceDrawable(drawable.getCurrent());
        }
        if (drawable instanceof DrawableWrapper) {
            return surfaceDrawable(((DrawableWrapper) drawable).getDrawable());
        }
        if (drawable instanceof LayerDrawable) {
            final LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (layers.getDrawable(i) instanceof BackgroundBlurDrawable) return null;
            }
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                final Drawable surface = surfaceDrawable(layers.getDrawable(i));
                if (surface != null && surface.getOpacity() != PixelFormat.TRANSPARENT) {
                    return surface;
                }
            }
            return null;
        }
        if (drawable instanceof ColorDrawable) return drawable;
        if (drawable instanceof GradientDrawable) {
            final GradientDrawable gradient = (GradientDrawable) drawable;
            return gradient.getShape() == GradientDrawable.RECTANGLE ? gradient : null;
        }
        return null;
    }

    public final class BackgroundRenderer {
        private final View mView;
        private final Drawable mBackground;
        private BackgroundBlurDrawable mBlur;
        private ViewRootImpl mBlurRoot;
        private GraphiumGlassRimPainter mRimPainter;
        private int mGeneration;
        private float mLastViewAlpha = 1f;

        private BackgroundRenderer(View view, Drawable background) {
            mView = view;
            mBackground = background;
        }

        public BackgroundRenderer copyForView(View view) {
            return new BackgroundRenderer(view, mBackground);
        }

        public void draw(Canvas canvas, Drawable background) {
            final ViewRootImpl root = mView.getViewRootImpl();
            final boolean drawBlur = mRadius > 0
                    || (mBlurEnabled && mCustomizationState.tintEnabled);
            final boolean drawRim = mBlurEnabled && mCustomizationState.rim.enabled;
            if ((!drawBlur && !drawRim)
                    || !canvas.isHardwareAccelerated() || root == null
                    || background.getAlpha() == 0
                    || Boolean.TRUE.equals(mView.getTag(R.id.graphium_glass_dialog_blur_owned))) {
                clear();
                background.draw(canvas);
                return;
            }
            final Drawable surface = surfaceDrawable(background);
            if (surface == null || surface.getBounds().isEmpty()) {
                clear();
                background.draw(canvas);
                return;
            }
            final Rect surfaceBounds = surface.getBounds();
            float cornerRadius = 0f;
            float[] cornerRadii = null;
            if (surface instanceof GradientDrawable) {
                final GradientDrawable gradient = (GradientDrawable) surface;
                final float[] radii = gradient.getCornerRadii();
                if (radii != null && radii.length >= 8) {
                    cornerRadii = radii;
                } else {
                    cornerRadius = gradient.getCornerRadius();
                }
            }
            if (drawBlur) {
                if (mBlurRoot != root) {
                    clearBlur();
                }
                if (mBlur == null) {
                    mBlurRoot = root;
                    mBlur = root.createBackgroundBlurDrawable();
                    mBlur.setColor(Color.TRANSPARENT);
                    mActiveRenderers.add(this);
                }
                mBlur.setBounds(surfaceBounds);
                mBlur.setBlurRadius(mRadius);
                final int tint = mCustomizationState.resolveTint(mContext, Color.TRANSPARENT);
                mBlur.setColor((tint & 0x00ffffff)
                        | (Math.round(Color.alpha(tint) * background.getAlpha() / 255f) << 24));
                final float windowAlpha =
                        mWindow != null ? mWindow.getAttributes().alpha : mToastParams.alpha;
                final float fade = Math.max(0f, Math.min(1f, viewAlpha(mView)));
                mLastViewAlpha = fade;
                mBlur.setAlpha(Float.isFinite(windowAlpha)
                        ? Math.round(background.getAlpha()
                                * Math.max(0f, Math.min(1f, windowAlpha)) * fade) : 0);
                if (cornerRadii != null) {
                    mBlur.setCornerRadius((cornerRadii[0] + cornerRadii[1]) * 0.5f,
                            (cornerRadii[2] + cornerRadii[3]) * 0.5f,
                            (cornerRadii[6] + cornerRadii[7]) * 0.5f,
                            (cornerRadii[4] + cornerRadii[5]) * 0.5f);
                } else {
                    mBlur.setCornerRadius(cornerRadius);
                }
                mBlur.draw(canvas);
                if (!mCustomizationState.tintEnabled) {
                    final Rect bounds = background.getBounds();
                    final int save = canvas.saveLayerAlpha(bounds.left, bounds.top,
                            bounds.right, bounds.bottom, SURFACE_ALPHA);
                    try {
                        background.draw(canvas);
                    } finally {
                        canvas.restoreToCount(save);
                    }
                }
            } else {
                clearBlur();
                background.draw(canvas);
            }
            if (drawRim) {
                if (mRimPainter == null) {
                    mRimPainter = new GraphiumGlassRimPainter();
                }
                mRimPainter.draw(
                        canvas,
                        mCustomizationState.rim,
                        mView.getResources().getDisplayMetrics().density,
                        surfaceBounds.left,
                        surfaceBounds.top,
                        surfaceBounds.right,
                        surfaceBounds.bottom,
                        cornerRadius,
                        cornerRadii,
                        background.getAlpha());
            } else {
                mRimPainter = null;
            }
        }

        private void clearBlur() {
            if (mBlur != null) {
                mBlur.setBlurRadius(0);
                mBlur = null;
            }
            mBlurRoot = null;
            mActiveRenderers.remove(this);
        }

        public void clear() {
            clearBlur();
            mRimPainter = null;
        }
    }
}
