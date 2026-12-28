package com.reportcalendar.app;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.*;
import java.util.*;

/** Groups are intentionally separate from both local assignments and the public outbox. */
final class GroupStore {
    static final FirebaseFirestore db = FirebaseFirestore.getInstance();
    static String uid() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u == null ? "" : u.getUid();
    }
    static boolean guest() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u != null && u.isAnonymous();
    }
    static String newId() { return UUID.randomUUID().toString().replace("-", ""); }
    static String displayName() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        String name = u == null ? "" : u.getDisplayName();
        return name == null || name.trim().isEmpty() ? "멤버" : name.trim().substring(0, Math.min(60, name.trim().length()));
    }
    static DocumentReference group(String id) { return db.collection("groups").document(id); }
    static void identity(String expected) {
        if (expected.isEmpty() || !expected.equals(uid())) throw new IllegalStateException("로그인 계정이 바뀌었어요. 다시 열어 주세요.");
    }
    static boolean owner(DocumentSnapshot g, String uid) { return uid.equals(g.getString("ownerUid")); }
    @SuppressWarnings("unchecked") static List<String> members(DocumentSnapshot g) {
        Object value = g.get("members");
        return value instanceof List ? new ArrayList<>((List<String>) value) : new ArrayList<>();
    }
    @SuppressWarnings("unchecked") static Map<String, String> names(DocumentSnapshot g) {
        Object value = g.get("names");
        return value instanceof Map ? new HashMap<>((Map<String, String>) value) : new HashMap<>();
    }
    static Task<Void> create(String id, String name, String user, String nickname) {
        if (guest()) return Tasks.forException(new IllegalStateException("회원만 그룹을 만들 수 있어요."));
        return db.runTransaction(tx -> {
            identity(user);
            DocumentReference ref = group(id), invite = db.collection("groupInvites").document(id);
            DocumentSnapshot existing = tx.get(ref);
            if (existing.exists()) {
                if (!owner(existing, user)) throw new IllegalStateException("그룹을 만들지 못했어요. 다시 시도해 주세요.");
                return null; // Same draft ID makes retry after an uncertain result idempotent.
            }
            Map<String, Object> data = new HashMap<>();
            data.put("id", id); data.put("name", name); data.put("ownerUid", user);
            data.put("members", Collections.singletonList(user));
            data.put("names", Collections.singletonMap(user, nickname)); data.put("blocked", Collections.emptyList());
            data.put("updatedAt", FieldValue.serverTimestamp());
            tx.set(ref, data);
            Map<String, Object> code = new HashMap<>(); code.put("groupId", id); code.put("ownerUid", user);
            tx.set(invite, code);
            return null;
        });
    }
    static Task<DocumentSnapshot> invite(String id, String user) {
        if (guest()) return Tasks.forException(new IllegalStateException("회원만 초대할 수 있어요."));
        return issue(id, user, false, 3);
    }

    static Task<DocumentSnapshot> rotateInvite(String id, String user) {
        return issue(id, user, true, 3);
    }

    private static boolean denied(Exception error) {
        return error instanceof FirebaseFirestoreException &&
            ((FirebaseFirestoreException) error).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED;
    }

    private static Task<DocumentSnapshot> issue(String id, String user, boolean rotate, int tries) {
        DocumentReference pointer = db.collection("groupCodes").document(id);
        String code = InviteCode.generate();
        DocumentReference lookup = db.collection("shortInvites").document(code);
        return db.<DocumentSnapshot>runTransaction(tx -> {
            identity(user);
            DocumentSnapshot prior = tx.get(pointer);
            if (prior.exists() && !rotate) return prior;
            if (rotate && !owner(tx.get(group(id)),user)) throw new IllegalStateException("그룹장만 코드를 변경할 수 있어요.");
            Map<String,Object> invite = new HashMap<>();
            invite.put("groupId", id);
            invite.put("updatedAt", FieldValue.serverTimestamp());
            Map<String,Object> current = new HashMap<>();
            current.put("code", code);
            current.put("updatedAt", FieldValue.serverTimestamp());
            tx.set(lookup, invite);
            tx.set(pointer, current);
            return null;
        }).continueWithTask(write -> {
            identity(user);
            if (write.isSuccessful()) return write.getResult() != null ? Tasks.forResult(write.getResult()) : pointer.get(Source.SERVER);
            // A concurrent issuer may have won, or this random code may already be taken.
            if (tries > 1 && denied(write.getException())) return issue(id, user, rotate, tries - 1);
            throw write.getException();
        });
    }

    static Task<String> join(String input, String user, String nickname) {
        String code = InviteCode.parse(input);
        if (code.isEmpty() || nickname.trim().isEmpty() || nickname.length() > 60)
            return Tasks.forException(new IllegalArgumentException("닉네임과 초대 코드 5자리를 확인해 주세요."));
        DocumentReference lookup = db.collection("shortInvites").document(code);
        return lookup.get(Source.SERVER).onSuccessTask(invite -> {
            identity(user);
            String id = invite.getString("groupId");
            if (id == null || !id.matches("[a-f0-9]{32}")) throw new IllegalStateException("초대 코드를 다시 확인해 주세요.");
            // Non-members cannot read a group directly. A restricted query avoids overwriting an existing name.
            Query memberships = db.collection("groups").whereArrayContains("members", user);
            return memberships.get(Source.SERVER).onSuccessTask(groups -> {
                identity(user);
                for (DocumentSnapshot g : groups) if (id.equals(g.getId())) return Tasks.forResult(id);
                return db.runTransaction(tx -> {
                    identity(user);
                    if (!id.equals(tx.get(lookup).getString("groupId"))) throw new IllegalStateException("초대 코드가 변경됐어요.");
                    Map<String,Object> pass = new HashMap<>();
                    pass.put("groupId", id);
                    pass.put("code", code);
                    pass.put("updatedAt", FieldValue.serverTimestamp());
                    tx.set(db.collection("guestPasses").document(user), pass);
                    tx.update(group(id), FieldPath.of("members"), FieldValue.arrayUnion(user),
                        FieldPath.of("names", user), nickname, FieldPath.of("updatedAt"), FieldValue.serverTimestamp());
                    return id;
                }).continueWithTask(done -> {
                    identity(user);
                    if (done.isSuccessful()) return Tasks.forResult(id);
                    // The same account may have joined on another device since our membership query.
                    return group(id).get(Source.SERVER).continueWith(check -> {
                        identity(user);
                        if (check.isSuccessful() && members(check.getResult()).contains(user)) return id;
                        throw done.getException();
                    });
                });
            });
        });
    }
    static Task<Void> rename(String id, String user, String name, boolean groupName) {
        return db.runTransaction(tx -> {
            identity(user);
            DocumentReference ref = group(id);
            DocumentSnapshot current = tx.get(ref);
            if (!current.exists() || !members(current).contains(user) || (groupName && !owner(current, user)))
                throw new IllegalStateException("이름을 변경할 권한이 없어요.");
            FieldPath field = groupName ? FieldPath.of("name") : FieldPath.of("names", user);
            tx.update(ref, field, name, FieldPath.of("updatedAt"), FieldValue.serverTimestamp());
            return null;
        });
    }
    static Task<Void> leaveOrRemove(String groupId, String member, String user) {
        return db.runTransaction(tx -> {
            identity(user);
            DocumentReference ref = group(groupId);
            DocumentSnapshot g = tx.get(ref);
            if (!g.exists() || (!owner(g, user) && !user.equals(member))) throw new IllegalStateException("그룹장만 멤버를 내보낼 수 있어요.");
            if (member.equals(g.getString("ownerUid"))) throw new IllegalStateException("그룹장은 탈퇴할 수 없어요.");
            List<String> list = members(g);
            if (!list.remove(member)) return null;
            Map<String, String> names = names(g); names.remove(member);
            Map<String, Object> changes = new HashMap<>();
            changes.put("members", list); changes.put("names", names); changes.put("updatedAt", FieldValue.serverTimestamp());
            if (owner(g, user)) changes.put("blocked", FieldValue.arrayUnion(member));
            tx.update(ref, changes);
            return null;
        });
    }
    static Task<Void> saveAssignment(String groupId, String taskId, Map<String, Object> values, String user) {
        return writeTask(groupId, taskId, values, user, true, null);
    }
    static String version(DocumentSnapshot document) {
        com.google.firebase.Timestamp t = document.getTimestamp("updatedAt");
        return t == null ? "" : t.getSeconds() + ":" + t.getNanoseconds();
    }
    static final class Conflict extends RuntimeException {
        Conflict(String message) { super(message); }
    }
    static Task<Void> writeTask(String groupId, String taskId, Map<String,Object> values, String user,
                                boolean creating, String expected) {
        Map<String, Object> data = new HashMap<>(values);
        data.put("groupId", groupId); data.put("visibility", "group"); data.put("updatedAt", FieldValue.serverTimestamp());
        return db.runTransaction(tx -> {
            identity(user);
            DocumentSnapshot g = tx.get(group(groupId));
            if (!g.exists() || !owner(g, user)) throw new IllegalStateException("그룹장만 일정을 등록·수정할 수 있어요.");
            DocumentReference ref = group(groupId).collection("assignments").document(taskId);
            DocumentSnapshot current = tx.get(ref);
            if (creating) {
                if (current.exists()) throw new Conflict("이미 등록된 일정이에요. 목록에서 확인해 주세요.");
                tx.set(ref, data);
            } else {
                requireVersion(current, expected);
                tx.update(ref, data);
            }
            return null;
        });
    }
    private static void requireVersion(DocumentSnapshot current, String expected) {
        if (!current.exists()) throw new Conflict("다른 기기에서 삭제한 일정이에요. 변경 내용을 저장하지 않았어요.");
        if (expected == null || expected.isEmpty() || !expected.equals(version(current)))
            throw new Conflict("다른 기기에서 변경한 일정이에요. 최신 내용과 비교해 주세요.");
    }
    static Task<Void> closeTask(String groupId, String taskId, boolean done, String user, String expected) {
        return db.runTransaction(tx -> {
            identity(user);
            DocumentSnapshot g = tx.get(group(groupId));
            if (!g.exists() || !owner(g, user)) throw new IllegalStateException("관리자만 변경할 수 있어요.");
            DocumentReference ref = group(groupId).collection("assignments").document(taskId);
            requireVersion(tx.get(ref), expected);
            tx.update(ref, "complete", done, "updatedAt", FieldValue.serverTimestamp());
            return null;
        });
    }
    static Task<Void> deleteAssignment(String groupId, String taskId, String user) {
        return db.runTransaction(tx -> {
            identity(user);
            DocumentSnapshot g = tx.get(group(groupId));
            if (!g.exists() || !owner(g, user)) throw new IllegalStateException("그룹장만 일정을 삭제할 수 있어요.");
            tx.delete(group(groupId).collection("assignments").document(taskId));
            return null;
        });
    }
}
