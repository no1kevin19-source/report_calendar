package com.reportcalendar.app;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Personal schedules never leave this device. Anonymous Firebase users have their own UID too. */
final class PersonalCalendar {
    static final Executor WRITER = Executors.newSingleThreadExecutor();
    static final String DRAFT = "planner.draft.";
    static final String LOCAL = "assignments";
    private static final String SEPARATED = "assignments_separated";

    static String currentUid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    static String key(String uid) {
        return uid.isEmpty() ? LOCAL : LOCAL + ".uid." + uid;
    }

    // Old unowned data is always opt-in, including the first launch after an update.
    static boolean prepare(SharedPreferences prefs, String uid) {
        return prefs.getBoolean(SEPARATED,false) || !prefs.contains(LOCAL)
            || prefs.edit().putBoolean(SEPARATED,true).commit();
    }

    static final class Read {
        final String raw;
        final List<JSONObject> valid = new ArrayList<>();
        boolean damaged;
        Read(String raw) {
            this.raw = raw;
            Set<String> ids = new HashSet<>();
            try {
                JSONArray list = new JSONArray(raw);
                for (int i=0; i<list.length(); i++) {
                    JSONObject task = list.optJSONObject(i);
                    if (task == null || task.optString("id").isEmpty() || !ids.add(task.optString("id"))) {
                        damaged = true;
                    } else valid.add(task);
                }
            } catch (JSONException bad) { damaged = true; }
        }
    }
    static Read read(SharedPreferences prefs, String uid) {
        return new Read(prefs.getString(key(uid),"[]"));
    }
    static boolean recover(SharedPreferences p, String uid, Read r) {
        if (!r.damaged || r.valid.isEmpty() || !uid.equals(currentUid())
                || !r.raw.equals(p.getString(key(uid),"[]"))) return false;
        return p.edit().putString("recovery." + key(uid) + "." + UUID.randomUUID(),r.raw)
            .putString(key(uid),new JSONArray(r.valid).toString()).putBoolean(SEPARATED,true).commit();
    }
    static boolean save(SharedPreferences prefs, String uid, String json) {
        if (!uid.equals(currentUid()) || read(prefs,uid).damaged) return false;
        return prefs.edit().putBoolean(SEPARATED, true).putString(key(uid), json).commit();
    }
}
