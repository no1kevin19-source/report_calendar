package com.reportcalendar.app;

import com.google.android.gms.tasks.Task;
import android.os.Handler;
import android.os.Looper;
import java.util.*;

/** Process-owned request/result: rotation or leaving a screen cannot start a second request. */
final class GroupOperation {
    static final GroupOperation INSTANCE = new GroupOperation();
    boolean busy;
    long result;
    boolean success;
    private long generation;
    String message = "", user = "", joinedGroupId = "";
    private final Set<Runnable> listeners = new HashSet<>();
    interface Start { Task<?> run(); }
    void observe(Runnable r) { listeners.add(r); r.run(); }
    void remove(Runnable r) { listeners.remove(r); }
    private void notifyUi() { for (Runnable r : new ArrayList<>(listeners)) r.run(); }
    boolean run(String uid, String done, Start start) {
        if (busy) return false;
        final long current = ++generation;
        busy = true; user = uid; message = "처리하고 있어요. 잠시만 기다려 주세요."; notifyUi();
        try {
            start.run().addOnCompleteListener(task -> {
                busy = false; result++; success = task.isSuccessful();
                joinedGroupId = success && task.getResult() instanceof String ? (String) task.getResult() : "";
                message = success ? done : "처리 결과를 확인하지 못했어요. 새로고침으로 확인한 뒤 다시 시도해 주세요. 인터넷 연결, 초대 코드와 그룹 권한도 확인해 주세요.";
                for (Throwable e = task.getException(); e != null; e = e.getCause()) {
                    if (e instanceof GroupStore.Conflict) { message = e.getMessage(); break; }
                }
                notifyUi();
            });
        } catch (RuntimeException e) {
            busy = false; result++; success = false; message = "요청을 시작하지 못했어요. 다시 시도해 주세요."; notifyUi();
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (busy && current == generation) { message = "조금 오래 걸리고 있어요. 완료 여부는 아직 알 수 없어요. 다시 누르지 않아도 계속 확인해요."; notifyUi(); }
        }, 20000);
        return true;
    }
}
