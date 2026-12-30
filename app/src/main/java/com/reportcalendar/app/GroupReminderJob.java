package com.reportcalendar.app;

import android.app.*;
import android.app.job.*;
import android.content.*;
import com.google.android.gms.tasks.*;
import com.google.firebase.firestore.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Server reads only. Never publish from Firestore's offline cache after a membership change. */
public final class GroupReminderJob extends JobService {
    static final int PERIODIC = 8206, CHECK = 8207, NOTICE = 8208;
    static final String DUE = "com.reportcalendar.app.GROUP_DUE";
    private static final long INTERVAL = 30 * 60_000L;
    private final Set<JobParameters> running = new HashSet<>();

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("group_reminders", MODE_PRIVATE);
    }

    private static String settings(Context c) {
        SharedPreferences p = ReminderScheduler.prefs(c);
        if (!p.getBoolean(ReminderScheduler.ENABLED, false) || !ReminderScheduler.allowed(c)) return "";
        String uid = GroupStore.uid();
        return uid.isEmpty() ? "" : uid + ":" + p.getInt("reminder_days", 0) + ":"
            + p.getString("reminder_time", "") + ":" + TimeZone.getDefault().getID();
    }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, GroupReminderJob.class))
            .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    static void configure(Context c, boolean refresh) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        SharedPreferences p = state(c);
        String key = settings(c);
        boolean changed = !key.equals(p.getString("config", ""));
        if (changed || key.isEmpty()) {
            scheduler.cancel(CHECK);
            scheduleDue(c, 0);
            c.getSystemService(NotificationManager.class).cancel(NOTICE);
            p.edit().putString("config", key).apply();
        }
        if (key.isEmpty()) {
            scheduler.cancel(PERIODIC);
            return;
        }
        boolean periodic = false;
        for (JobInfo info : scheduler.getAllPendingJobs()) {
            if (info.getId() == PERIODIC) periodic = true;
        }
        if (!periodic) scheduler.schedule(job(c, PERIODIC).setPeriodic(INTERVAL).build());
        if (!periodic || changed || refresh) scheduler.schedule(job(c, CHECK).build());
    }

    // A local alarm prompts a fresh membership check near the selected time, not a cached alert.
    private static void scheduleDue(Context c, long at) {
        PendingIntent check = PendingIntent.getBroadcast(c, CHECK,
            new Intent(c, ReminderReceiver.class).setAction(DUE), PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = c.getSystemService(AlarmManager.class);
        if (at > 0) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, check);
        else alarms.cancel(check);
    }

    @Override public boolean onStartJob(JobParameters params) {
        String key = settings(this);
        if (key.isEmpty()) {
            configure(this, false);
            return false;
        }
        running.add(params);
        String uid = GroupStore.uid();
        fetch(uid).addOnCompleteListener(done -> {
            if (!running.remove(params)) return;
            boolean current = key.equals(settings(this));
            if (current && done.isSuccessful()) deliver(this, uid, done.getResult(), System.currentTimeMillis());
            jobFinished(params, current && !done.isSuccessful());
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        running.remove(params);
        return true;
    }

    static final class Group {
        final DocumentSnapshot info;
        final QuerySnapshot tasks;
        Group(DocumentSnapshot info, QuerySnapshot tasks) {
            this.info = info;
            this.tasks = tasks;
        }
    }

    static Task<List<Group>> fetch(String uid) {
        long today = GroupCalendar.day(System.currentTimeMillis()).getTimeInMillis();
        return GroupStore.db.collection("groups").whereArrayContains("members", uid).get(Source.SERVER)
            .onSuccessTask(groups -> {
                GroupStore.identity(uid);
                List<Task<Group>> reads = new ArrayList<>();
                for (DocumentSnapshot group : groups) {
                    reads.add(group.getReference().collection("assignments")
                        .whereGreaterThanOrEqualTo("dueMillis", today).get(Source.SERVER)
                        .continueWith(result -> new Group(group, result.getResult())));
                }
                return Tasks.<Group>whenAllSuccess(reads);
            });
    }

    static void deliver(Context c, String uid, List<Group> groups, long now) {
        if (settings(c).isEmpty() || !uid.equals(GroupStore.uid())) return;
        SharedPreferences prefs = ReminderScheduler.prefs(c);
        int days = prefs.getInt("reminder_days", 0);
        String time = prefs.getString("reminder_time", null);
        TimeZone zone = TimeZone.getDefault();
        long today = GroupCalendar.day(now).getTimeInMillis();
        long next = Long.MAX_VALUE;
        // Keep only IDs and delivery times, never another copy of a group's assignment text.
        SharedPreferences seen = c.getSharedPreferences("group_seen_" + uid, MODE_PRIVATE);
        SharedPreferences.Editor update = seen.edit().clear();
        SimpleDateFormat date = new SimpleDateFormat("M/d", Locale.KOREAN);
        List<String> lines = new ArrayList<>();
        Set<String> targets = new HashSet<>();
        int deadlines = 0;
        Set<String> remaining = new HashSet<>(seen.getAll().keySet());
        for (Group group : groups) {
            String id = group.info.getId();
            for (DocumentSnapshot task : group.tasks) {
                Long due = task.getLong("dueMillis");
                if (due == null || due < today || Boolean.TRUE.equals(task.getBoolean("complete"))) continue;
                String key = id + "/" + task.getId();
                remaining.remove(key);
                long sent = seen.getLong(key, -1);
                if (GroupProgress.done(c, uid, id, task.getId())) {
                    // Keep delivery history so undo never re-announces this as a new task.
                    update.putLong(key, Math.max(0, sent));
                    continue;
                }
                long at = ReminderTime.trigger(due, days, time, zone);
                boolean deadline = at > 0 && at <= now && at != sent && ReminderTime.sameDay(at, now, zone);
                if (at > now && at != sent) next = Math.min(next, at);
                update.putLong(key, deadline ? at : Math.max(0, sent));
                if (sent >= 0 && !deadline) continue;
                if (deadline) deadlines++;
                targets.add(id);
                lines.add(group.info.getString("name") + " · " + date.format(new Date(due))
                    + " " + task.getString("subject") + " " + task.getString("title"));
            }
        }
        scheduleDue(c, next == Long.MAX_VALUE ? 0 : next);
        if (!remaining.isEmpty() || groups.isEmpty()) c.getSystemService(NotificationManager.class).cancel(NOTICE);
        if (!lines.isEmpty()) {
            String title = deadlines == 0 ? "새 그룹 일정" : deadlines == lines.size() ? "그룹 수행평가 알림" : "그룹 일정 알림";
            Intent open = new Intent(c, GroupActivity.class).putExtra("noticeMember", uid);
            if (targets.size() == 1) open.putExtra("noticeGroup", targets.iterator().next());
            if (!ReminderScheduler.post(c, NOTICE, title + " " + lines.size() + "개", lines, open)) return;
        }
        update.apply();
    }
}
