package com.android.server.automation;

import android.app.ActivityManager;
import android.app.automation.AutomationErrorCodes;
import android.app.automation.AutomationResult;
import android.app.automation.AutomationRule;
import android.app.automation.AutomationTypeDescriptor;
import android.app.automation.IAutomationCallback;
import android.app.automation.IAutomationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Slog;
import android.util.SparseArray;

import com.android.internal.util.DumpUtils;
import com.android.server.SystemService;
import com.android.server.automation.action.AutomationActionRegistry;
import com.android.server.automation.action.AutomationActionRunner;
import com.android.server.automation.action.AutomationBroadcastActionExecutor;
import com.android.server.automation.action.AutomationBrightnessActionExecutor;
import com.android.server.automation.action.AutomationDndActionExecutor;
import com.android.server.automation.action.AutomationLaunchAppActionExecutor;
import com.android.server.automation.action.AutomationRingerModeActionExecutor;
import com.android.server.automation.action.AutomationVolumeActionExecutor;
import com.android.server.automation.action.AutomationWifiActionExecutor;
import com.android.server.automation.condition.AutomationAirplaneModeConditionEvaluator;
import com.android.server.automation.condition.AutomationBatteryLevelConditionEvaluator;
import com.android.server.automation.condition.AutomationCallStateConditionEvaluator;
import com.android.server.automation.condition.AutomationChargingConditionEvaluator;
import com.android.server.automation.condition.AutomationConditionGroupEvaluator;
import com.android.server.automation.condition.AutomationConditionRegistry;
import com.android.server.automation.condition.AutomationForegroundAppConditionEvaluator;
import com.android.server.automation.condition.AutomationTimeWindowConditionEvaluator;
import com.android.server.automation.condition.AutomationWifiConditionEvaluator;
import com.android.server.automation.trigger.AutomationBatteryTriggerMonitor;
import com.android.server.automation.trigger.AutomationBluetoothTriggerMonitor;
import com.android.server.automation.trigger.AutomationHeadsetTriggerMonitor;
import com.android.server.automation.trigger.AutomationLocationTriggerMonitor;
import com.android.server.automation.trigger.AutomationPackageTriggerMonitor;
import com.android.server.automation.trigger.AutomationScreenStateTriggerMonitor;
import com.android.server.automation.trigger.AutomationTimeTriggerMonitor;
import com.android.server.automation.trigger.AutomationTriggerRegistry;
import com.android.server.automation.trigger.AutomationWifiTriggerMonitor;
import com.android.server.automation.trigger.AutomationScreenUnlockTriggerMonitor;
import com.android.server.automation.trigger.AutomationBootTriggerMonitor;
import com.android.server.automation.trigger.AutomationBatterySaverTriggerMonitor;
import com.android.server.automation.trigger.AutomationDarkModeTriggerMonitor;
import com.android.server.automation.trigger.AutomationRingerModeTriggerMonitor;
import com.android.server.automation.trigger.AutomationVolumeTriggerMonitor;
import com.android.server.automation.trigger.AutomationFlashlightTriggerMonitor;
import com.android.server.automation.trigger.AutomationBrightnessTriggerMonitor;
import com.android.server.automation.trigger.AutomationMobileDataTriggerMonitor;
import com.android.server.automation.trigger.AutomationWifiStateTriggerMonitor;
import com.android.server.automation.trigger.AutomationBluetoothStateTriggerMonitor;
import com.android.server.automation.trigger.AutomationAirplaneModeTriggerMonitor;
import com.android.server.automation.trigger.AutomationHotspotTriggerMonitor;
import com.android.server.automation.trigger.AutomationCallTriggerMonitor;
import com.android.server.automation.trigger.AutomationSmsReceivedTriggerMonitor;
import com.android.server.automation.trigger.AutomationAlarmTriggerMonitor;
import com.android.server.automation.trigger.AutomationNetworkTypeTriggerMonitor;
import com.android.server.automation.trigger.AutomationNotificationTriggerMonitor;
import com.android.server.automation.trigger.AutomationWifiSignalTriggerMonitor;
import com.android.server.automation.trigger.AutomationSmsSentTriggerMonitor;
import com.android.server.automation.trigger.AutomationAppLaunchTriggerMonitor;
import com.android.server.automation.condition.AutomationScreenOnConditionEvaluator;
import com.android.server.automation.condition.AutomationDeviceLockedConditionEvaluator;
import com.android.server.automation.condition.AutomationDarkModeConditionEvaluator;
import com.android.server.automation.condition.AutomationRingerModeConditionEvaluator;
import com.android.server.automation.condition.AutomationBatterySaverConditionEvaluator;
import com.android.server.automation.condition.AutomationBluetoothOnConditionEvaluator;
import com.android.server.automation.condition.AutomationWifiOnConditionEvaluator;
import com.android.server.automation.condition.AutomationMobileDataConditionEvaluator;
import com.android.server.automation.condition.AutomationHotspotConditionEvaluator;
import com.android.server.automation.condition.AutomationHeadsetConditionEvaluator;
import com.android.server.automation.condition.AutomationDndConditionEvaluator;
import com.android.server.automation.condition.AutomationDayOfWeekConditionEvaluator;
import com.android.server.automation.condition.AutomationVolumeLevelConditionEvaluator;
import com.android.server.automation.condition.AutomationAutoBrightnessConditionEvaluator;
import com.android.server.automation.action.AutomationScreenActionExecutor;
import com.android.server.automation.action.AutomationBatterySaverActionExecutor;
import com.android.server.automation.action.AutomationDarkModeActionExecutor;
import com.android.server.automation.action.AutomationFlashlightActionExecutor;
import com.android.server.automation.action.AutomationBrightnessModeActionExecutor;
import com.android.server.automation.action.AutomationMobileDataActionExecutor;
import com.android.server.automation.action.AutomationBluetoothActionExecutor;
import com.android.server.automation.action.AutomationBluetoothDeviceActionExecutor;
import com.android.server.automation.action.AutomationWifiNetworkActionExecutor;
import com.android.server.automation.action.AutomationAirplaneModeActionExecutor;
import com.android.server.automation.action.AutomationHotspotActionExecutor;
import com.android.server.automation.action.AutomationCallActionExecutor;
import com.android.server.automation.action.AutomationSendSmsActionExecutor;
import com.android.server.automation.action.AutomationNotificationActionExecutor;
import com.android.server.automation.action.AutomationVibrateActionExecutor;
import com.android.server.automation.action.AutomationScreenTimeoutActionExecutor;
import com.android.server.automation.action.AutomationAutoRotateActionExecutor;
import com.android.server.automation.action.AutomationLocationActionExecutor;
import com.android.server.automation.action.AutomationMediaActionExecutor;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * System service that stores automation rules and runs them when triggers fire.
 */
public class AutomationManagerService extends SystemService
        implements AutomationRuleEngine.Callback,
                   AutomationUserSwitchHandler.Listener,
                   AutomationPackageCleanupReceiver.Listener {
    private static final String TAG = "AutomationManagerService";
    private static final String PERMISSION = "android.permission.MANAGE_AUTOMATION";

    private final Object mLock = new Object();
    private final SparseArray<AutomationRule> mRules = new SparseArray<>();   // guarded by mLock
    private int mNextRuleId = 1;                                               // guarded by mLock
    private int mCurrentUser = UserHandle.USER_SYSTEM;                         // guarded by mLock
    private volatile boolean mPaused;

    private HandlerThread mThread;
    private Handler mHandler;
    private AutomationAuditLog mAudit;
    private AutomationPermissionChecker mPermissions;
    private AutomationRuleStore mStore;
    private AutomationRuleValidator mValidator;
    private AutomationRuleEngine mEngine;
    private AutomationTriggerRegistry mTriggers;
    private AutomationConditionRegistry mConditions;
    private AutomationActionRegistry mActions;

    private final RemoteCallbackList<IAutomationCallback> mCallbacks = new RemoteCallbackList<>();

    public AutomationManagerService(Context context) {
        super(context);
    }

    @Override
    public void onStart() {
        mThread = new HandlerThread("AutomationService");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());

        Context ctx = getContext();
        mAudit = new AutomationAuditLog();
        mPermissions = new AutomationPermissionChecker(ctx);
        mStore = new AutomationRuleStore();
        mTriggers = new AutomationTriggerRegistry();
        mConditions = new AutomationConditionRegistry();
        mActions = new AutomationActionRegistry();
        registerBuiltIns();

        mValidator = new AutomationRuleValidator(mTriggers, mConditions, mActions, mPermissions);
        AutomationConditionGroupEvaluator evaluator =
                new AutomationConditionGroupEvaluator(ctx, mConditions);
        AutomationActionRunner runner =
                new AutomationActionRunner(ctx, mActions, mAudit, mPermissions);
        mEngine = new AutomationRuleEngine(ctx, mHandler, mTriggers, evaluator, runner, mAudit, this);

        publishBinderService(Context.AUTOMATION_SERVICE, mBinder);
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase == PHASE_BOOT_COMPLETED) {
            mHandler.post(() -> {
                synchronized (mLock) {
                    mCurrentUser = ActivityManager.getCurrentUser();
                }
                loadRulesForCurrentUser();
                new AutomationUserSwitchHandler(getContext(), mHandler, this).register();
                new AutomationPackageCleanupReceiver(getContext(), mHandler, this).register();
            });
        }
    }

    /** One line per built-in type. Add your own types here. */
    private void registerBuiltIns() {
        // Triggers
        mTriggers.register(new AutomationScreenStateTriggerMonitor());
        mTriggers.register(new AutomationWifiTriggerMonitor());
        mTriggers.register(new AutomationBluetoothTriggerMonitor());
        mTriggers.register(new AutomationBatteryTriggerMonitor());
        mTriggers.register(new AutomationTimeTriggerMonitor());
        mTriggers.register(new AutomationPackageTriggerMonitor());
        mTriggers.register(new AutomationLocationTriggerMonitor());
        mTriggers.register(new AutomationHeadsetTriggerMonitor());
        mTriggers.register(new AutomationScreenUnlockTriggerMonitor());
        mTriggers.register(new AutomationBootTriggerMonitor());
        mTriggers.register(new AutomationBatterySaverTriggerMonitor());
        mTriggers.register(new AutomationDarkModeTriggerMonitor());
        mTriggers.register(new AutomationRingerModeTriggerMonitor());
        mTriggers.register(new AutomationVolumeTriggerMonitor());
        mTriggers.register(new AutomationFlashlightTriggerMonitor());
        mTriggers.register(new AutomationBrightnessTriggerMonitor());
        mTriggers.register(new AutomationMobileDataTriggerMonitor());
        mTriggers.register(new AutomationWifiStateTriggerMonitor());
        mTriggers.register(new AutomationBluetoothStateTriggerMonitor());
        mTriggers.register(new AutomationAirplaneModeTriggerMonitor());
        mTriggers.register(new AutomationHotspotTriggerMonitor());
        mTriggers.register(new AutomationCallTriggerMonitor());
        mTriggers.register(new AutomationSmsReceivedTriggerMonitor());
        mTriggers.register(new AutomationSmsSentTriggerMonitor());
        mTriggers.register(new AutomationAppLaunchTriggerMonitor());
        mTriggers.register(new AutomationNotificationTriggerMonitor());
        mTriggers.register(new AutomationNetworkTypeTriggerMonitor());
        mTriggers.register(new AutomationWifiSignalTriggerMonitor());
        mTriggers.register(new AutomationAlarmTriggerMonitor());
        // Conditions
        mConditions.register(new AutomationChargingConditionEvaluator());
        mConditions.register(new AutomationTimeWindowConditionEvaluator());
        mConditions.register(new AutomationWifiConditionEvaluator());
        mConditions.register(new AutomationForegroundAppConditionEvaluator());
        mConditions.register(new AutomationCallStateConditionEvaluator());
        mConditions.register(new AutomationBatteryLevelConditionEvaluator());
        mConditions.register(new AutomationAirplaneModeConditionEvaluator());
        mConditions.register(new AutomationScreenOnConditionEvaluator());
        mConditions.register(new AutomationDeviceLockedConditionEvaluator());
        mConditions.register(new AutomationDarkModeConditionEvaluator());
        mConditions.register(new AutomationRingerModeConditionEvaluator());
        mConditions.register(new AutomationBatterySaverConditionEvaluator());
        mConditions.register(new AutomationBluetoothOnConditionEvaluator());
        mConditions.register(new AutomationWifiOnConditionEvaluator());
        mConditions.register(new AutomationMobileDataConditionEvaluator());
        mConditions.register(new AutomationHotspotConditionEvaluator());
        mConditions.register(new AutomationHeadsetConditionEvaluator());
        mConditions.register(new AutomationDndConditionEvaluator());
        mConditions.register(new AutomationDayOfWeekConditionEvaluator());
        mConditions.register(new AutomationVolumeLevelConditionEvaluator());
        mConditions.register(new AutomationAutoBrightnessConditionEvaluator());
        // Actions
        mActions.register(new AutomationWifiActionExecutor());
        mActions.register(new AutomationDndActionExecutor());
        mActions.register(new AutomationLaunchAppActionExecutor());
        mActions.register(new AutomationBroadcastActionExecutor());
        mActions.register(new AutomationBrightnessActionExecutor());
        mActions.register(new AutomationVolumeActionExecutor());
        mActions.register(new AutomationRingerModeActionExecutor());
        mActions.register(new AutomationScreenActionExecutor());
        mActions.register(new AutomationBatterySaverActionExecutor());
        mActions.register(new AutomationDarkModeActionExecutor());
        mActions.register(new AutomationFlashlightActionExecutor());
        mActions.register(new AutomationBrightnessModeActionExecutor());
        mActions.register(new AutomationMobileDataActionExecutor());
        mActions.register(new AutomationBluetoothActionExecutor());
        mActions.register(new AutomationBluetoothDeviceActionExecutor());
        mActions.register(new AutomationWifiNetworkActionExecutor());
        mActions.register(new AutomationAirplaneModeActionExecutor());
        mActions.register(new AutomationHotspotActionExecutor());
        mActions.register(new AutomationCallActionExecutor());
        mActions.register(new AutomationSendSmsActionExecutor());
        mActions.register(new AutomationNotificationActionExecutor());
        mActions.register(new AutomationVibrateActionExecutor());
        mActions.register(new AutomationScreenTimeoutActionExecutor());
        mActions.register(new AutomationAutoRotateActionExecutor());
        mActions.register(new AutomationLocationActionExecutor());
        mActions.register(new AutomationMediaActionExecutor());
    }

    // ------------------------------------------------------------------ state

    private void loadRulesForCurrentUser() {
        synchronized (mLock) {
            mRules.clear();
            int max = 0;
            for (AutomationRule r : mStore.load(mCurrentUser)) {
                mRules.put(r.id, r);
                max = Math.max(max, r.id);
            }
            mNextRuleId = max + 1;
        }
        refreshEngine();
    }

    private void refreshEngine() {
        List<AutomationRule> snapshot = new ArrayList<>();
        synchronized (mLock) {
            for (int i = 0; i < mRules.size(); i++) snapshot.add(mRules.valueAt(i));
        }
        mEngine.setRules(snapshot);
    }

    private void persistLocked() {
        List<AutomationRule> list = new ArrayList<>();
        for (int i = 0; i < mRules.size(); i++) list.add(mRules.valueAt(i));
        mStore.save(mCurrentUser, list);
    }

    private int countOwnedLocked(int uid) {
        int n = 0;
        for (int i = 0; i < mRules.size(); i++) if (mRules.valueAt(i).ownerUid == uid) n++;
        return n;
    }

    // ----------------------------------------------- listener implementations

    @Override
    public void onUserSwitched(int userId) {
        synchronized (mLock) {
            mCurrentUser = userId;
        }
        loadRulesForCurrentUser();
    }

    @Override
    public void onPackageRemoved(String packageName, int uid) {
        boolean changed = false;
        synchronized (mLock) {
            for (int i = 0; i < mRules.size(); i++) {
                AutomationRule r = mRules.valueAt(i);
                if (r.enabled && r.ownerUid == uid && packageName.equals(r.ownerPackage)) {
                    r.enabled = false;
                    changed = true;
                    mAudit.add(r.id, "DISABLED", "owner package removed: " + packageName);
                }
            }
            if (changed) persistLocked();
        }
        if (changed) refreshEngine();
    }

    private interface CallbackAction {
        void run(IAutomationCallback cb) throws RemoteException;
    }

    private void dispatch(AutomationRule rule, CallbackAction action) {
        int n = mCallbacks.beginBroadcast();
        try {
            for (int i = 0; i < n; i++) {
                int uid = (Integer) mCallbacks.getBroadcastCookie(i);
                if (uid == rule.ownerUid || mPermissions.isSystemUid(uid)) {
                    try {
                        action.run(mCallbacks.getBroadcastItem(i));
                    } catch (RemoteException e) {
                        // dead callback is removed by RemoteCallbackList
                    }
                }
            }
        } finally {
            mCallbacks.finishBroadcast();
        }
    }

    @Override
    public void onRuleExecuted(AutomationRule rule, AutomationResult result) {
        if (rule.scheduleMode == AutomationRule.SCHEDULE_ONCE) {
            // A one-time rule has done its job: switch it off (the user can turn it on again).
            synchronized (mLock) {
                AutomationRule stored = mRules.get(rule.id);
                if (stored != null && stored.enabled) {
                    stored.enabled = false;
                    persistLocked();
                }
            }
            mAudit.add(rule.id, "DISABLED", "one-time rule ran");
            mHandler.post(this::refreshEngine);
        }
        dispatch(rule, cb -> cb.onRuleExecuted(rule.id, result));
        notifyDynamicIslandRuleExecuted(rule, result);
    }

    private void notifyDynamicIslandRuleExecuted(AutomationRule rule, AutomationResult result) {
        final long token = Binder.clearCallingIdentity();
        try {
            Intent intent = new Intent(
                    "com.android.systemui.dynamicisland.ACTION_AUTOMATION_EXECUTED");
            intent.setPackage("com.android.systemui");
            intent.putExtra("rule_id", rule.id);
            intent.putExtra("rule_name", rule.name);
            intent.putExtra("success", result != null && result.success);
            if (result != null && result.message != null) {
                intent.putExtra("message", result.message);
            }
            getContext().sendBroadcastAsUser(intent, UserHandle.CURRENT,
                    android.Manifest.permission.STATUS_BAR_SERVICE);
        } catch (Throwable t) {
            Slog.w(TAG, "Unable to notify Dynamic Island of rule execution", t);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    public void onRuleBlocked(AutomationRule rule, String reason) {
        dispatch(rule, cb -> cb.onRuleBlocked(rule.id, reason));
    }

    // ----------------------------------------------------------------- binder

    private void enforce() {
        getContext().enforceCallingPermission(PERMISSION, TAG);
    }

    /** Returns a failure result if the caller is not in the current user, else null. */
    private AutomationResult checkUser() {
        int uid = Binder.getCallingUid();
        synchronized (mLock) {
            if (UserHandle.getUserId(uid) != mCurrentUser && !mPermissions.isSystemUid(uid)) {
                return AutomationResult.failure(AutomationErrorCodes.NOT_CURRENT_USER,
                        "caller is not in the current user");
            }
        }
        return null;
    }

    private final IAutomationManager.Stub mBinder = new IAutomationManager.Stub() {
        @Override
        public AutomationResult registerRule(AutomationRule rule) {
            enforce();
            AutomationResult bad = checkUser();
            if (bad != null) return bad;
            final int uid = Binder.getCallingUid();
            final String pkg = mPermissions.getPackage(uid);
            if (pkg == null) {
                return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED, "unknown caller");
            }
            int id;
            synchronized (mLock) {
                AutomationResult v = mValidator.validate(rule, uid, pkg, countOwnedLocked(uid));
                if (!v.success) return v;
                id = mNextRuleId++;
                rule.id = id;
                rule.ownerUid = uid;
                rule.ownerPackage = pkg;
                rule.createdTime = System.currentTimeMillis();
                mRules.put(id, rule);
                persistLocked();
            }
            mAudit.add(id, "REGISTERED", rule.name);
            mHandler.post(AutomationManagerService.this::refreshEngine);
            return AutomationResult.success(id);
        }

        @Override
        public AutomationResult updateRule(AutomationRule rule) {
            enforce();
            AutomationResult bad = checkUser();
            if (bad != null) return bad;
            final int uid = Binder.getCallingUid();
            synchronized (mLock) {
                AutomationRule old = mRules.get(rule.id);
                if (old == null) {
                    return AutomationResult.failure(AutomationErrorCodes.NOT_FOUND, "no such rule");
                }
                if (!mPermissions.canAccessRule(old, uid)) {
                    return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED, "not the owner");
                }
                AutomationResult v = mValidator.validate(rule, old.ownerUid, old.ownerPackage, 0);
                if (!v.success) return v;
                rule.ownerUid = old.ownerUid;
                rule.ownerPackage = old.ownerPackage;
                rule.createdTime = old.createdTime;
                mRules.put(rule.id, rule);
                persistLocked();
            }
            mAudit.add(rule.id, "UPDATED", rule.name);
            mHandler.post(AutomationManagerService.this::refreshEngine);
            return AutomationResult.success(rule.id);
        }

        @Override
        public AutomationResult removeRule(int ruleId) {
            enforce();
            AutomationResult bad = checkUser();
            if (bad != null) return bad;
            final int uid = Binder.getCallingUid();
            synchronized (mLock) {
                AutomationRule old = mRules.get(ruleId);
                if (old == null) {
                    return AutomationResult.failure(AutomationErrorCodes.NOT_FOUND, "no such rule");
                }
                if (!mPermissions.canAccessRule(old, uid)) {
                    return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED, "not the owner");
                }
                mRules.remove(ruleId);
                persistLocked();
            }
            mAudit.add(ruleId, "REMOVED", "");
            mHandler.post(AutomationManagerService.this::refreshEngine);
            return AutomationResult.success(ruleId);
        }

        @Override
        public AutomationResult setRuleEnabled(int ruleId, boolean enabled) {
            enforce();
            AutomationResult bad = checkUser();
            if (bad != null) return bad;
            final int uid = Binder.getCallingUid();
            synchronized (mLock) {
                AutomationRule old = mRules.get(ruleId);
                if (old == null) {
                    return AutomationResult.failure(AutomationErrorCodes.NOT_FOUND, "no such rule");
                }
                if (!mPermissions.canAccessRule(old, uid)) {
                    return AutomationResult.failure(AutomationErrorCodes.PERMISSION_DENIED, "not the owner");
                }
                old.enabled = enabled;
                persistLocked();
            }
            mAudit.add(ruleId, enabled ? "ENABLED" : "DISABLED", "");
            mHandler.post(AutomationManagerService.this::refreshEngine);
            return AutomationResult.success(ruleId);
        }

        @Override
        public List<AutomationRule> getRules() {
            enforce();
            final int uid = Binder.getCallingUid();
            List<AutomationRule> out = new ArrayList<>();
            synchronized (mLock) {
                for (int i = 0; i < mRules.size(); i++) {
                    AutomationRule r = mRules.valueAt(i);
                    if (mPermissions.canAccessRule(r, uid)) out.add(r);
                }
            }
            return out;
        }

        @Override
        public AutomationRule getRule(int ruleId) {
            enforce();
            final int uid = Binder.getCallingUid();
            synchronized (mLock) {
                AutomationRule r = mRules.get(ruleId);
                return (r != null && mPermissions.canAccessRule(r, uid)) ? r : null;
            }
        }

        @Override
        public List<AutomationTypeDescriptor> getAvailableTypes() {
            enforce();
            List<AutomationTypeDescriptor> out = new ArrayList<>();
            out.addAll(mTriggers.getDescriptors());
            out.addAll(mConditions.getDescriptors());
            out.addAll(mActions.getDescriptors());
            return out;
        }

        @Override
        public List<String> getRuleHistory(int ruleId) {
            enforce();
            final int uid = Binder.getCallingUid();
            synchronized (mLock) {
                AutomationRule r = mRules.get(ruleId);
                if (r == null || !mPermissions.canAccessRule(r, uid)) return new ArrayList<>();
            }
            return mAudit.getForRule(ruleId);
        }

        @Override
        public void setGlobalPaused(boolean paused) {
            enforce();
            if (!mPermissions.isPrivilegedCaller(Binder.getCallingUid())) {
                throw new SecurityException("Only system or the Automation app may pause automation");
            }
            mPaused = paused;
            mAudit.add(0, paused ? "PAUSED" : "RESUMED", "global");
            mHandler.post(() -> mEngine.setPaused(paused));
        }

        @Override
        public boolean isGlobalPaused() {
            enforce();
            return mPaused;
        }

        @Override
        public void registerCallback(IAutomationCallback callback) {
            enforce();
            if (callback != null) mCallbacks.register(callback, Binder.getCallingUid());
        }

        @Override
        public void unregisterCallback(IAutomationCallback callback) {
            enforce();
            if (callback != null) mCallbacks.unregister(callback);
        }

        @Override
        protected void dump(FileDescriptor fd, PrintWriter pw, String[] args) {
            if (!DumpUtils.checkDumpPermission(getContext(), TAG, pw)) return;
            synchronized (mLock) {
                pw.println("Automation: paused=" + mPaused + " user=" + mCurrentUser
                        + " rules=" + mRules.size());
                for (int i = 0; i < mRules.size(); i++) {
                    AutomationRule r = mRules.valueAt(i);
                    pw.println("  rule#" + r.id + " '" + r.name + "' enabled=" + r.enabled
                            + " owner=" + r.ownerPackage + " triggers=" + r.triggers.size()
                            + " actions=" + r.actions.size());
                }
            }
            pw.println("Registered triggers:   " + mTriggers.getDescriptors().size());
            pw.println("Registered conditions: " + mConditions.getDescriptors().size());
            pw.println("Registered actions:    " + mActions.getDescriptors().size());
            for (AutomationTypeDescriptor d : mTriggers.getDescriptors()) pw.println("  T " + d.type);
            for (AutomationTypeDescriptor d : mConditions.getDescriptors()) pw.println("  C " + d.type);
            for (AutomationTypeDescriptor d : mActions.getDescriptors()) pw.println("  A " + d.type);
            pw.println("Audit log:");
            mAudit.dump(pw);
        }
    };
}
