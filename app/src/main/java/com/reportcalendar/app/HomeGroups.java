package com.reportcalendar.app;

import com.google.firebase.firestore.*;
import java.util.*;

/** Foreground-only, server-confirmed views. Never write group rows to the personal calendar. */
final class HomeGroups {
    interface Listener { void changed(Map<String, Group> groups, String status); }
    static final class Group {
        final String name;
        final List<DocumentSnapshot> tasks;
        Group(String name,List<DocumentSnapshot> tasks) { this.name=name; this.tasks=tasks; }
    }
    private final List<ListenerRegistration> watches = new ArrayList<>();
    private ListenerRegistration membership;
    private int generation, session;
    void stop() {
        if (membership != null) membership.remove();
        membership = null;
        session++;
        clear();
    }
    private void clear() {
        generation++;
        for (ListenerRegistration watch : watches) watch.remove();
        watches.clear();
    }
    void start(String uid, Listener listener) {
        stop();
        if (uid.isEmpty()) return;
        listener.changed(Collections.emptyMap(),"그룹 일정 확인 중");
        int request = session;
        membership = GroupStore.db.collection("groups").whereArrayContains("members",uid)
            .addSnapshotListener(MetadataChanges.INCLUDE,(groups,error) -> {
                if (request != session || membership == null || !uid.equals(GroupStore.uid())) return;
                clear();
                if (error != null || groups == null || groups.getMetadata().isFromCache()) {
                    listener.changed(Collections.emptyMap(),"그룹 일정 · 연결 후 다시 확인");
                    return;
                }
                int token = generation;
                Map<String, Group> ready = new LinkedHashMap<>();
                Set<String> failures = new HashSet<>();
                listener.changed(ready,groups.isEmpty() ? "" : "그룹 일정 확인 중");
                for (DocumentSnapshot group : groups) {
                    String id = group.getId();
                    watches.add(group.getReference().collection("assignments")
                        .addSnapshotListener(MetadataChanges.INCLUDE,(tasks, failure) -> {
                            if (token != generation || !uid.equals(GroupStore.uid())) return;
                            if (failure != null || tasks == null || tasks.getMetadata().isFromCache()) {
                                failures.add(id); ready.remove(id);
                            } else {
                                failures.remove(id);
                                ready.put(id, new Group(group.getString("name"), tasks.getDocuments()));
                            }
                            listener.changed(ready, !failures.isEmpty() ? "그룹 일정 · 연결 후 다시 확인"
                                : ready.size() < groups.size() ? "그룹 일정 확인 중" : "");
                        }));
                }
            });
    }
}
