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

package android.ext.settings;

import android.annotation.Hide;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * The order in which profiles (users) are listed, chosen by the user in Settings > System >
 * Multiple users. It is a list of user ids in Settings.Global {@link #SETTING}; users that are
 * not in the list keep their natural order after the ones that are.
 */
@Hide
public final class UserDisplayOrder {
    public static final String SETTING = "user_display_order";

    private UserDisplayOrder() {}

    /** The saved order: user ids, first to last. */
    public static List<Integer> get(Context context) {
        final List<Integer> ids = new ArrayList<>();
        final String value = Settings.Global.getString(context.getContentResolver(), SETTING);
        if (TextUtils.isEmpty(value)) {
            return ids;
        }
        for (String part : value.split(",")) {
            try {
                ids.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException e) {
                // Ignore a damaged entry.
            }
        }
        return ids;
    }

    /** The place of {@code userId} in {@code order}; users that are not in it go last. */
    public static int rank(List<Integer> order, int userId) {
        final int index = order.indexOf(userId);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    /**
     * Moves {@code userId} one place up ({@code delta} -1) or down (+1) among
     * {@code displayedUserIds}, the user ids as they are listed now, and saves the result.
     *
     * @return true if the user moved
     */
    public static boolean move(Context context, List<Integer> displayedUserIds, int userId,
            int delta) {
        final List<Integer> ids = new ArrayList<>(displayedUserIds);
        final int from = ids.indexOf(userId);
        final int to = from + delta;
        if (from < 0 || to < 0 || to >= ids.size()) {
            return false;
        }
        ids.remove(from);
        ids.add(to, userId);
        return save(context, ids);
    }

    /** Saves {@code userIds}, first to last, as the order of profiles. */
    public static boolean save(Context context, List<Integer> userIds) {
        final StringBuilder value = new StringBuilder();
        for (int id : userIds) {
            if (value.length() > 0) {
                value.append(',');
            }
            value.append(id);
        }
        return Settings.Global.putString(context.getContentResolver(), SETTING,
                value.toString());
    }
}
