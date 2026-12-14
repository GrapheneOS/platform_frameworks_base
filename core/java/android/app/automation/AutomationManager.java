package android.app.automation;

import android.annotation.Hide;
import android.content.Context;
import android.os.RemoteException;
import android.util.ArrayMap;


import java.util.List;

/**
 * Client API for the Automation service. Obtain with
 * {@code context.getSystemService(AutomationManager.class)}.
 * Requires android.permission.MANAGE_AUTOMATION.
 */
@Hide
public final class AutomationManager {
    private final Context mContext;
    private final IAutomationManager mService;
    private final ArrayMap<Listener, IAutomationCallback> mListeners = new ArrayMap<>();

    /** Receives rule execution events (for rules owned by the caller). */
    public interface Listener {
        void onRuleExecuted(int ruleId, AutomationResult result);
        void onRuleBlocked(int ruleId, String reason);
    }

    public AutomationManager(Context context, IAutomationManager service) {
        mContext = context;
        mService = service;
    }

    public AutomationResult registerRule(AutomationRule rule) {
        try { return mService.registerRule(rule); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public AutomationResult updateRule(AutomationRule rule) {
        try { return mService.updateRule(rule); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public AutomationResult removeRule(int ruleId) {
        try { return mService.removeRule(ruleId); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public AutomationResult setRuleEnabled(int ruleId, boolean enabled) {
        try { return mService.setRuleEnabled(ruleId, enabled); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public List<AutomationRule> getRules() {
        try { return mService.getRules(); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public AutomationRule getRule(int ruleId) {
        try { return mService.getRule(ruleId); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    /** All registered trigger, condition and action types, for building UIs. */
    public List<AutomationTypeDescriptor> getAvailableTypes() {
        try { return mService.getAvailableTypes(); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public List<String> getRuleHistory(int ruleId) {
        try { return mService.getRuleHistory(ruleId); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public void setGlobalPaused(boolean paused) {
        try { mService.setGlobalPaused(paused); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public boolean isGlobalPaused() {
        try { return mService.isGlobalPaused(); }
        catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
    }

    public void addListener(Listener listener) {
        synchronized (mListeners) {
            if (mListeners.containsKey(listener)) return;
            IAutomationCallback cb = new IAutomationCallback.Stub() {
                @Override public void onRuleExecuted(int ruleId, AutomationResult result) {
                    listener.onRuleExecuted(ruleId, result);
                }
                @Override public void onRuleBlocked(int ruleId, String reason) {
                    listener.onRuleBlocked(ruleId, reason);
                }
            };
            try {
                mService.registerCallback(cb);
                mListeners.put(listener, cb);
            } catch (RemoteException e) {
                throw e.rethrowFromSystemServer();
            }
        }
    }

    public void removeListener(Listener listener) {
        synchronized (mListeners) {
            IAutomationCallback cb = mListeners.remove(listener);
            if (cb == null) return;
            try { mService.unregisterCallback(cb); }
            catch (RemoteException e) { throw e.rethrowFromSystemServer(); }
        }
    }
}
