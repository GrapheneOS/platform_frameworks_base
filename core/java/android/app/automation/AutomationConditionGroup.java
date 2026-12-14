package android.app.automation;

import android.annotation.Hide;
import android.os.Parcel;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.List;

/**
 * Nested tree of conditions.
 *  AND = every leaf and child group is true.
 *  OR  = at least one leaf or child group is true.
 *  NOT = none of the leaves and child groups is true.
 * An empty group is "empty": the engine ignores it (no restriction / no requirement).
 */
@Hide
public final class AutomationConditionGroup implements Parcelable {
    public static final int OP_AND = 0;
    public static final int OP_OR = 1;
    public static final int OP_NOT = 2;

    public int operator = OP_AND;
    public List<AutomationConditionSpec> conditions = new ArrayList<>();
    public List<AutomationConditionGroup> children = new ArrayList<>();

    public AutomationConditionGroup() {}

    public AutomationConditionGroup(int operator) {
        this.operator = operator;
    }

    public boolean isEmpty() {
        return conditions.isEmpty() && children.isEmpty();
    }

    public int countLeaves() {
        int n = conditions.size();
        for (AutomationConditionGroup g : children) n += g.countLeaves();
        return n;
    }

    /** Depth of this group; a group without children has depth 1. */
    public int depth() {
        int max = 0;
        for (AutomationConditionGroup g : children) max = Math.max(max, g.depth());
        return 1 + max;
    }

    private AutomationConditionGroup(Parcel in) {
        operator = in.readInt();
        conditions = in.createTypedArrayList(AutomationConditionSpec.CREATOR);
        children = in.createTypedArrayList(AutomationConditionGroup.CREATOR);
        if (conditions == null) conditions = new ArrayList<>();
        if (children == null) children = new ArrayList<>();
    }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(operator);
        dest.writeTypedList(conditions);
        dest.writeTypedList(children);
    }

    public static final Creator<AutomationConditionGroup> CREATOR = new Creator<AutomationConditionGroup>() {
        @Override public AutomationConditionGroup createFromParcel(Parcel in) { return new AutomationConditionGroup(in); }
        @Override public AutomationConditionGroup[] newArray(int size) { return new AutomationConditionGroup[size]; }
    };
}
