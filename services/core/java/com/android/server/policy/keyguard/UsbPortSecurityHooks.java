package com.android.server.policy.keyguard;

import android.annotation.Nullable;
import android.Manifest;
import android.app.ActivityThread;
import android.app.AlarmManager;
import android.database.ContentObserver;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.provider.Settings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.ext.settings.UsbPortSecurity;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbPort;
import android.hardware.usb.UsbPortStatus;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.util.ArraySet;
import android.util.Log;
import android.util.Slog;

import com.android.internal.R;
import com.android.server.ext.SystemErrorNotification;
import com.android.server.utils.Slogf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;

public class UsbPortSecurityHooks {
    private static final String TAG = UsbPortSecurityHooks.class.getSimpleName();
    @Nullable
    private static UsbPortSecurityHooks INSTANCE;

    private final Context context;
    private final Handler handler;
    private final UsbManager usbManager;

    private UsbPortSecurityHooks(Context ctx) {
        this.context = ctx;
        // use a dedicated thread to guarantee that the callbacks do not stall
        var ht = new HandlerThread(TAG);
        ht.start();
        this.handler = ht.getThreadHandler();
        this.usbManager = Objects.requireNonNull(ctx.getSystemService(UsbManager.class));
    }

    private static volatile int isSupportedCached;

    public static boolean isSupported() {
        return isSupported(ActivityThread.currentSystemContext());
    }

    public static boolean isSupported(Context ctx) {
        int cache = isSupportedCached;
        if (cache != 0) {
            return cache > 0;
        }

        boolean res = ctx.getResources().getBoolean(R.bool.config_usbPortSecuritySupported);
        isSupportedCached = res ? 1 : -1;
        return res;
    }

    public static void setInitialMode(Context ctx) {
        if (!isSupported(ctx)) {
            return;
        }

        int initialMode = UsbPortSecurity.MODE_SETTING.get();
        Slogf.d(TAG, "initial value of persist.security.usb_mode: %d", initialMode);

        switch (initialMode) {
            case UsbPortSecurity.MODE_CHARGING_ONLY:
            case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED:
                setSecurityStateForAllPortsInner(ctx, PortSecurityState.CHARGING_ONLY_IMMEDIATE);
                break;
            case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU:
            case UsbPortSecurity.MODE_ALL_PORTS_ENABLED:
                setSecurityStateForAllPortsInner(ctx, PortSecurityState.PORTS_ENABLED);
                break;
        }
    }

    public static void init(Context ctx) {
        if (!isSupported(ctx)) {
            return;
        }

        var i = new UsbPortSecurityHooks(ctx);

        synchronized (pendingCallbacks) {
            INSTANCE = i;
            for (Runnable cb : pendingCallbacks) {
                Slog.d(TAG, "init: enqueued a pending callback");
                i.handler.post(cb);
            }
            pendingCallbacks.clear();
        }
        i.registerPortChangeReceiver();
        i.registerAutoRevertObserver();
        i.publishMode(UsbPortSecurity.MODE_SETTING.get());
        // Alarms don't survive a reboot, and neither does elapsedRealtime
        i.publishRevertAt(0);
    }

    /**
     * A new auto-revert time applies at once: the running timer of a port that is On is started
     * again with it, or cancelled for "Never".
     */
    void registerAutoRevertObserver() {
        context.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.USBC_PORT_AUTO_REVERT), false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        int mode = UsbPortSecurity.MODE_SETTING.get();
                        if (mode != UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
                            return;
                        }
                        int prev = autoRevertTargetMode >= 0 ? autoRevertTargetMode
                                : UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED;
                        maybeScheduleAutoRevert(prev, mode);
                    }
                }, UserHandle.USER_ALL);
    }

    /**
     * The mode is a system property, which apps cannot observe: mirror it into a global setting
     * so that Settings shows a change at once, also one made by the auto-revert timer.
     */
    private void publishMode(int mode) {
        try {
            Settings.Global.putInt(context.getContentResolver(),
                    Settings.Global.USBC_PORT_MODE_MIRROR, mode);
        } catch (RuntimeException e) {
            Slog.w(TAG, "could not publish the USB-C port mode", e);
        }
    }

    /** For the Quick Settings countdown of the pending auto-revert, 0 if there is none. */
    private void publishRevertAt(long elapsedRealtime) {
        try {
            Settings.Global.putLong(context.getContentResolver(),
                    Settings.Global.USBC_PORT_REVERT_AT, elapsedRealtime);
        } catch (RuntimeException e) {
            Slog.w(TAG, "could not publish the USB-C port auto-revert time", e);
        }
    }

    void registerPortChangeReceiver() {
        var receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Slog.d(TAG, "PortChangeReceiver: " + intent + ", extras " + intent.getExtras().deepCopy());
                UsbPortStatus portStatus = intent.getParcelableExtra(UsbManager.EXTRA_PORT_STATUS,
                        UsbPortStatus.class);
                if (portStatus.isConnected()) {
                    ++usbConnectEventCount;
                    Slog.d(TAG, "usbConnectEventCount: " + usbConnectEventCount);
                } else {
                    if (keyguardDismissedAtLeastOnce && prevKeyguardShowing != null && prevKeyguardShowing.booleanValue()) {
                        int setting = UsbPortSecurity.MODE_SETTING.get();
                        if (setting == UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU || setting == UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED) {
                            if (!isAnyUsbPortConnected()) {
                                Slog.d(TAG, "keyguard is showing and there's no longer any connected USB devices, issuing the CHARGING_ONLY_IMMEDIATE command");
                                // In some cases, the CHARGING_ONLY_IMMEDIATE command provides extra
                                // protections compared to the CHARGING_ONLY command that is issued
                                // when the device becomes locked
                                setSecurityStateForAllPorts(PortSecurityState.CHARGING_ONLY_IMMEDIATE);
                            }
                        }
                    }
                }
            }
        };
        var filter = new IntentFilter(UsbManager.ACTION_USB_PORT_CHANGED);
        context.registerReceiver(receiver, filter, null, handler);
    }

    private ArraySet<String> halEnabledPorts = new ArraySet<>();
    private ArraySet<String> halDisabledPorts = new ArraySet<>();

    // implementation of the standard android.hardware.usb.IUsb.enableUsbDataSignal() API
    public static boolean onHalEnableUsbDataSignal(String portName, boolean enable,
            android.hardware.usb.IUsbOperationInternal callback) {
        if (!isSupported()) {
            return false;
        }
        Slog.d(TAG, "onHalEnableUsbDataSignal: portName: " + portName + ", enable: " + enable);

        if (INSTANCE == null) {
            throw new IllegalStateException("UsbPortSecurityHooks is not initialized");
        }

        INSTANCE.handler.post(() -> {
            INSTANCE.onHalEnableUsbDataSignalInner(portName, enable);
            try {
                callback.onOperationComplete(android.hardware.usb.UsbOperationInternal.USB_OPERATION_SUCCESS);
            } catch (RemoteException e) {
                Slog.w(TAG, "onHalEnableUsbDataSignal", e);
            }
        });
        return true;
    }

    public void onHalEnableUsbDataSignalInner(String portName, boolean enable) {
        Slog.d(TAG, "onHalEnableUsbDataSignalInner: portName: " + portName + ", enable: " + enable);

        if (enable) {
            if (!halDisabledPorts.remove(portName)) {
                Slog.d(TAG, "port not found in halDisabledPorts");
            }
            if (!halEnabledPorts.add(portName)) {
                Slog.d(TAG, "port already in halEnabledPorts");
            }
        } else {
            if (!halEnabledPorts.remove(portName)) {
                Slog.d(TAG, "port not found in halEnabledPorts");
            }
            if (!halDisabledPorts.add(portName)) {
                Slog.d(TAG, "port already in halDisabledPorts");
            }
        }

        Slog.d(TAG, "halDisabledPorts: " + Arrays.toString(halDisabledPorts.toArray()) + ", halEnabledPorts: " + Arrays.toString(halEnabledPorts.toArray()));

        int setting = UsbPortSecurity.MODE_SETTING.get();

        if (!halDisabledPorts.isEmpty()) {
            switch (setting) {
                case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED:
                case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU:
                case UsbPortSecurity.MODE_ALL_PORTS_ENABLED:
                    setSecurityStateForAllPorts(PortSecurityState.CHARGING_ONLY_IMMEDIATE);
                    break;
            }
        } else {
            switch (setting) {
                case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED:
                case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU:
                    if (prevKeyguardShowing != null && !prevKeyguardShowing.booleanValue()) {
                        setSecurityStateForAllPorts(PortSecurityState.PORTS_ENABLED);
                    }
                    break;
                case UsbPortSecurity.MODE_ALL_PORTS_ENABLED:
                    setSecurityStateForAllPorts(PortSecurityState.PORTS_ENABLED);
                    break;
            }
        }
    }

    private static final ArrayList<Runnable> pendingCallbacks = new ArrayList<>();

    public static void onKeyguardShowingStateChanged(Context ctx, boolean showing, int userId) {
        if (!isSupported(ctx)) {
            return;
        }

        UsbPortSecurityHooks instance;
        synchronized (pendingCallbacks) {
            instance = INSTANCE;
            if (instance == null) {
                // UsbService hasn't completed initialization yet, delay the callback until then
                Slog.d(TAG, "onKeyguardShowingStateChanged: adding pending callback: showing: " + showing + " userId " + userId);
                pendingCallbacks.add(() -> onKeyguardShowingStateChanged(ctx, showing, userId));
                return;
            }
        }

        instance.handler.post(() -> instance.onKeyguardShowingStateChangedInner(ctx, showing, userId));
    }

    private boolean keyguardDismissedAtLeastOnce;
    private Boolean prevKeyguardShowing; // intentionally using boxed boolean to have a null value
    private long keyguardShowingChangeCount;

    private int usbConnectEventCountBeforeLocked;
    private int usbConnectEventCount;

    void onKeyguardShowingStateChangedInner(Context ctx, boolean showing, int userId) {
        int setting = UsbPortSecurity.MODE_SETTING.get();

        Slog.d(TAG, "onKeyguardShowingStateChanged, showing " + showing + ", userId " + userId
                + ", modeSetting " + setting);

        Boolean showingB = Boolean.valueOf(showing);
        if (prevKeyguardShowing == showingB) {
            Slog.d(TAG, "onKeyguardShowingStateChangedInner: duplicate callback, ignoring");
            return;
        }
        prevKeyguardShowing = showingB;
        ++keyguardShowingChangeCount;

        if (setting == UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED
              || (keyguardDismissedAtLeastOnce && setting == UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU))
        {
            if (showing) {
                setSecurityStateForAllPorts(PortSecurityState.CHARGING_ONLY);
                usbConnectEventCountBeforeLocked = usbConnectEventCount;
            } else {
                boolean forceReconnect = false;
                if (!keyguardDismissedAtLeastOnce) {
                    for (UsbPort port : usbManager.getPorts()) {
                        UsbPortStatus s = port.getStatus();
                        if (s == null || s.isConnected()) {
                            // at boot-time, "port connected" event might not be delivered if the
                            // event fires before UsbService is initialized, which breaks the
                            // usbConnectEventCountBeforeLocked check below
                            forceReconnect = true;
                            break;
                        }
                    }
                }

                if (!forceReconnect && usbConnectEventCountBeforeLocked == usbConnectEventCount) {
                    setSecurityStateForAllPorts(PortSecurityState.PORTS_ENABLED);
                } else {
                    // Turn USB ports off and on to trigger reconnection of devices that were connected
                    // in charging-only state. Simply enabling the data path is not enough in some
                    // advanced scenarios, e.g. when port alt mode or port role switching are used.
                    Slog.d(TAG, "toggling USB ports");
                    setSecurityStateForAllPorts(PortSecurityState.PORTS_DISABLED);
                    final long curShowingChangeCount = keyguardShowingChangeCount;
                    final long delayMs = 1500;
                    handler.postDelayed(() -> {
                        if (keyguardShowingChangeCount == curShowingChangeCount) {
                            setSecurityStateForAllPorts(PortSecurityState.PORTS_ENABLED);
                        } else {
                            Slog.d(TAG, "showingChangeCount changed, skipping delayed enable");
                        }
                    }, delayMs);
                }
            }
        }

        if (userId == UserHandle.USER_SYSTEM && !showing) {
            keyguardDismissedAtLeastOnce = true;
        }

        if (!showing && pendingUpdate != NO_PENDING_UPDATE) {
            int pending = pendingUpdate;
            updateSettingInner(pending);   // clears the pending update
        }

        if (!bootAutoRevertChecked) {
            bootAutoRevertChecked = true;
            // the port was left on before reboot, start the auto-revert timer again
            if (setting == UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
                maybeScheduleAutoRevert(UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED, setting);
            }
        }
    }

    // Reminder that the USB-C port is fully enabled: while it is (and no auto-revert timeout is
    // set) a notification is posted every hour, and removed when the mode changes.
    private static final String ACTION_USB_PORT_SECURITY_SETTINGS =
            "android.settings.USB_PORT_SECURITY";
    private static final long USB_PORT_REMINDER_INTERVAL_MS = 60 * 60 * 1000L;
    private static final String USB_PORT_REMINDER_CHANNEL = "usb_port_protection_reminder";
    private static final int USB_PORT_REMINDER_NOTIF_ID = 0x75b0;
    private final AlarmManager.OnAlarmListener reminderListener = this::showProtectionReminder;
    // AlarmManager logs a warning when asked to cancel a listener that has no pending alarm, so
    // remember whether one is pending (handler thread only).
    private boolean reminderPending;
    private boolean autoRevertPending;

    // Called on the handler thread.
    private void updateProtectionReminder(int newValue, boolean autoRevertScheduled) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (reminderPending) {
            am.cancel(reminderListener);
            reminderPending = false;
        }
        var nm = context.getSystemService(NotificationManager.class);
        nm.cancelAsUser(TAG, USB_PORT_REMINDER_NOTIF_ID, UserHandle.ALL);
        if (newValue == UsbPortSecurity.MODE_ALL_PORTS_ENABLED && !autoRevertScheduled) {
            am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime()
                    + USB_PORT_REMINDER_INTERVAL_MS, TAG, reminderListener, handler);
            reminderPending = true;
        }
    }

    // Runs on the handler thread when the reminder alarm fires.
    private void showProtectionReminder() {
        reminderPending = false;
        if (UsbPortSecurity.MODE_SETTING.get() != UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
            return;
        }
        var nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(USB_PORT_REMINDER_CHANNEL,
                context.getString(R.string.usb_port_reminder_channel),
                NotificationManager.IMPORTANCE_DEFAULT));
        // Opens the USB-C port setting itself (Settings: UsbPortSecurityActivity)
        var intent = new Intent(ACTION_USB_PORT_SECURITY_SETTINGS)
                .setPackage("com.android.settings")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        var pi = PendingIntent.getActivityAsUser(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT, null,
                UserHandle.CURRENT);
        var notif = new Notification.Builder(context, USB_PORT_REMINDER_CHANNEL)
                .setSmallIcon(R.drawable.ic_usb_48dp)
                .setContentTitle(context.getString(R.string.usb_port_reminder_title))
                .setContentText(context.getString(R.string.usb_port_reminder_text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        nm.notifyAsUser(TAG, USB_PORT_REMINDER_NOTIF_ID, notif, UserHandle.ALL);
        // Remind again later if the port is still fully enabled.
        context.getSystemService(AlarmManager.class).set(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + USB_PORT_REMINDER_INTERVAL_MS, TAG,
                reminderListener, handler);
        reminderPending = true;
    }

    private boolean bootAutoRevertChecked;
    private int autoRevertTargetMode = -1;
    private final AlarmManager.OnAlarmListener autoRevertListener = this::autoRevert;

    // Called on the handler thread. When the port is turned fully on and the auto-revert timeout
    // is set, switch it back to the previous mode once the timeout expires.
    private void maybeScheduleAutoRevert(int prevValue, int newValue) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (autoRevertPending) {
            am.cancel(autoRevertListener);
            autoRevertPending = false;
        }
        autoRevertTargetMode = -1;
        publishRevertAt(0);

        if (newValue != UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
            updateProtectionReminder(newValue, false);
            return;
        }
        int timeout = UsbPortSecurity.AUTO_REVERT_TIMEOUT.get(context);
        if (timeout <= 0) {
            updateProtectionReminder(newValue, false);
            return;
        }
        updateProtectionReminder(newValue, true);
        autoRevertTargetMode = prevValue != UsbPortSecurity.MODE_ALL_PORTS_ENABLED
                ? prevValue : UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED;
        Slogf.d(TAG, "scheduling auto-revert to mode %d in %d ms", autoRevertTargetMode, timeout);
        long revertAt = SystemClock.elapsedRealtime() + timeout;
        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, revertAt, TAG, autoRevertListener, handler);
        autoRevertPending = true;
        publishRevertAt(revertAt);
    }

    private void autoRevert() {
        autoRevertPending = false;
        publishRevertAt(0);
        int target = autoRevertTargetMode;
        autoRevertTargetMode = -1;
        if (target < 0 || UsbPortSecurity.MODE_SETTING.get() != UsbPortSecurity.MODE_ALL_PORTS_ENABLED) {
            return;
        }
        Slogf.d(TAG, "auto-revert: switching USB-C port to mode %d", target);
        UsbPortSecurity.MODE_SETTING.put(target);
        publishMode(target);

        // Unlike updateSettingInner(), this can run while the device is locked. Apply the state
        // that the new mode would have produced when the device got locked.
        boolean locked = !Boolean.FALSE.equals(prevKeyguardShowing);
        switch (target) {
            case UsbPortSecurity.MODE_ALL_PORTS_DISABLED ->
                    setSecurityStateForAllPorts(PortSecurityState.PORTS_DISABLED);
            case UsbPortSecurity.MODE_CHARGING_ONLY ->
                    setSecurityStateForAllPorts(PortSecurityState.CHARGING_ONLY_IMMEDIATE);
            case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED,
                 UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU -> {
                boolean applies = target == UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED
                        || keyguardDismissedAtLeastOnce;
                if (locked && applies) {
                    setSecurityStateForAllPorts(PortSecurityState.CHARGING_ONLY);
                    usbConnectEventCountBeforeLocked = usbConnectEventCount;
                }
                // when unlocked, the ports stay enabled until the next lock, as usual
            }
            default -> Slogf.w(TAG, "auto-revert: unexpected target mode %d", target);
        }
    }

    private interface PortSecurityState {
        // disable all ports
        String PORTS_DISABLED = "ports_disabled";
        // immediately disables USB data path and disables alt modes on subsequent connections
        String CHARGING_ONLY_IMMEDIATE = "charging-only_immediate";
        // applies after port disconnect if it's currently connected
        String CHARGING_ONLY = "charging-only";
        String PORTS_ENABLED = "ports_enabled";
    }

    private void setSecurityStateForAllPorts(String state) {
        if (!handler.getLooper().isCurrentThread()) {
            throw new IllegalStateException("setSecurityStateForAllPorts() must be called on the handler thread");
        }

        if (PortSecurityState.PORTS_ENABLED.equals(state) && !halDisabledPorts.isEmpty()) {
            Slogf.d(TAG, "setSecurityStateForAllPorts: ignoring enable request since halDisabledPorts is %s", Arrays.toString(halDisabledPorts.toArray()));
            return;
        }

        setSecurityStateForAllPortsInner(context, state);
    }

    private static void setSecurityStateForAllPortsInner(Context ctx, String state) {
        Slog.d(TAG, "setSecurityStateForAllPorts: " + state);

        setDenyNewUsb2(ctx, !state.equals(PortSecurityState.PORTS_ENABLED));

        try {
            SystemProperties.set("sys.port_security_mode", state);
        } catch (RuntimeException e) {
            showErrorNotif(ctx, Log.getStackTraceString(e));
        }
    }

    private static void setDenyNewUsb2(Context ctx, boolean enabled) {
        String prop = "security.deny_new_usb2";
        String val = enabled ? "1" : "0";
        try {
            SystemProperties.set(prop, val);
            Slog.d(TAG, "set " + prop + " to " + val);
        } catch (RuntimeException e) {
            String msg = "unable to set " + prop + " to " + val + ":\n" + Log.getStackTraceString(e);
            showErrorNotif(ctx, msg);
        }
    }

    public static void updateSetting(int newValue) {
        int callingUid = Binder.getCallingUid();
        if (callingUid != Process.SYSTEM_UID && callingUid != Process.SHELL_UID
                && !isCallerSystemUi()) {
            throw new SecurityException("only system, shell and SystemUI are allowed to call updatePortSecuritySetting()");
        }

        Slogf.d(TAG, "updateSetting: %d", newValue);

        UsbPortSecurityHooks instance = INSTANCE;
        if (instance == null) {
            throw new IllegalStateException("no UsbPortSecurityHooks instance");
        }
        instance.handler.post(() -> instance.updateSettingInner(newValue));
    }

    // SystemUI (the USB-C port Quick Settings tile) holds STATUS_BAR_SERVICE, which is a
    // signature permission
    private static boolean isCallerSystemUi() {
        Context ctx = ActivityThread.currentSystemContext();
        return ctx.checkCallingPermission(Manifest.permission.STATUS_BAR_SERVICE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static final int NO_PENDING_UPDATE = Integer.MIN_VALUE;
    private static final long PENDING_UPDATE_TIMEOUT_MS = 5000;
    private int pendingUpdate = NO_PENDING_UPDATE;
    private final Runnable dropPendingUpdate = () -> {
        if (pendingUpdate != NO_PENDING_UPDATE) {
            Slog.e(TAG, "keyguard was not dismissed in time, dropping the update of the port mode");
            pendingUpdate = NO_PENDING_UPDATE;
        }
    };

    /**
     * Whether the keyguard is showing. The state reported by KeyguardServiceDelegate is unknown
     * (null) until its first change, e.g. on a device without a screen lock that was never locked
     * since boot: then ask the keyguard itself instead of treating it as showing and dropping the
     * request after the timeout.
     */
    private boolean isKeyguardShowingNow() {
        if (prevKeyguardShowing != null) {
            return prevKeyguardShowing.booleanValue();
        }
        var km = context.getSystemService(android.app.KeyguardManager.class);
        if (km == null) {
            return true;
        }
        long token = Binder.clearCallingIdentity();
        try {
            return km.isKeyguardLocked();
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private void updateSettingInner(int newValue) {
        if (isKeyguardShowingNow()) {
            // Not strictly necessary, but allows to simplify the logic in code that changes port
            // security state below. The Quick Settings tile asks right after the keyguard is
            // dismissed, which can be before this class is told about it: keep the request for a
            // few seconds and apply it as soon as the keyguard is reported as hidden.
            Slog.w(TAG, "keyguard is showing, waiting for it to be dismissed to apply " + newValue);
            pendingUpdate = newValue;
            handler.removeCallbacks(dropPendingUpdate);
            handler.postDelayed(dropPendingUpdate, PENDING_UPDATE_TIMEOUT_MS);
            return;
        }
        pendingUpdate = NO_PENDING_UPDATE;
        handler.removeCallbacks(dropPendingUpdate);

        int prevValue = UsbPortSecurity.MODE_SETTING.get();

        UsbPortSecurity.MODE_SETTING.put(newValue);
        publishMode(newValue);

        maybeScheduleAutoRevert(prevValue, newValue);

        boolean delayStateUpdate = false;

        if (prevValue == UsbPortSecurity.MODE_CHARGING_ONLY && newValue >= UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED) {
            // Turn USB ports off first to trigger reconnection of devices that were connected
            // in charging-only state. Simply enabling the data path is not enough in some
            // advanced scenarios, e.g. when port alt mode or port role switching are used.
            setSecurityStateForAllPorts(PortSecurityState.PORTS_DISABLED);
            delayStateUpdate = true;
        }

        String state = switch (newValue) {
            case UsbPortSecurity.MODE_ALL_PORTS_DISABLED ->
                    PortSecurityState.PORTS_DISABLED;
            case UsbPortSecurity.MODE_CHARGING_ONLY ->
                    PortSecurityState.CHARGING_ONLY_IMMEDIATE;
            case UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED,
                 UsbPortSecurity.MODE_CHARGING_ONLY_WHEN_LOCKED_AFU,
                 UsbPortSecurity.MODE_ALL_PORTS_ENABLED ->
                    PortSecurityState.PORTS_ENABLED;
            default -> throw new IllegalArgumentException(Integer.toString(newValue));
        };

        if (delayStateUpdate) {
            final long curShowingChangeCount = keyguardShowingChangeCount;
            // it's hard to setup a proper callback to avoid this hardcoded delay, would need to
            // modify init and kernel
            final long delayMs = 1500;
            handler.postDelayed(() -> {
                if (keyguardShowingChangeCount == curShowingChangeCount) {
                    setSecurityStateForAllPorts(state);
                } else {
                    Slog.d(TAG, "updateSetting: showingChangeCount changed, skipping delayed state change");
                }
            }, delayMs);
        } else {
            setSecurityStateForAllPorts(state);
        }
    }

    private static void showErrorNotif(Context context, String msg) {
        String type = "error in USB-C port security feature";
        String title = context.getString(R.string.usb_port_security_error_title);
        new SystemErrorNotification(type, title, msg).show(context);
    }

    private boolean isAnyUsbPortConnected() {
        for (UsbPort port : usbManager.getPorts()) {
            UsbPortStatus s = port.getStatus();
            if (s != null && s.isConnected()) {
                return true;
            }
        }
        return false;
    }
}
