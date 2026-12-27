package com.reportcalendar.app;

import android.content.SharedPreferences;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Personal schedules never leave this device. Anonymous Firebase users have their own UID too. */
final class PersonalCalendar {
    static final String LOCAL = "assignments";
    private static final String SEPARATED = "assignments_separated";

    static String currentUid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    static String key(String uid) {
        return uid.isEmpty() ? LOCAL : LOCAL + ".uid." + uid;
    }

    // Only the session already active on upgrade may inherit the old unowned list.
    // A later login must never claim tasks created while signed out.
    static synchronized boolean prepare(SharedPreferences prefs, String uid) {
        if (prefs.getBoolean(SEPARATED, false)) return true;
        String legacy = prefs.getString(LOCAL, "[]");
        if ("[]".equals(legacy)) return true;
        SharedPreferences.Editor edit = prefs.edit().putBoolean(SEPARATED, true);
        if (!uid.isEmpty() && !prefs.contains(key(uid))) {
            edit.putString(key(uid), legacy).remove(LOCAL);
        }
        return edit.commit();
    }

    static boolean save(SharedPreferences prefs, String uid, String json) {
        if (!uid.equals(currentUid())) return false;
        return prefs.edit().putBoolean(SEPARATED, true).putString(key(uid), json).commit();
    }
}
