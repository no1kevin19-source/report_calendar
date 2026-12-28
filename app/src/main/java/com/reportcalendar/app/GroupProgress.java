package com.reportcalendar.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Device-local progress, separate from the leader's shared completion flag. */
final class GroupProgress {
    private static SharedPreferences prefs(Context c, String uid) {
        return c.getSharedPreferences("group_progress_" + uid, Context.MODE_PRIVATE);
    }

    static boolean done(Context c, String uid, String group, String task) {
        return !uid.isEmpty() && prefs(c, uid).getBoolean(group + "/" + task, false);
    }

    static boolean set(Context c, String uid, String group, String task, boolean done) {
        if (uid.isEmpty() || !uid.equals(GroupStore.uid())) return false;
        String key = group + "/" + task;
        SharedPreferences.Editor update = prefs(c, uid).edit();
        if (done) update.putBoolean(key, true);
        else update.remove(key);
        update.apply();
        return true;
    }
}
