package android.app.automation;

import android.annotation.Hide;
import android.os.Parcel;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.List;

/**
 * A complete automation rule. Public fields are intentional.
 */
@Hide
public final class AutomationRule implements Parcelable {
    public static final int TRIGGER_MODE_ANY = 0;   // any trigger fires the rule
    public static final int TRIGGER_MODE_ALL = 1;   // all triggers within triggerWindowMillis

    public static final int ACTION_MODE_SEQUENTIAL = 0;
    public static final int ACTION_MODE_PARALLEL = 1;

    public static final int ON_FAILURE_CONTINUE = 0;
    public static final int ON_FAILURE_STOP = 1;
    public static final int ON_FAILURE_ROLLBACK = 2;

    /** The rule is active until it is removed or disabled. */
    public static final int SCHEDULE_FOREVER = 0;
    /** The rule runs once, then disables itself. */
    public static final int SCHEDULE_ONCE = 1;
    /** The rule is active only from validFromMillis to validUntilMillis (wall-clock time). */
    public static final int SCHEDULE_DATE_RANGE = 2;

    // Identity (id, ownerPackage, ownerUid, createdTime are set by the service)
    public int id;
    public String name;
    public boolean enabled = true;
    public String ownerPackage;
    public int ownerUid;
    public long createdTime;

    // Triggers
    public List<AutomationTriggerSpec> triggers = new ArrayList<>();
    public int triggerMode = TRIGGER_MODE_ANY;
    public long triggerWindowMillis = 30_000L;

    // Conditions
    public AutomationConditionGroup allowConditions =
            new AutomationConditionGroup(AutomationConditionGroup.OP_AND);
    public AutomationConditionGroup restrictConditions =
            new AutomationConditionGroup(AutomationConditionGroup.OP_OR);

    // Actions
    public List<AutomationActionSpec> actions = new ArrayList<>();
    public int actionMode = ACTION_MODE_SEQUENTIAL;
    public int onActionFailure = ON_FAILURE_CONTINUE;

    // Policy
    public long cooldownMillis;
    public int priority;

    // Schedule: how long the rule stays active. Appended last so older saved rules still load.
    public int scheduleMode = SCHEDULE_FOREVER;
    public long validFromMillis;    // SCHEDULE_DATE_RANGE: start of the first day (0 = no start)
    public long validUntilMillis;   // SCHEDULE_DATE_RANGE: end of the last day (0 = no end)

    public AutomationRule() {}

    private AutomationRule(Parcel in) {
        id = in.readInt();
        name = in.readString();
        enabled = in.readInt() == 1;
        ownerPackage = in.readString();
        ownerUid = in.readInt();
        createdTime = in.readLong();
        triggers = in.createTypedArrayList(AutomationTriggerSpec.CREATOR);
        triggerMode = in.readInt();
        triggerWindowMillis = in.readLong();
        allowConditions = in.readTypedObject(AutomationConditionGroup.CREATOR);
        restrictConditions = in.readTypedObject(AutomationConditionGroup.CREATOR);
        actions = in.createTypedArrayList(AutomationActionSpec.CREATOR);
        actionMode = in.readInt();
        onActionFailure = in.readInt();
        cooldownMillis = in.readLong();
        priority = in.readInt();
        scheduleMode = in.readInt();
        validFromMillis = in.readLong();
        validUntilMillis = in.readLong();
        if (triggers == null) triggers = new ArrayList<>();
        if (actions == null) actions = new ArrayList<>();
        if (allowConditions == null) allowConditions = new AutomationConditionGroup(AutomationConditionGroup.OP_AND);
        if (restrictConditions == null) restrictConditions = new AutomationConditionGroup(AutomationConditionGroup.OP_OR);
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(id);
        dest.writeString(name);
        dest.writeInt(enabled ? 1 : 0);
        dest.writeString(ownerPackage);
        dest.writeInt(ownerUid);
        dest.writeLong(createdTime);
        dest.writeTypedList(triggers);
        dest.writeInt(triggerMode);
        dest.writeLong(triggerWindowMillis);
        dest.writeTypedObject(allowConditions, flags);
        dest.writeTypedObject(restrictConditions, flags);
        dest.writeTypedList(actions);
        dest.writeInt(actionMode);
        dest.writeInt(onActionFailure);
        dest.writeLong(cooldownMillis);
        dest.writeInt(priority);
        dest.writeInt(scheduleMode);
        dest.writeLong(validFromMillis);
        dest.writeLong(validUntilMillis);
    }

    /** Whether the schedule allows the rule to run at [nowMillis] (wall-clock). */
    public boolean isWithinSchedule(long nowMillis) {
        if (scheduleMode != SCHEDULE_DATE_RANGE) return true;
        if (validFromMillis > 0 && nowMillis < validFromMillis) return false;
        return validUntilMillis <= 0 || nowMillis <= validUntilMillis;
    }

    public static final Creator<AutomationRule> CREATOR = new Creator<AutomationRule>() {
        @Override public AutomationRule createFromParcel(Parcel in) { return new AutomationRule(in); }
        @Override public AutomationRule[] newArray(int size) { return new AutomationRule[size]; }
    };
}
