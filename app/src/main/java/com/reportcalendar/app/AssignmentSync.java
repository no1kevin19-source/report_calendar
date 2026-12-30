package com.reportcalendar.app;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.*;
import org.json.*;
import java.util.*;

/** Application-owned durable outbox. No Activity or credentials are retained. */
final class AssignmentSync {
    private static AssignmentSync instance;
    static synchronized AssignmentSync get(Context context) {
        if (instance == null) instance = new AssignmentSync(context.getApplicationContext());
        return instance;
    }
    private final Context context;
    private final SharedPreferences prefs;
    private final Set<String> running = new HashSet<>();
    private AssignmentSync(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("report_calendar_native", Context.MODE_PRIVATE);
    }
    private JSONObject pending() {
        try { return new JSONObject(prefs.getString("assignment_public_outbox", "{}")); }
        catch (JSONException e) { throw new IllegalStateException("이전 버전의 정리 기록을 읽을 수 없습니다", e); }
    }
    // Check the data, not a one-time flag: restoring an older backup must also be safe.
    synchronized boolean migrate() {
        try {
            PersonalCalendar.Read source = PersonalCalendar.read(prefs, "");
            // Never normalize a damaged array or discard its original bytes.
            JSONArray local = source.damaged ? new JSONArray() : new JSONArray(source.valid);
            JSONObject queue = pending();
            boolean changed = false;
            for (int i = 0; i < local.length(); i++) {
                JSONObject task = local.getJSONObject(i);
                String doc = task.optString("cloudId");
                if (doc.isEmpty()) continue;
                String owner = task.optString("ownerUid");
                if (!task.optString("id").startsWith("cloud-") && "public".equals(task.optString("visibility"))
                        && !owner.isEmpty() && !queue.has(doc)) {
                    queue.put(doc, new JSONObject().put("ownerUid", owner));
                }
                task.put("cloudId", "").put("ownerUid", "").put("visibility", "private");
                changed = true;
            }
            Iterator<String> keys = queue.keys();
            while (keys.hasNext()) {
                JSONObject item = queue.getJSONObject(keys.next());
                if (!item.optBoolean("delete") || item.has("data") || item.optString("revision").isEmpty()) {
                    item.remove("data");
                    item.put("delete", true).put("revision", UUID.randomUUID().toString());
                    changed = true;
                }
            }
            if (!changed) return true;
            SharedPreferences.Editor edit = prefs.edit().putString("assignment_public_outbox", queue.toString());
            if (!source.damaged) edit.putString("assignments", local.toString());
            return edit.commit();
        } catch (JSONException | IllegalStateException e) { return false; }
    }
    synchronized boolean clearOwner(String uid) {
        if (!migrate()) return false;
        JSONObject queue = pending();
        Iterator<String> keys = queue.keys();
        while (keys.hasNext()) {
            JSONObject item = queue.optJSONObject(keys.next());
            if (item != null && uid.equals(item.optString("ownerUid"))) keys.remove();
        }
        return prefs.edit().putString("assignment_public_outbox", queue.toString()).commit();
    }

    // Compatibility only: clean up legacy documents. Never enqueue an upload.
    synchronized void retry() {
        if (!migrate()) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.isAnonymous() || user.getUid().equals(DeletionJournal.pendingUid(context))) return;
        JSONObject queue = pending();
        Iterator<String> keys = queue.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            JSONObject item = queue.optJSONObject(id);
            if (item == null || !user.getUid().equals(item.optString("ownerUid")) || running.contains(id)) continue;
            send(id, item);
        }
    }
    private void send(String id, JSONObject item) {
        String uid = item.optString("ownerUid");
        String revision = item.optString("revision");
        if (!item.optBoolean("delete") || id.isEmpty() || id.contains("/")) return;
        running.add(id);
        DocumentReference ref = FirebaseFirestore.getInstance().collection("assignments").document(id);
        // Transactions fail offline instead of silently enqueuing stale SDK writes across accounts.
        FirebaseFirestore.getInstance().runTransaction(tx -> {
            FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
            if (current == null || current.isAnonymous() || !uid.equals(current.getUid())
                    || uid.equals(DeletionJournal.pendingUid(context))) throw new IllegalStateException("Account changed");
            DocumentSnapshot previous = tx.get(ref);
            if (previous.exists() && !uid.equals(previous.getString("ownerUid")))
                throw new IllegalStateException("Owner mismatch");
            if (previous.exists()) tx.delete(ref);
            return null;
        }).addOnCompleteListener(task -> {
            synchronized (AssignmentSync.this) {
                running.remove(id);
                JSONObject queue = pending();
                JSONObject latest = queue.optJSONObject(id);
                boolean same = latest != null && revision.equals(latest.optString("revision"));
                if (task.isSuccessful() && same) {
                    queue.remove(id);
                    prefs.edit().putString("assignment_public_outbox", queue.toString()).apply();
                }
                // A newer edit/delete waits for the old attempt to finish, never runs in parallel.
                if (latest != null && !same) retry();
            }
        });
    }
}
