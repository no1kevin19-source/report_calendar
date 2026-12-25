package com.reportcalendar.app;

import android.content.Context;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.*;
import java.util.*;

/** Resumable by re-querying server state. Never delete groups absent from the confirmation. */
final class AccountCleanup {
    private final String uid;
    private final FirebaseFirestore db = GroupStore.db;
    private final AssignmentSync outbox;
    private final Map<String,String> confirmed;

    AccountCleanup(Context context, String uid, Map<String,String> confirmed) {
        this.uid = uid;
        this.confirmed = confirmed;
        outbox = AssignmentSync.get(context);
    }

    private static Task<QuerySnapshot> memberships(String uid) {
        return GroupStore.db.collection("groups").whereArrayContains("members", uid).get(Source.SERVER);
    }

    static Task<Map<String,String>> preview(String uid) {
        return memberships(uid).onSuccessTask(groups -> {
            GroupStore.identity(uid);
            Map<String,String> owned = new LinkedHashMap<>();
            for (DocumentSnapshot group : groups) {
                if (GroupStore.owner(group, uid)) owned.put(group.getId(), group.getString("name"));
            }
            return Tasks.forResult(owned);
        });
    }

    Task<Void> run() {
        Query owned = db.collection("assignments").whereEqualTo("ownerUid", uid);
        return preview(uid).onSuccessTask(current -> {
            if (confirmed == null || !current.equals(confirmed))
                throw new IllegalStateException("Group list changed");
            return drain(owned);
        }).onSuccessTask(done -> memberships(uid))
          .onSuccessTask(groups -> {
              Task<Void> chain = Tasks.forResult(null);
              for (DocumentSnapshot group : groups) {
                  chain = chain.onSuccessTask(ignored -> removeMembership(group));
              }
              return chain;
          }).onSuccessTask(done -> memberships(uid))
          .onSuccessTask(remaining -> {
              if (!remaining.isEmpty()) throw new IllegalStateException("Membership changed");
              return db.<Void>runTransaction(tx -> {
                  GroupStore.identity(uid);
                  tx.delete(db.collection("guestPasses").document(uid));
                  return null;
              });
          }).onSuccessTask(done -> {
              GroupStore.identity(uid);
              if (!outbox.clearOwner(uid)) throw new IllegalStateException("Local cleanup failed");
              return Tasks.<Void>forResult(null);
          });
    }

    // Bounded transactions instead of offline writes that could replay under another session.
    private Task<Void> drain(Query query) {
        return query.limit(100).get(Source.SERVER).onSuccessTask(page -> {
            GroupStore.identity(uid);
            if (page.isEmpty()) return Tasks.<Void>forResult(null);
            return db.<Void>runTransaction(tx -> {
                GroupStore.identity(uid);
                for (DocumentSnapshot doc : page) tx.delete(doc.getReference());
                return null;
            }).onSuccessTask(done -> drain(query));
        });
    }

    private Task<Void> removeMembership(DocumentSnapshot group) {
        GroupStore.identity(uid);
        String id = group.getId();
        if (!GroupStore.owner(group, uid)) return GroupStore.leaveOrRemove(id, uid, uid);
        if (!group.getString("name").equals(confirmed.get(id)))
            return Tasks.forException(new IllegalStateException("Please confirm the group again"));
        DocumentReference ref = group.getReference();
        return drain(ref.collection("assignments")).onSuccessTask(done -> db.<Void>runTransaction(tx -> {
            GroupStore.identity(uid);
            DocumentSnapshot current = tx.get(ref);
            if (!current.exists()) return null;
            if (!GroupStore.owner(current, uid) || !confirmed.get(id).equals(current.getString("name")))
                throw new IllegalStateException("Group changed");
            DocumentReference code = db.collection("groupCodes").document(id);
            // All three disappear atomically. An unused group may never have issued a code.
            if (tx.get(code).exists()) tx.delete(code);
            tx.delete(db.collection("groupInvites").document(id));
            tx.delete(ref);
            return null;
        }));
    }
}
