package com.reportcalendar.app;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Native group workspace. No group data is exported to the public or local assignment lists. */
public class GroupActivity extends Activity {
    private String uid = "", mode = "list", groupId = "", creationId = "", taskId = "";
    private String groupName = "", code = "", title = "", subject = "", detail = "";
    private String nickname = "";
    private EditText nicknameInput;
    private int period;
    private long selectedDay = GroupCalendar.day(System.currentTimeMillis()).getTimeInMillis();
    private boolean dayOnly, allDates, editing, tasksReady;
    private Dialog taskDialog;
    private String openTaskId = "", editVersion = "", requestedTask = "";
    private View conflictPanel;
    private AlertDialog inviteDialog;
    private long due = System.currentTimeMillis(), handled = -1;
    private boolean complete, active, waiting;
    private String afterSuccess = "group", status = "";
    private LinearLayout body;
    private PlannerNavigation navigation;
    private EditText nameInput, codeInput, titleInput, subjectInput, detailInput;
    private Spinner periodInput;
    private TextView formGroupNote;
    private Button formSave;
    private boolean awaitingServer;
    private DocumentSnapshot selected;
    private List<DocumentSnapshot> groups = new ArrayList<>(), tasks = new ArrayList<>();
    private ListenerRegistration groupWatch, taskWatch, listWatch;
    private final GroupOperation op = GroupOperation.INSTANCE;
    private final Runnable operationObserver = this::operationChanged;
    private final FirebaseAuth.AuthStateListener authWatch = auth -> {
        if (active && !uid.equals(GroupStore.uid())) {
            requestedTask = "";
            stopWatching(); selected = null; groups.clear(); tasks.clear();
            clearDraft(); mode = "list"; groupId = ""; uid = GroupStore.uid(); waiting = false;
            groupName = code = creationId = nickname = ""; status = ""; resetCalendar();
            render(); watch();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        navigation = new PlannerNavigation(this, this::navigate);
        uid = GroupStore.uid();
        if (state == null && uid.equals(getIntent().getStringExtra("noticeMember"))) {
            groupId = getIntent().getStringExtra("noticeGroup");
            if (groupId == null) groupId = "";
            if (!groupId.isEmpty()) {
                mode = "group"; allDates = true;
                requestedTask = getIntent().getStringExtra("noticeTask");
                if (requestedTask == null) requestedTask = "";
            }
        }
        if (state == null && !uid.isEmpty() && getIntent().getBooleanExtra("openJoin", false)) mode = "join";
        if (state != null && uid.equals(state.getString("uid"))) {
            nickname = state.getString("nickname", "");
            mode = state.getString("mode", "list"); groupId = state.getString("group", "");
            creationId = state.getString("creation", ""); taskId = state.getString("task", "");
            groupName = state.getString("name", ""); code = state.getString("code", "");
            title = state.getString("title", ""); subject = state.getString("subject", ""); detail = state.getString("detail", "");
            period = state.getInt("period"); due = state.getLong("due", due); complete = state.getBoolean("complete");
            waiting = state.getBoolean("waiting"); handled = state.getLong("handled", -1);
            afterSuccess = state.getString("after", "group");
            selectedDay = state.getLong("selectedDay", selectedDay);
            dayOnly = state.getBoolean("dayOnly");
            allDates = state.getBoolean("allDates");
            editing = state.getBoolean("editing");
            editVersion = state.getString("editVersion","");
        }
        getWindow().setStatusBarColor(getColor(R.color.app_background));
        getWindow().setNavigationBarColor(getColor(R.color.app_background));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        render();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("openJoin", false) && !uid.isEmpty()) {
            stopWatching();
            mode = "join";
            render();
        }
    }

    @Override protected void onStart() {
        super.onStart(); active = true;
        GroupReminderJob.configure(this, false);
        FirebaseAuth.getInstance().addAuthStateListener(authWatch);
        op.observe(operationObserver); watch();
    }
    @Override protected void onStop() {
        remember(); active = false; op.remove(operationObserver);
        FirebaseAuth.getInstance().removeAuthStateListener(authWatch);
        stopWatching(); selected = null; groups.clear(); tasks.clear();
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        remember(); super.onSaveInstanceState(out);
        out.putLong("selectedDay", selectedDay);
        out.putBoolean("dayOnly", dayOnly);
        out.putBoolean("allDates", allDates);
        out.putBoolean("editing", editing);
        out.putString("editVersion",editVersion);
        out.putString("uid", uid); out.putString("mode", mode); out.putString("group", groupId);
        out.putString("creation", creationId); out.putString("task", taskId);
        out.putString("name", groupName); out.putString("code", code);
        out.putString("nickname", nickname);
        out.putString("title", title); out.putString("subject", subject); out.putString("detail", detail);
        out.putInt("period", period); out.putLong("due", due); out.putBoolean("complete", complete);
        out.putBoolean("waiting", waiting); out.putLong("handled", handled); out.putString("after", afterSuccess);
    }
    private void remember() {
        if (nicknameInput != null) nickname = nicknameInput.getText().toString();
        if (nameInput != null) groupName = nameInput.getText().toString();
        if (codeInput != null) code = codeInput.getText().toString();
        if (titleInput != null) title = titleInput.getText().toString();
        if (subjectInput != null) subject = subjectInput.getText().toString();
        if (detailInput != null) detail = detailInput.getText().toString();
        if (periodInput != null) period = periodInput.getSelectedItemPosition();
    }
    private void clearDraft() {
        nicknameInput = null;
        editVersion = ""; editing = false; title = subject = detail = ""; taskId = ""; period = 0; complete = false; due = System.currentTimeMillis();
        nameInput = codeInput = titleInput = subjectInput = detailInput = null; periodInput = null;
    }
    private void stopWatching() {
        if (inviteDialog != null) inviteDialog.dismiss();
        if (listWatch != null) listWatch.remove(); if (groupWatch != null) groupWatch.remove(); if (taskWatch != null) taskWatch.remove();
        listWatch = groupWatch = taskWatch = null;
        tasksReady = false;
        if (taskDialog != null) taskDialog.dismiss();
    }
    private void watch() {
        stopWatching(); if (!active || uid.isEmpty()) return;
        final String expectedUid = uid, expectedGroup = groupId;
        if ("create".equals(mode) || "join".equals(mode)) return;
        if (groupId.isEmpty()) {
            listWatch = GroupStore.db.collection("groups").whereArrayContains("members", uid)
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (!active || !uid.equals(expectedUid) || !groupId.equals(expectedGroup)) return;
                    groups.clear();
                    if (error == null && snapshot != null && !snapshot.getMetadata().isFromCache()) {
                        groups.addAll(snapshot.getDocuments()); status = "";
                    } else status = error == null ? "인터넷에 연결해 그룹을 확인해 주세요." : "그룹을 불러오지 못했어요. 연결과 권한을 확인하고 새로고침해 주세요.";
                    render();
                });
        } else {
            groupWatch = GroupStore.group(groupId).addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                if (!active || !uid.equals(expectedUid) || !groupId.equals(expectedGroup)) return;
                // Keep the active editor and IME selection on metadata and other members' updates.
                boolean keepEditor = "form".equals(mode) && formSave != null && admin();
                if (keepEditor && error == null && snapshot != null && snapshot.getMetadata().isFromCache()) {
                    awaitingServer = true;
                    formSave.setEnabled(false);
                    formGroupNote.setText("연결을 확인하고 있어요. 입력한 내용은 유지돼요.");
                    return;
                }
                if (error != null || snapshot == null || !snapshot.exists() || snapshot.getMetadata().isFromCache()
                        || !GroupStore.members(snapshot).contains(uid)) {
                    selected = null; tasks.clear(); tasksReady = false;
                    if (inviteDialog != null) inviteDialog.dismiss();
                    if (taskDialog != null) {
                        taskDialog.dismiss();
                        Toast.makeText(this,"그룹 접근 권한이나 연결을 확인할 수 없어 상세창을 닫았어요.",Toast.LENGTH_LONG).show();
                    }
                    if (taskWatch != null) { taskWatch.remove(); taskWatch = null; }
                    status = "그룹을 확인할 수 없어요. 인터넷 연결 또는 그룹 참여 상태를 확인해 주세요.";
                } else {
                    awaitingServer = false;
                    selected = snapshot; status = "";
                    if (taskWatch == null) watchTasks(expectedUid, expectedGroup);
                    if (keepEditor && admin()) {
                        formGroupNote.setText(groupNotice());
                        formSave.setEnabled(!op.busy);
                        updateConflict();
                        return;
                    }
                }
                renderKeepingScroll();
            });
        }
    }
    private void watchTasks(String expectedUid, String expectedGroup) {
        taskWatch = GroupStore.group(groupId).collection("assignments")
            .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                if (!active || !uid.equals(expectedUid) || !groupId.equals(expectedGroup)) return;
                tasks.clear(); tasksReady = true;
                if (selected != null && error == null && snapshot != null && !snapshot.getMetadata().isFromCache()) {
                    tasks.addAll(snapshot.getDocuments());
                    Collections.sort(tasks, (a, b) -> {
                        int order = Long.compare(number(a, "dueMillis"), number(b, "dueMillis"));
                        return order != 0 ? order : Integer.compare(Periods.order(a.getString("period")), Periods.order(b.getString("period")));
                    });
                    status = "";
                } else status = "그룹 일정을 확인할 수 없어요. 인터넷 연결과 그룹 권한을 확인해 주세요.";
                if (taskDialog != null) {
                    DocumentSnapshot current = findTask(openTaskId);
                    if (current == null) {
                        taskDialog.dismiss();
                        Toast.makeText(this,status.isEmpty() ? "삭제된 일정이에요." : status,Toast.LENGTH_LONG).show();
                    } else if (!GroupStore.version(current).equals(openVersion)) {
                        taskDialog.dismiss();
                        showTask(current);
                    }
                }
                if ("group".equals(mode)) {
                    renderKeepingScroll();
                    if (status.isEmpty() && !requestedTask.isEmpty()) {
                        DocumentSnapshot target = findTask(requestedTask);
                        requestedTask = "";
                        if (target != null) showTask(target);
                    }
                } else if ("form".equals(mode)) updateConflict();
            });
    }
    private String openVersion = "";
    private DocumentSnapshot findTask(String id) {
        for (DocumentSnapshot item : tasks) if (id.equals(item.getId())) return item;
        return null;
    }
    private void renderKeepingScroll() {
        int y = body.getParent() instanceof ScrollView ? ((ScrollView) body.getParent()).getScrollY() : 0;
        render();
        ScrollView scroll = (ScrollView) body.getParent();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void updateConflict() {
        if (!editing || conflictPanel == null || formSave == null) return;
        if (!tasksReady) { formSave.setEnabled(false); return; }
        LinearLayout panel = (LinearLayout) conflictPanel;
        panel.removeAllViews();
        DocumentSnapshot latest = findTask(taskId);
        boolean stale = latest == null || !editVersion.equals(GroupStore.version(latest));
        formSave.setEnabled(!stale && !awaitingServer && !op.busy);
        if (!stale) return;
        if (latest == null) {
            note(panel, status.isEmpty() ? "삭제된 일정이라 저장할 수 없어요. 입력 내용은 남겨 두었어요." : status);
            return;
        }
        text(panel,"다른 기기에서 수정했어요 · 최신 내용",15,true);
        note(panel, latest.getString("title") + " · " + latest.getString("subject") + " · "
            + latest.getString("period") + " · " + date(number(latest,"dueMillis")) + "\n" + latest.getString("detail"));
        button(panel,"최신 내용으로 다시 열기",false, () ->
            new AlertDialog.Builder(this).setMessage("입력 중인 내용을 버리고 최신 일정으로 바꿀까요?")
                .setNegativeButton("취소",null).setPositiveButton("다시 열기",(d,w)-> {
                    DocumentSnapshot current = findTask(taskId);
                    if (current != null && admin()) edit(current);
                }).show());
    }
    private void operationChanged() {
        if (!active || isFinishing() || isDestroyed()) return;
        if (waiting && op.user.equals(uid) && !op.busy && op.result > handled) {
            handled = op.result; waiting = false;
            if (op.success) {
                GroupReminderJob.configure(this, true);
                if ("join".equals(mode)) groupId = op.joinedGroupId;
                if ("form".equals(mode)) {
                    selectedDay = GroupCalendar.day(due).getTimeInMillis();
                    dayOnly = true;
                    allDates = false;
                } else if ("create".equals(mode) || "join".equals(mode)) resetCalendar();
                Toast.makeText(this, op.message, Toast.LENGTH_SHORT).show();
                clearDraft(); mode = afterSuccess;
                status = "";
                if ("list".equals(mode)) { groupId = ""; selected = null; tasks.clear(); }
                if (selected == null || groupWatch == null) watch();
            }
        }
        render();
    }
    private void submit(String destination, String done, GroupOperation.Start action) {
        remember(); if (op.busy) return;
        if (!uid.equals(GroupStore.uid()) || uid.isEmpty()) { render(); return; }
        waiting = true; handled = op.result; afterSuccess = destination;
        if (!op.run(uid, done, action)) waiting = false;
    }
    private boolean admin() {
        return selected != null && !GroupStore.guest() && GroupStore.owner(selected, uid) && uid.equals(GroupStore.uid());
    }

    private void render() {
        remember();
        nicknameInput = null;
        nameInput = codeInput = titleInput = subjectInput = detailInput = null;
        periodInput = null;
        formSave = null;
        formGroupNote = null;
        boolean workspace = "group".equals(mode) || "members".equals(mode) || "settings".equals(mode);
        boolean list = "list".equals(mode);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(dp(16), dp(10), dp(16), dp(24));
        scroll.addView(body);
        navigation.display(scroll, PlannerNavigation.GROUP);

        LinearLayout header = row();
        header.setMinimumHeight(dp(48));
        if (!list) {
            ImageButton back = new ImageButton(this);
            back.setImageResource(R.drawable.ic_chevron_left);
            back.setColorFilter(getColor(R.color.text_primary));
            back.setBackground(background(R.color.surface_primary, 24));
            back.setContentDescription("뒤로");
            PlannerUi.feedback(back);
            back.setOnClickListener(v -> back());
            header.addView(back, dp(48), dp(48));
        }
        String heading = "내 그룹";
        if (workspace) heading = selected == null ? "그룹" : selected.getString("name");
        else if ("create".equals(mode)) heading = "그룹 만들기";
        else if ("join".equals(mode)) heading = "초대 코드로 참여";
        else if ("form".equals(mode)) heading = editing ? "그룹 수행평가 수정" : "그룹 수행평가 등록";
        TextView headingView = label(heading, list ? 24 : 19, true);
        headingView.setPadding(list ? 0 : dp(10),0,dp(4),0);
        headingView.setMaxLines(2);
        headingView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(headingView, weight());
        if (GroupStore.guest()) header.addView(badge("게스트"));
        else if (workspace && selected != null) header.addView(badge(admin() ? "관리자" : "멤버"));
        body.addView(header);
        if (workspace && selected != null) {
            LinearLayout tabs = row();
            tabs.setBackground(background(R.color.surface_primary, 20));
            tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
            tab(tabs, "캘린더", "group");
            tab(tabs, "멤버", "members");
            tab(tabs, "설정", "settings");
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1,-2);
            spacing.setMargins(0,dp(12),0,dp(12));
            body.addView(tabs, spacing);
        }

        if (uid.isEmpty()) {
            LinearLayout intro = card(body);
            ImageView art = new ImageView(this);
            art.setImageResource(R.drawable.ill_planner);
            intro.setBackground(background(R.color.planner_subtle,24));
            intro.setPadding(dp(20),dp(20),dp(20),dp(20));
            intro.addView(art,dp(64),dp(64));
            text(intro, "함께 보는 수행평가", 21, true);
            note(intro, "초대 코드로 우리 반 일정에 참여하세요. 개인 과제는 그룹에 공유되지 않아요.");
            button(intro, "회원가입 없이 시작하기", true, () ->
                startActivity(new Intent(this, AuthActivity.class).putExtra("startGuest", true)));
            button(intro, "회원 로그인", false, () -> startActivity(new Intent(this, AuthActivity.class)));
            note(body, "게스트는 로그아웃하거나 앱을 삭제하면 계정을 복구할 수 없어요.");
            return;
        }
        if (op.user.equals(uid) && (waiting || (!op.success && handled == op.result && handled > 0)))
            note(body, "join".equals(mode) && !waiting
                ? "참여하지 못했어요. 최신 초대 코드와 인터넷 연결을 확인해 주세요." : op.message);
        if ("create".equals(mode) && !GroupStore.guest()) { createForm(); return; }
        if ("join".equals(mode)) { joinForm(); return; }
        if (!status.isEmpty()) note(body, status);
        if ("list".equals(mode)) { groupList(); return; }
        if (selected == null) {
            if (status.isEmpty()) note(body, "그룹을 불러오는 중이에요.");
            else button(body, "새로고침", false, this::watch);
            return;
        }
        if ("form".equals(mode)) {
            if (admin()) assignmentForm();
            else note(body, "관리자만 일정을 등록할 수 있어요.");
        } else if ("members".equals(mode)) membersView();
        else if ("settings".equals(mode)) settingsView();
        else groupView();
    }

    private void tab(LinearLayout tabs, String title, String destination) {
        boolean selectedTab = mode.equals(destination);
        TextView tab = label(title, 14, selectedTab);
        tab.setMinimumHeight(dp(48));
        tab.setGravity(Gravity.CENTER);
        tab.setSelected(selectedTab);
        tab.setFocusable(true);
        tab.setTextColor(getColor(selectedTab ? R.color.surface_primary : R.color.text_secondary));
        tab.setBackground(background(selectedTab ? R.color.planner_accent : R.color.surface_primary, 16));
        PlannerUi.feedback(tab);
        tab.setOnClickListener(v -> {
            if (!op.busy && !selectedTab) { mode = destination; render(); }
        });
        tabs.addView(tab, weight());
    }

    private void groupList() {
        boolean guest = GroupStore.guest();
        boolean stack = getResources().getConfiguration().fontScale > 1.25f;
        LinearLayout actions = stack ? column() : row();
        actions.setPadding(0,dp(8),0,dp(8));
        actions.addView(action("초대 코드로 참여", true, () -> {
            stopWatching(); mode = "join"; code = ""; render();
        }), stack ? new LinearLayout.LayoutParams(-1,-2) : weight());
        if (!guest) {
            LinearLayout.LayoutParams spacing = stack ? new LinearLayout.LayoutParams(-1,-2) : weight();
            if (stack) spacing.topMargin = dp(8); else spacing.leftMargin = dp(8);
            actions.addView(action("그룹 만들기", false, () -> {
                stopWatching(); creationId = GroupStore.newId(); groupName = ""; mode = "create"; render();
            }), spacing);
        }
        body.addView(actions);
        if (!groups.isEmpty()) text(body, "참여 중인 그룹  " + groups.size(), 16, true).setPadding(dp(2),dp(16),0,dp(4));
        if (!status.isEmpty()) button(body, "새로고침", false, this::watch);
        if (groups.isEmpty() && status.isEmpty()) {
            LinearLayout empty = card(body);
            text(empty,"아직 참여한 그룹이 없어요.",16,true);
            note(empty,"그룹장에게 받은 5자리 초대 코드를 입력해 보세요.");
        }
        for (DocumentSnapshot g : groups) {
            LinearLayout card = card(body);
            LinearLayout line = row();
            boolean owner = GroupStore.owner(g, uid);
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_group_outline);
            icon.setColorFilter(getColor(R.color.planner_accent));
            icon.setPadding(dp(8),dp(8),dp(8),dp(8));
            icon.setBackground(background(owner ? R.color.lavender : R.color.lavender_soft, 14));
            if (!stack && getResources().getConfiguration().screenWidthDp >= 360)
                line.addView(icon,dp(40),dp(40));
            LinearLayout copy = column();
            copy.setPadding(icon.getParent() == null ? 0 : dp(12), 0, dp(8), 0);
            TextView name = text(copy, g.getString("name"), 16, true);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            note(copy, (owner ? "관리자" : "멤버") + " · " + GroupStore.members(g).size() + "명");
            line.addView(copy, weight());
            Runnable open = () -> {
                if (op.busy) return;
                groupId = g.getId(); selected = null; mode = "group"; tasks.clear();
                resetCalendar(); status = ""; render(); watch();
            };
            Button openButton = action("그룹 열기", false, open);
            openButton.setContentDescription(g.getString("name") + " 그룹 열기");
            if (stack) copy.addView(openButton); else line.addView(openButton);
            card.addView(line);
            card.setOnClickListener(v -> open.run());
            card.setFocusable(true);
            PlannerUi.feedback(card);
        }
    }

    private void createForm() {
        nameInput = input(body, "그룹 이름", groupName, false);
        text(body, "그룹을 만들면 관리자가 돼요. 최대 100명까지 참여할 수 있어요.", 14, false);
        button(body, "만들기", true, () -> {
            remember(); String name = groupName.trim();
            if (name.isEmpty() || name.length() > 60) { nameInput.setError("그룹 이름을 1~60자로 입력해 주세요"); return; }
            if (creationId.isEmpty()) creationId = GroupStore.newId();
            groupId = creationId;
            final String id = groupId, user = uid, nickname = GroupStore.displayName();
            submit("group", "그룹을 만들었어요. 설정에서 초대 코드를 복사하세요.", () -> GroupStore.create(id, name, user, nickname));
        });
    }
    private void joinForm() {
        boolean guest = GroupStore.guest();
        note(body, "영문과 숫자 5자리를 입력하세요. 대소문자는 구분하지 않아요.");
        if (guest) {
            nicknameInput = input(body, "닉네임", nickname, false);
            nicknameInput.setSingleLine(true);
            nicknameInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
            nicknameInput.setHint("학급에서 사용할 이름");
        }
        codeInput = input(body, "초대 코드", code, false);
        codeInput.setHint("영문·숫자 5자리");
        codeInput.setGravity(Gravity.CENTER);
        codeInput.setMinimumHeight(dp(66));
        codeInput.setTextSize(20);
        codeInput.setLetterSpacing(0.08f);
        codeInput.setSingleLine(true);
        codeInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
            android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        button(body, "코드 붙여넣기", false, () -> {
            ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
            CharSequence item = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            String value = item == null ? "" : InviteCode.parse(item.toString());
            if (value.length() != 5) { codeInput.setError("초대 코드를 먼저 복사해 주세요"); return; }
            codeInput.setText(value);
            codeInput.setSelection(value.length());
        });
        note(body, guest ? "닉네임은 멤버에게 보여요. 로그아웃이나 앱 삭제 전에 게스트 계정을 회원으로 전환해 주세요."
            : "참여하면 내 이름이 멤버에게 보여요.");
        button(body, "그룹 참여하기", true, () -> {
            remember(); String value = InviteCode.parse(code);
            if (guest && nickname.trim().isEmpty()) { nicknameInput.setError("닉네임을 입력해 주세요"); nicknameInput.requestFocus(); return; }
            if (value.length() != 5) { codeInput.setError("초대 코드 5자리를 확인해 주세요"); return; }
            final String user = uid, display = guest ? nickname.trim() : GroupStore.displayName();
            submit("group", "그룹에 참여했어요.", () -> GroupStore.join(value, user, display));
        });
    }
    private void resetCalendar() {
        selectedDay = GroupCalendar.day(System.currentTimeMillis()).getTimeInMillis();
        dayOnly = false;
        allDates = false;
    }

    private void groupView() {
        Calendar day = GroupCalendar.day(selectedDay);
        int dayKey = GroupCalendar.key(day);
        Map<Integer, Integer> counts = new HashMap<>(), pending = new HashMap<>();
        List<DocumentSnapshot> visible = new ArrayList<>();
        for (DocumentSnapshot task : tasks) {
            int key = GroupCalendar.key(GroupCalendar.day(number(task, "dueMillis")));
            counts.put(key, counts.containsKey(key) ? counts.get(key) + 1 : 1);
            if (!Boolean.TRUE.equals(task.getBoolean("complete")) && !GroupProgress.done(this,uid,groupId,task.getId()))
                pending.put(key,pending.containsKey(key) ? pending.get(key)+1 : 1);
            if (allDates || (dayOnly ? key == dayKey : key / 100 == dayKey / 100)) visible.add(task);
        }
        body.addView(new GroupCalendar(this, selectedDay, counts, pending, (date, filterDay) -> {
            selectedDay = date; dayOnly = filterDay; allDates = false; renderKeepingScroll();
        }));
        LinearLayout tools = row();
        tools.setPadding(0, dp(8), 0, 0);
        String caption = allDates ? "전체 일정" : dayOnly
            ? new SimpleDateFormat("M월 d일", Locale.KOREAN).format(day.getTime()) : (day.get(Calendar.MONTH)+1) + "월 일정";
        tools.addView(label(caption + " · " + visible.size() + "개", 15, true), weight());
        tools.addView(action("오늘", false, () -> { resetCalendar(); dayOnly = true; render(); }));
        tools.addView(new Space(this), dp(8), 1);
        tools.addView(action(allDates ? "월별" : "전체", false, () -> {
            dayOnly = false; allDates = !allDates; render();
        }));
        body.addView(tools);
        if (admin()) {
            button(body, "그룹 수행평가 등록", true, () -> {
                if (!admin()) return;
                clearDraft();
                due = selectedDay;
                taskId = GroupStore.newId();
                mode = "form";
                render();
            });
        }
        HolidayInfo holiday = HolidayInfo.forDay(day);
        if (dayOnly && holiday != null) note(body, holiday.shortName);
        if (!status.isEmpty()) button(body, "새로고침", false, this::watch);
        else if (!tasksReady) note(body, "일정을 불러오는 중이에요.");
        else if (visible.isEmpty()) note(card(body), admin() ? "이 기간에는 등록된 일정이 없어요." : "아직 일정이 없어요. 관리자가 등록하면 여기에 표시돼요.");
        if (!visible.isEmpty()) note(body, "체크하면 이 기기에서 나에게만 제출 완료로 표시돼요.");
        for (DocumentSnapshot task : visible) {
            LinearLayout item = card(body);
            LinearLayout line = row();
            final String user = uid, group = groupId;
            boolean mine = GroupProgress.done(this, user, group, task.getId());
            CheckBox check = new CheckBox(this);
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.planner_accent)));
            check.setContentDescription(task.getString("title") + ", 내 완료 표시");
            check.setChecked(mine);
            check.setSaveEnabled(false);
            line.addView(check, dp(48), dp(48));
            LinearLayout copy = column();
            TextView title = text(copy, task.getString("title"), 16, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            long time = number(task, "dueMillis");
            TextView meta = note(copy, new SimpleDateFormat("M.d (E)", Locale.KOREAN).format(time) +
                " · " + task.getString("subject") + " · " + task.getString("period"));
            meta.setMaxLines(2);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(copy, weight());
            TextView state = badge("");
            showProgress(state, task, mine);
            check.setOnClickListener(v -> {
                boolean checked = check.isChecked();
                if (changeProgress(user, group, task, checked)) { showProgress(state, task, checked); renderKeepingScroll(); }
                else check.setChecked(!checked);
            });
            if (getResources().getConfiguration().fontScale > 1.3f) copy.addView(state);
            else line.addView(state);
            item.addView(line);
            item.setFocusable(true);
            item.setOnClickListener(v -> showTask(task));
            PlannerUi.feedback(item);
        }
    }

    private void showProgress(TextView badge, DocumentSnapshot task, boolean mine) {
        long time = number(task, "dueMillis");
        boolean closed = Boolean.TRUE.equals(task.getBoolean("complete"));
        boolean late = !mine && !closed && time < GroupCalendar.day(System.currentTimeMillis()).getTimeInMillis();
        badge.setText(mine ? "제출 완료" : closed ? "일정 종료" : remaining(time));
        badge.setBackground(background(mine ? R.color.completed : late ? R.color.danger_soft : R.color.lavender_soft, 14));
        badge.setTextColor(getColor(mine ? R.color.planner_done : late ? R.color.danger : R.color.planner_accent));
    }

    private boolean changeProgress(String user, String group, DocumentSnapshot task, boolean mine) {
        if (!active || selected == null || !uid.equals(user) || !groupId.equals(group) || !tasks.contains(task)
                || !GroupProgress.set(this, user, group, task.getId(), mine)) return false;
        GroupReminderJob.configure(this, true);
        return true;
    }

    private void showTask(DocumentSnapshot task) {
        if (op.busy || selected == null) return;
        boolean done = Boolean.TRUE.equals(task.getBoolean("complete"));
        long time = number(task, "dueMillis");
        LinearLayout panel = column();
        panel.setPadding(dp(18),dp(12),dp(18),dp(16));
        panel.setBackground(background(R.color.surface_primary, 22));
        text(panel, task.getString("title"), 19, true);
        note(panel, date(time) + " · " + task.getString("period"));
        text(panel, task.getString("subject") + " · " + (done ? "일정 종료" : remaining(time)), 14, true);
        String details = task.getString("detail");
        if (details != null && !details.isEmpty()) text(panel, details, 15, false);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(scroll);
        final String group = groupId, id = task.getId(), user = uid;
        boolean mine = GroupProgress.done(this, user, group, id);
        note(panel, "내 제출 표시는 이 기기에만 저장돼요. 완료한 과제는 알림을 받지 않아요.");
        button(panel, mine ? "내 제출 취소" : "내 제출 완료", true, () -> {
            dialog.dismiss();
            if (changeProgress(user, group, task, !mine)) {
                renderKeepingScroll();
            }
        });
        if (admin()) {
            button(panel, done ? "그룹 일정 다시 열기" : "그룹 일정 종료", false, () -> {
                dialog.dismiss();
                new AlertDialog.Builder(this).setTitle(done ? "그룹 일정을 다시 열까요?" : "그룹 일정을 종료할까요?")
                    .setMessage(done ? "멤버별 설정에 따라 알림을 다시 보내요. 개인 제출 표시는 유지돼요." : "반 전체의 이 과제 알림이 멈춰요. 개인 제출 표시는 유지돼요.")
                    .setNegativeButton("취소", null).setPositiveButton("변경", (d, w) -> {
                        if (!active || !admin() || !group.equals(groupId) || !tasks.contains(task)) return;
                        submit("group", "그룹 일정 상태를 변경했어요.", () ->
                            GroupStore.closeTask(group, id, !done, user, GroupStore.version(task)));
                    }).show();
            });
            LinearLayout edits = row();
            edits.setPadding(0,dp(8),0,0);
            edits.addView(action("수정", false, () -> { dialog.dismiss(); if (admin()) edit(task); }), weight());
            Button delete = action("삭제", false, () -> {
                dialog.dismiss();
                new AlertDialog.Builder(this).setTitle("‘" + task.getString("title") + "’ 일정을 삭제할까요?")
                    .setMessage("모든 멤버의 캘린더에서 사라져요.").setNegativeButton("취소", null)
                    .setPositiveButton("삭제", (d,w) -> {
                        if (admin() && group.equals(groupId)) submit("group", "일정을 삭제했어요.",
                            () -> GroupStore.deleteAssignment(group, id, user));
                    }).show();
            });
            delete.setTextColor(getColor(R.color.danger));
            LinearLayout.LayoutParams right = weight();
            right.leftMargin = dp(8);
            edits.addView(delete, right);
            panel.addView(edits);
        }
        button(panel, "닫기", false, dialog::dismiss);
        taskDialog = dialog;
        openTaskId = id; openVersion = GroupStore.version(task);
        dialog.setOnDismissListener(d -> { if (taskDialog == dialog) taskDialog = null; });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(Math.min(dp(420), getResources().getDisplayMetrics().widthPixels - dp(32)), -2);
        }
    }

    private void edit(DocumentSnapshot task) {
        clearDraft(); editing = true; taskId = task.getId(); title = task.getString("title"); subject = task.getString("subject"); detail = task.getString("detail");
        due = number(task, "dueMillis"); complete = Boolean.TRUE.equals(task.getBoolean("complete"));
        editVersion = GroupStore.version(task);
        period = Periods.index(this,task.getString("period"));
        mode = "form"; render();
    }
    private String groupNotice() {
        return selected.getString("name") + " · 그룹 멤버에게만 보여요.";
    }
    private void assignmentForm() {
        formGroupNote = note(body, awaitingServer ? "연결을 확인하고 있어요. 입력한 내용은 유지돼요." : groupNotice());
        conflictPanel = column();
        body.addView(conflictPanel);
        titleInput = input(body, "과제명", title, false);
        button(body, "날짜 · " + date(due), false, () -> {
            remember(); Calendar c = Calendar.getInstance(); c.setTimeInMillis(due);
            new DatePickerDialog(this, (v, y, m, d) -> {
                c.clear(); c.set(y, m, d); due = c.getTimeInMillis(); render();
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
        subjectInput = input(body, "과목", subject, false);
        text(body, "교시", 14, true);
        periodInput = new Spinner(this);
        periodInput.setContentDescription("교시");
        periodInput.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
            getResources().getStringArray(R.array.assignment_periods)));
        periodInput.setBackground(background(R.color.surface_primary, 16));
        periodInput.setEnabled(!op.busy);
        periodInput.setMinimumHeight(dp(48)); periodInput.setSelection(Math.max(0, Math.min(period, periodInput.getCount() - 1))); body.addView(periodInput);
        detailInput = input(body, "세부 내용", detail, true);
        formSave = button(body, "그룹 일정 저장", true, () -> {
            if (!admin() || awaitingServer) return;
            remember();
            if (title.trim().isEmpty()) { titleInput.setError("과제명을 입력해 주세요"); return; }
            if (subject.trim().isEmpty()) { subjectInput.setError("과목을 입력해 주세요"); return; }
            if (period == 0) { Toast.makeText(this, "교시를 선택해 주세요", Toast.LENGTH_SHORT).show(); return; }
            final String group = groupId, user = uid, id = taskId.isEmpty() ? GroupStore.newId() : taskId; taskId = id;
            try {
                Map<String, Object> values = AssignmentPublication.fields(id, user, title.trim(), subject.trim(), periodInput.getSelectedItem().toString(), detail, due, complete);
                submit("group", "그룹 일정을 저장했어요.", () -> GroupStore.writeTask(group, id, values, user, !editing, editVersion));
            } catch (IllegalArgumentException e) { Toast.makeText(this, "과제명은 200자, 과목은 100자, 내용은 10,000자 이내로 입력해 주세요", Toast.LENGTH_LONG).show(); }
        });
        if (awaitingServer) formSave.setEnabled(false);
        updateConflict();
    }
    private void membersView() {
        Map<String, String> names = GroupStore.names(selected);
        List<String> members = GroupStore.members(selected);
        String leaderId = selected.getString("ownerUid");
        members.remove(leaderId);
        members.add(0, leaderId);
        text(body, "참여 멤버 " + members.size() + "명", 16, true);
        LinearLayout list = card(body);
        for (String member : members) {
            boolean leader = member.equals(leaderId);
            String name = names.containsKey(member) ? names.get(member) : "멤버";
            LinearLayout line = row();
            line.setMinimumHeight(dp(60));
            LinearLayout copy = column();
            TextView display = label(name + (member.equals(uid) ? " (나)" : ""), 15, true);
            display.setPadding(0, dp(6), dp(6), dp(6));
            copy.addView(display);
            line.addView(copy, weight());
            TextView role = badge(leader ? "관리자" : "멤버");
            if (getResources().getConfiguration().screenWidthDp < 360 ||
                    getResources().getConfiguration().fontScale > 1.2f) copy.addView(role);
            else line.addView(role);
            if (admin() && !leader) {
                Button remove = action("내보내기", false, () ->
                    confirmRemoval(member, name + " 님을 내보낼까요?", "내보낸 멤버는 같은 코드로 다시 참여할 수 없어요.", false));
                remove.setContentDescription(name + " 님 내보내기");
                remove.setTextColor(getColor(R.color.danger));
                remove.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                line.addView(remove);
            }
            list.addView(line);
        }
    }

    private void showInvite() {
        showInvite(false);
    }
    private void showInvite(boolean rotate) {
        if (selected == null || !uid.equals(GroupStore.uid())) return;
        final String id = groupId, user = uid;
        TextView display = label("코드를 불러오는 중이에요.", 15, true);
        display.setGravity(Gravity.CENTER);
        display.setPadding(dp(12), dp(16), dp(12), dp(12));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("그룹 초대 코드")
            .setView(display).setNegativeButton("닫기", null)
            .setNeutralButton("공유", null).setPositiveButton("복사", null).show();
        inviteDialog = dialog;
        Button share = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        Button copy = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        share.setEnabled(false);
        copy.setEnabled(false);
        dialog.setOnDismissListener(d -> { if (inviteDialog == dialog) inviteDialog = null; });
        (rotate ? GroupStore.rotateInvite(id,user) : GroupStore.invite(id, user)).addOnCompleteListener(task -> {
            if (!active || !dialog.isShowing() || !user.equals(GroupStore.uid()) || !id.equals(groupId)) return;
            if (!task.isSuccessful()) {
                display.setText("코드를 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.");
                return;
            }
            DocumentSnapshot snapshot = task.getResult();
            String value = snapshot.getString("code");
            if (value == null) { display.setText("다시 시도해 주세요."); return; }
            display.setTextSize(30);
            display.setLetterSpacing(0.1f);
            display.setTextColor(getColor(R.color.planner_accent));
            display.setText(value);
            dialog.setTitle(rotate ? "새 그룹 초대 코드" : "그룹 초대 코드");
            share.setEnabled(true);
            copy.setEnabled(true);
            share.setOnClickListener(v -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, value);
                startActivity(Intent.createChooser(send, "초대 코드 공유"));
            });
            copy.setOnClickListener(v -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("그룹 초대 코드", value));
                dialog.dismiss();
                Toast.makeText(this, "초대 코드를 복사했어요", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void settingsView() {
        LinearLayout info = card(body);
        text(info, selected.getString("name"), 17, true);
        note(info, GroupStore.members(selected).size() + "명 참여 · 관리자만 일정을 등록하고 변경할 수 있어요.");
        if (admin()) button(info, "그룹 이름 변경", false, () -> rename(true));
        if (GroupStore.guest()) {
            note(info, "로그아웃하거나 앱을 삭제하면 게스트 계정을 복구할 수 없어요.");
            button(info, "회원으로 전환", false, () -> startActivity(new Intent(this, AuthActivity.class)));
        } else {
            LinearLayout invites = card(body);
            text(invites, "멤버 초대", 16, true);
            note(invites, "코드는 만료되지 않아요. 초대할 사람에게만 알려 주세요.");
            button(invites, "초대 코드", true, this::showInvite);
            if (admin()) button(invites, "초대 코드 변경", false, () -> {
                String target = groupId;
                new AlertDialog.Builder(this).setTitle("새 초대 코드를 만들까요?")
                    .setMessage("이전 5자리 코드는 사용할 수 없게 돼요. 참여 중인 멤버는 그대로예요.")
                    .setNegativeButton("취소", null).setPositiveButton("변경", (d,w) -> {
                        if (active && admin() && target.equals(groupId)) showInvite(true);
                    }).show();
            });
        }
        boolean alerts = ReminderScheduler.prefs(this).getBoolean(ReminderScheduler.ENABLED, false)
            && ReminderScheduler.allowed(this);
        note(info, alerts ? "그룹 알림 켜짐" : "그룹 알림 꺼짐 · 하단 ‘알림’에서 설정하세요.");
        LinearLayout profile = card(body);
        text(profile, "내 표시 이름", 15, true);
        note(profile, GroupStore.names(selected).get(uid));
        button(profile, "표시 이름 변경", false, () -> rename(false));
        if (!admin()) {
            Button leave = button(body, "그룹 탈퇴", false, () ->
                confirmRemoval(uid, "그룹에서 탈퇴할까요?", "그룹 일정은 더 이상 볼 수 없어요. 개인 수행평가는 그대로 유지돼요.", true));
            leave.setTextColor(getColor(R.color.danger));
            leave.setBackground(background(R.color.danger_soft,16));
            PlannerUi.feedback(leave);
        }
    }

    private void rename(boolean groupName) {
        final String id = groupId, user = uid;
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setText(groupName ? selected.getString("name") : GroupStore.names(selected).get(user));
        field.setSelectAllOnFocus(true);
        field.setContentDescription(groupName ? "그룹 이름" : "내 표시 이름");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(groupName ? "그룹 이름 변경" : "이 그룹에서 쓸 이름")
            .setView(field).setNegativeButton("취소", null).setPositiveButton("저장", null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty() || value.length() > 60) { field.setError("이름을 1~60자로 입력해 주세요"); return; }
            dialog.dismiss();
            if (!id.equals(groupId) || !uid.equals(user) || selected == null || (groupName && !admin())) return;
            submit("settings", "이름을 변경했어요.", () -> GroupStore.rename(id, user, value, groupName));
        });
    }

    private void confirmRemoval(String member, String title, String message, boolean leaving) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("취소", null)
            .setPositiveButton(leaving ? "탈퇴" : "내보내기", (d, w) -> {
                final String group = groupId, user = uid;
                submit(leaving ? "list" : "members", leaving ? "그룹에서 탈퇴했어요." : "멤버를 내보냈어요.",
                    () -> GroupStore.leaveOrRemove(group, member, user));
            }).show();
    }
    @Override public void onBackPressed() { back(); }
    private void navigate(int target) {
        if (target == PlannerNavigation.GROUP && "list".equals(mode)) {
            ((ScrollView)body.getParent()).smoothScrollTo(0,0);
            return;
        }
        confirmLeaving(() -> {
            if (target == PlannerNavigation.ACCOUNT) {
                if ("create".equals(mode) || "join".equals(mode) || "form".equals(mode)) goBack();
                PlannerNavigation.openScreen(this,target);
                return;
            }
            if (target == PlannerNavigation.GROUP) {
                waiting = false;
                clearDraft();
                code = nickname = groupId = status = "";
                mode = "list";
                selected = null;
                tasks.clear();
                render();
                watch();
            } else PlannerNavigation.openScreen(this,target);
        });
    }

    private void back() { confirmLeaving(this::goBack); }

    private void confirmLeaving(Runnable leave) {
        remember();
        boolean dirty = "form".equals(mode) || ("create".equals(mode) && !groupName.trim().isEmpty())
            || ("join".equals(mode) && (!code.trim().isEmpty() || !nickname.trim().isEmpty()));
        if (dirty || (waiting && op.busy)) {
            new AlertDialog.Builder(this).setTitle(op.busy ? "화면을 나갈까요?" : "작성을 그만둘까요?")
                .setMessage(op.busy ? "진행 중인 요청은 취소되지 않아요. 돌아와서 결과를 확인해 주세요." : "저장하지 않은 입력은 사라져요.")
                .setNegativeButton("계속 작성", null).setPositiveButton("나가기", (d,w) -> leave.run()).show();
        } else leave.run();
    }
    private void goBack() {
        waiting = false; // Leaving the view does not cancel the request or navigate back on completion.
        String previous = mode; clearDraft();
        if ("join".equals(previous)) { nickname = ""; code = ""; }
        if ("list".equals(previous)) { finish(); return; }
        if ("form".equals(previous) || "members".equals(previous) || "settings".equals(previous)) mode = "group";
        else { mode = "list"; groupId = ""; selected = null; tasks.clear(); }
        status = ""; render();
        if ("list".equals(mode) || selected == null) watch();
    }
    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBaselineAligned(false);
        return r;
    }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        c.setBackground(background(R.color.surface_primary, 22));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        parent.addView(c, params);
        return c;
    }
    private TextView label(String value, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(getColor(R.color.text_primary));
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }
    private TextView badge(String value) {
        TextView t = label(value, 12, true);
        t.setTextColor(getColor(R.color.planner_accent));
        t.setBackground(background(R.color.lavender_soft, 14));
        t.setPadding(dp(9), dp(5), dp(9), dp(5));
        return t;
    }
    private TextView text(LinearLayout parent, String value, int size, boolean bold) {
        TextView t = label(value, size, bold);
        t.setPadding(0, dp(6), 0, dp(5));
        parent.addView(t, new LinearLayout.LayoutParams(-1,-2));
        return t;
    }
    private TextView note(LinearLayout parent, String value) {
        TextView t = text(parent, value, 14, false);
        t.setTextColor(getColor(R.color.text_secondary));
        return t;
    }
    private EditText input(LinearLayout parent, String label, String value, boolean multi) {
        text(parent,label,14,true); EditText e = new EditText(this); e.setText(value); e.setTextSize(16); e.setContentDescription(label);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (multi ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
        e.setMinHeight(dp(multi ? 96 : 52)); e.setPadding(dp(14),dp(12),dp(14),dp(12)); e.setBackground(background(R.color.surface_primary,16));
        PlannerUi.field(e,R.color.surface_primary);
        if (!multi) e.setSingleLine(true);
        e.setEnabled(!op.busy);
        parent.addView(e,new LinearLayout.LayoutParams(-1,-2)); return e;
    }
    private Button action(String label, boolean primary, Runnable click) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setMinimumWidth(dp(48));
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setTextColor(getColor(primary ? R.color.surface_primary : R.color.planner_accent));
        b.setBackground(background(primary ? R.color.planner_accent : R.color.lavender_soft, 16));
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setEnabled(!op.busy);
        PlannerUi.feedback(b);
        b.setOnClickListener(v -> click.run());
        return b;
    }
    private Button button(LinearLayout parent, String label, boolean primary, Runnable click) {
        Button b = action(label, primary, click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.topMargin = dp(8);
        parent.addView(b, params);
        return b;
    }
    private GradientDrawable background(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(getColor(color)); d.setCornerRadius(dp(radius)); return d; }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private long number(DocumentSnapshot d, String field) { Long n = d.getLong(field); return n == null ? 0 : n; }
    private String date(long time) { return new SimpleDateFormat("yyyy년 M월 d일",Locale.KOREAN).format(new Date(time)); }
    private String remaining(long time) {
        Calendar now=Calendar.getInstance(), end=Calendar.getInstance(); end.setTimeInMillis(time);
        for (Calendar c : new Calendar[]{now,end}) { c.set(Calendar.HOUR_OF_DAY,12); c.set(Calendar.MINUTE,0); c.set(Calendar.SECOND,0); c.set(Calendar.MILLISECOND,0); }
        long days = Math.round((end.getTimeInMillis()-now.getTimeInMillis())/86400000.0);
        return days == 0 ? "오늘" : days > 0 ? "D-"+days : "날짜 지남";
    }
}
