package com.reportcalendar.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PHOTO_REQUEST_CODE = 4001;
    private static final String PREFS = "report_calendar_native";
    private static final String STATE_OWNER = "planner_owner_uid";
    private String plannerUid;
    private boolean switchingAccount;
    private boolean waitingForPhoto;
    private final FirebaseAuth.AuthStateListener accountWatch = ignored -> checkAccount();
    private static final String KEY_REMINDER_DAYS = "reminder_days";
    private static final String KEY_REMINDER_TIME = "reminder_time";
    private static final String STATE_TITLE = "state_title";
    private static final String STATE_CUSTOM_SUBJECT = "state_custom_subject";
    private static final String STATE_PERIOD_INDEX = "state_period_index";
    private static final String STATE_DETAIL = "state_detail";
    private static final String STATE_INITIAL_DUE = "state_initial_due";
    private static final String STATE_DUE_MILLIS = "state_due_millis";
    private static final String STATE_PHOTOS = "state_photos";
    private static final String STATE_EDITING_ID = "state_editing_id";
    private static final String STATE_FORM_VISIBLE = "state_form_visible";
    private static final String STATE_REMINDER_VISIBLE = "state_reminder_visible";
    private static final String STATE_REMINDER_DRAFT_DAYS = "state_reminder_draft_days";
    private static final String STATE_REMINDER_DRAFT_TIME = "state_reminder_draft_time";
    private static final String STATE_VISIBLE_MONTH = "state_visible_month";
    private static final String STATE_SELECTED_DAY = "state_selected_day";

    private final List<Assignment> assignments = new ArrayList<>();
    private final List<Uri> selectedPhotos = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREAN);
    private final SimpleDateFormat shortDateFormat = new SimpleDateFormat("M월 d일", Locale.KOREAN);

    private SharedPreferences prefs;
    private FirebaseAuth firebaseAuth;
    private ScrollView rootScrollView;
    private LinearLayout content;
    private View dashboardSection;
    private View weekSection;
    private View formSection;
    private View calendarSection;
    private View reminderSection;
    private LinearLayout formBody;
    private LinearLayout reminderBody;
    private static final int HOME = 0, MONTH = 1, FORM = 2, GROUP = 3, REMINDERS = 4;
    private static final int WEEK = 0, UPCOMING = 1, DONE = 2;
    private int page, returnPage, filter;
    private static final int ALL = 0, PERSONAL = 1, CLASS = 2;
    private int scope;
    private final HomeGroups homeGroups = new HomeGroups();
    private final List<Assignment> shared = new ArrayList<>();
    private final TextView[] scopes = new TextView[3];
    private TextView groupStatus;
    private Button importButton, recoverButton, resumeDraft;
    private LinearLayout recentSubjects;
    private String loadedJson;
    private boolean damaged, saving;
    private String groupMessage = "";
    private Uri reconnecting;
    private AlertDialog importDialog;
    private LinearLayout bottomBar, formActions, dayAgenda;
    private WeekStrip weekStrip;
    private View appHeader;
    private LinearLayout undoBar;
    private TextView undoText;
    private Button undoButton, reminderSave, reminderOff;
    private final Runnable hideUndo = () -> undoBar.setVisibility(View.GONE);
    private final TextView[] quickDates = new TextView[3];
    private final int[] scrollOffsets = new int[5];
    private final TextView[] tabs = new TextView[5];
    private final TextView[] filters = new TextView[3];
    private TextView dateHeading, nearestBadge, listHeading;
    private Button accountButton, retryPublication;
    private ImageButton menuButton;
    private Object backCallback;
    private LinearLayout weekList;
    private GridLayout calendarGrid;
    private TextView monthTitle;
    private TextView nearestText;
    private TextView nearestMetaText;
    private LinearLayout nearestCard;
    private LinearLayout overdueCard;
    private TextView overdueText;
    private TextView brandSubtitle;
    private TextView formHeading;
    private TextView photoCountText;
    private HorizontalScrollView photoPreviewScroll;
    private LinearLayout photoPreviewList;
    private TextView reminderSummary;
    private LinearLayout reminderSystemSettings;
    private Button reminderMoreButton;
    private EditText titleInput;
    private EditText detailInput;
    private EditText subjectInput;
    private Spinner periodSpinner;
    private TextView publicationStatus;
    private final Runnable publicationObserver = () -> {
        AssignmentSync sync = AssignmentSync.get(this);
        boolean pending = sync.hasPendingChanges();
        publicationStatus.setText(sync.status());
        publicationStatus.setVisibility(pending ? View.VISIBLE : View.GONE);
        retryPublication.setVisibility(pending ? View.VISIBLE : View.GONE);
    };
    private TextView periodErrorText;
    private Spinner reminderDaySpinner;
    private Button dueDateButton;
    private Button formSaveButton;
    private Button formCancelButton;
    private Button reminderTimeButton;
    private Calendar selectedDueDate;
    private long initialDueMillis;
    private Calendar visibleMonth;
    private Calendar selectedCalendarDay;
    private Assignment editingAssignment;
    private String editingAssignmentId;
    private int reminderDraftDays;
    private String reminderDraftTime;
    private long lastTodayMillis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        FirebaseApp.initializeApp(this);
        firebaseAuth = FirebaseAuth.getInstance();
        plannerUid = PersonalCalendar.currentUid();
        resetDueDate(startOfToday());
        visibleMonth = startOfToday();
        visibleMonth.set(Calendar.DAY_OF_MONTH, 1);
        selectedCalendarDay = startOfToday();
        lastTodayMillis = startOfToday().getTimeInMillis();
        getWindow().setStatusBarColor(color(R.color.app_background));
        if (!AssignmentSync.get(this).migrate() || !PersonalCalendar.prepare(prefs, plannerUid)) {
            Toast.makeText(this, "과제를 안전하게 불러오지 못했어요. 저장 공간을 확인하고 다시 열어 주세요.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        loadAssignments();
        buildUi();
        if (savedInstanceState != null && plannerUid.equals(savedInstanceState.getString(STATE_OWNER))) {
            waitingForPhoto = savedInstanceState.getBoolean("waiting_for_photo");
            restoreTransientState(savedInstanceState);
            filter = savedInstanceState.getInt("agenda_filter", WEEK);
            scope = savedInstanceState.getInt("scope",ALL);
            reconnecting = savedInstanceState.getParcelable("reconnect");
            // Restore the current page before rendering so entering FORM doesn't overwrite its origin.
            page = savedInstanceState.getInt("planner_page", HOME);
            returnPage = savedInstanceState.getInt("editor_origin", HOME);
        } else {
            updateFormMode();
        }
        refreshUi();
        showPage(page);
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        // Android's own EditText/Spinner hierarchy must also belong to this account.
        if (plannerUid.equals(state.getString(STATE_OWNER))) super.onRestoreInstanceState(state);
    }

    private boolean checkAccount() {
        if (isFinishing() || isDestroyed() || switchingAccount) return false;
        if (plannerUid.equals(PersonalCalendar.currentUid())) return true;
        // Drop stale dialogs, undo callbacks and form views together before showing another user.
        switchingAccount = true;
        getWindow().getDecorView().setVisibility(View.INVISIBLE);
        recreate();
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!checkAccount()) return;
        firebaseAuth.addAuthStateListener(accountWatch);
        AuthController.get(this).foreground();
        updateAccount();
        homeGroups.start(plannerUid, this::updateGroups);
        AssignmentSync.get(this).observe(publicationObserver);
        AssignmentSync.get(this).retry();
        ReminderScheduler.reschedule(this);
        refreshReminderSummary();
        long todayMillis = startOfToday().getTimeInMillis();
        if (lastTodayMillis != 0 && todayMillis != lastTodayMillis) {
            lastTodayMillis = todayMillis;
            refreshHeaderSummary();
            refreshNearest();
            refreshWeek();
            refreshCalendar();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("reviewLocal",false) && checkAccount()) {
            scope = PERSONAL;
            filter = UPCOMING;
            refreshHome();
            showPage(HOME);
        }
    }

    @Override
    protected void onPause() {
        homeGroups.stop();
        if (titleInput != null && !saving) keepDraft();
        firebaseAuth.removeAuthStateListener(accountWatch);
        AssignmentSync.get(this).unobserve(publicationObserver);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_OWNER, plannerUid);
        outState.putBoolean("waiting_for_photo", waitingForPhoto);
        outState.putInt("planner_page", page);
        outState.putInt("editor_origin", returnPage);
        outState.putInt("agenda_filter", filter);
        outState.putInt("scope",scope);
        outState.putParcelable("reconnect",reconnecting);
        putDraft(outState);
    }

    private void putDraft(Bundle outState) {
        outState.putString(STATE_TITLE, titleInput == null ? "" : titleInput.getText().toString());
        outState.putString(STATE_CUSTOM_SUBJECT, subjectInput.getText().toString());
        outState.putInt(STATE_PERIOD_INDEX, periodSpinner == null ? 0 : periodSpinner.getSelectedItemPosition());
        outState.putString(STATE_DETAIL, detailInput == null ? "" : detailInput.getText().toString());
        outState.putLong(STATE_INITIAL_DUE, initialDueMillis);
        outState.putLong(STATE_DUE_MILLIS, selectedDueDate == null ? startOfToday().getTimeInMillis() : selectedDueDate.getTimeInMillis());
        ArrayList<String> photoStrings = new ArrayList<>();
        for (Uri uri : selectedPhotos) {
            photoStrings.add(uri.toString());
        }
        outState.putStringArrayList(STATE_PHOTOS, photoStrings);
        outState.putString(STATE_EDITING_ID, editingAssignmentId);
        outState.putBoolean(STATE_FORM_VISIBLE, formBody != null && formBody.getVisibility() == View.VISIBLE);
        outState.putBoolean(STATE_REMINDER_VISIBLE, reminderBody != null && reminderBody.getVisibility() == View.VISIBLE);
        outState.putInt(STATE_REMINDER_DRAFT_DAYS, reminderDraftDays);
        outState.putString(STATE_REMINDER_DRAFT_TIME, reminderDraftTime);
        outState.putLong(STATE_VISIBLE_MONTH, visibleMonth == null ? startOfToday().getTimeInMillis() : visibleMonth.getTimeInMillis());
        outState.putLong(STATE_SELECTED_DAY, selectedCalendarDay == null ? startOfToday().getTimeInMillis() : selectedCalendarDay.getTimeInMillis());
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams flexible() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }

    private void buildUi() {
        LinearLayout screen = column();
        screen.setBackgroundColor(color(R.color.app_background));
        screen.setFitsSystemWindows(true);
        getWindow().setNavigationBarColor(android.os.Build.VERSION.SDK_INT >= 27 ? Color.WHITE : color(R.color.charcoal));
        appHeader = buildHeader();
        screen.addView(appHeader);
        rootScrollView = new ScrollView(this);
        rootScrollView.setFillViewport(true);
        rootScrollView.setVerticalScrollBarEnabled(false);
        screen.addView(rootScrollView, new LinearLayout.LayoutParams(-1, 0, 1));
        content = column();
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        rootScrollView.addView(content, new ScrollView.LayoutParams(-1, -2));
        dashboardSection = buildDashboard();
        weekSection = buildWeekPanel();
        calendarSection = buildCalendarPanel();
        formSection = buildFormPanel();
        reminderSection = buildReminderPanel();
        content.addView(dashboardSection);
        content.addView(weekSection);
        content.addView(calendarSection);
        content.addView(formSection);
        content.addView(reminderSection);
        undoBar = row();
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(dp(16), 0, dp(6), 0);
        undoBar.setBackground(roundRect(color(R.color.charcoal), 0, dp(16)));
        undoBar.setVisibility(View.GONE);
        undoText = text("", 14, Color.WHITE, Typeface.BOLD);
        undoText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        undoBar.addView(undoText, flexible());
        undoButton = compactButton("실행 취소");
        undoButton.setBackgroundColor(Color.TRANSPARENT);
        undoButton.setTextColor(color(R.color.butter_yellow));
        undoBar.addView(undoButton);
        LinearLayout.LayoutParams undoParams = new LinearLayout.LayoutParams(-1,-2);
        undoParams.setMargins(dp(12),dp(4),dp(12),dp(8));
        screen.addView(undoBar, undoParams);
        screen.addView(formActions);
        bottomBar = row();
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(6), dp(6), dp(6), dp(8));
        bottomBar.setBackgroundColor(Color.WHITE);
        bottomBar.setElevation(dp(5));
        addTab(HOME, "홈", R.drawable.ic_home_outline, () -> showPage(HOME));
        addTab(MONTH, largeText() ? "달력" : "캘린더", R.drawable.ic_event_outline, () -> showPage(MONTH));
        addTab(FORM, "등록", R.drawable.ic_add_outline, () -> {
            if (editingAssignmentId != null || hasDraftChanges()) showPage(FORM);
            else if (prefs.contains(PersonalCalendar.DRAFT + plannerUid)) restoreDraft(plannerUid);
            else if (page == MONTH) openNewAssignment((Calendar) selectedCalendarDay.clone());
            else openFormAndScroll();
        });
        addTab(GROUP, "그룹", R.drawable.ic_group_outline, () -> startActivity(new Intent(this, GroupActivity.class)));
        addTab(REMINDERS, "알림", R.drawable.ic_notifications_outline, this::openReminderAndScroll);
        screen.addView(bottomBar);
        setContentView(screen);
    }

    private View buildHeader() {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(6), dp(8), dp(4));
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(tintedDrawable(R.drawable.ic_event_available_outline, Color.WHITE));
        logo.setBackground(roundRect(color(R.color.planner_accent), 0, dp(11)));
        logo.setPadding(dp(5), dp(5), dp(5), dp(5));
        header.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView title = text(getString(R.string.app_name), largeText() ? 12 : 17, color(R.color.text_primary), Typeface.BOLD);
        if (largeText() && getResources().getConfiguration().screenWidthDp < 350)
            title.setText(getString(R.string.app_name).replace(' ', '\n'));
        title.setPadding(dp(8), 0, dp(4), 0);
        if (getResources().getConfiguration().screenWidthDp < 360 || getResources().getConfiguration().fontScale > 1.2f)
            header.removeView(logo);
        header.addView(title, flexible());
        accountButton = secondaryButton("로그인");
        accountButton.setTextSize(13);
        accountButton.setMinWidth(dp(48));
        accountButton.setMinimumWidth(dp(48));
        accountButton.setPadding(dp(8), 0, dp(8), 0);
        accountButton.setTextColor(color(R.color.planner_accent));
        accountButton.setBackground(pill(color(R.color.lavender_soft),0));
        PlannerUi.feedback(accountButton);
        header.addView(accountButton);
        menuButton = iconImageButton(R.drawable.ic_menu, "메뉴 열기", Color.TRANSPARENT, color(R.color.text_primary));
        menuButton.setElevation(0);
        menuButton.setOnClickListener(v -> showNavigationMenu());
        header.addView(menuButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return header;
    }

    private void updateAccount() {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        boolean signedIn = user != null && !user.isAnonymous();
        accountButton.setText(signedIn ? "내 정보" : user != null ? "게스트" : "로그인");
        accountButton.setContentDescription(signedIn ? "마이페이지 열기" : user != null ? "게스트 계정 관리" : "로그인 화면 열기");
        accountButton.setOnClickListener(v -> startActivity(new Intent(this, signedIn ? MyPageActivity.class : AuthActivity.class)));
    }

    private void addTab(int index, String label, int icon, Runnable action) {
        TextView tab = text(label, 12, color(R.color.text_secondary), Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setMinimumHeight(dp(54));
        tab.setMaxLines(2);
        if (android.os.Build.VERSION.SDK_INT >= 26) tab.setAutoSizeTextTypeUniformWithConfiguration(10, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tab.setPadding(0, dp(4), 0, dp(4));
        tab.setCompoundDrawablePadding(dp(3));
        tab.setCompoundDrawablesWithIntrinsicBounds(null, tintedDrawable(icon, Color.WHITE), null, null);
        tab.setOnClickListener(v -> action.run());
        tab.setFocusable(true);
        tabs[index] = tab;
        LinearLayout.LayoutParams params = flexible();
        params.setMargins(dp(2), 0, dp(2), 0);
        bottomBar.addView(tab, params);
    }

    // Keep the same Views mounted, including the unsaved form and alarm settings.
    private void showPage(int next) {
        int previous = page;
        if (next != previous) scrollOffsets[previous] = rootScrollView.getScrollY();
        if (next == previous || next == FORM || previous == FORM) scrollOffsets[next] = 0;
        undoBar.setVisibility(View.GONE);
        if (next == FORM && page != FORM) returnPage = page;
        page = next;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(rootScrollView.getWindowToken(), 0);
        rootScrollView.clearFocus();
        dashboardSection.setVisibility(page == HOME ? View.VISIBLE : View.GONE);
        weekSection.setVisibility(page == HOME ? View.VISIBLE : View.GONE);
        calendarSection.setVisibility(page == MONTH ? View.VISIBLE : View.GONE);
        reminderSection.setVisibility(page == REMINDERS ? View.VISIBLE : View.GONE);
        formSection.setVisibility(page == FORM ? View.VISIBLE : View.GONE);
        formActions.setVisibility(page == FORM ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(page == FORM ? View.GONE : View.VISIBLE);
        appHeader.setVisibility(page == FORM && (largeText() || getResources().getConfiguration().screenHeightDp < 420)
                ? View.GONE : View.VISIBLE);
        if (page == FORM) showFormBody();
        if (page == REMINDERS) reminderBody.setVisibility(View.VISIBLE);
        boolean draft = editingAssignmentId != null || hasDraftChanges() || prefs.contains(PersonalCalendar.DRAFT+plannerUid);
        tabs[FORM].setText(draft ? (getResources().getConfiguration().fontScale > 1.3f ? "계속" : "이어쓰기") : "등록");
        tabs[FORM].setContentDescription(draft ? "수행평가 이어쓰기" : "수행평가 등록");
        for (int i = 0; i < tabs.length; i++) {
            TextView tab = tabs[i];
            tab.setSelected(i == page);
            int ink = i == FORM ? Color.WHITE : color(i == page ? R.color.planner_accent : R.color.text_secondary);
            tab.setTextColor(ink);
            tab.getCompoundDrawables()[1].setTint(ink);
            tab.setBackground(roundRect(i == FORM ? color(R.color.planner_accent)
                : i == page ? color(R.color.lavender_soft) : Color.TRANSPARENT, 0, dp(18)));
            PlannerUi.feedback(tab);
        }
        rootScrollView.scrollTo(0, 0);
        if (scrollOffsets[next] > 0) rootScrollView.post(() -> {
            if (page == next) rootScrollView.scrollTo(0, scrollOffsets[next]);
        });
        if (android.os.Build.VERSION.SDK_INT >= 33) updateBackHandler();
    }

    @android.annotation.TargetApi(33)
    private void updateBackHandler() {
        if (page != HOME && backCallback == null) {
            android.window.OnBackInvokedCallback callback = this::leavePage;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            backCallback = callback;
        } else if (page == HOME && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    private void leavePage() {
        if (saving) return;
        showPage(page == FORM ? returnPage : HOME);
    }

    @Override public void onBackPressed() {
        if (page == HOME) super.onBackPressed();
        else leavePage();
    }

    private View buildDashboard() {
        LinearLayout dashboard = column();
        LinearLayout summary = row();
        summary.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = column();
        dateHeading = text("", largeText() ? 18 : getResources().getConfiguration().screenWidthDp < 350 ? 22 : 25, color(R.color.text_primary), Typeface.BOLD);
        words.addView(dateHeading);
        brandSubtitle = text("", 14, color(R.color.text_secondary), Typeface.NORMAL);
        brandSubtitle.setPadding(0, dp(5), dp(4), 0);
        words.addView(brandSubtitle);
        summary.addView(words, flexible());
        ImageButton search = iconImageButton(R.drawable.ic_find, "개인 과제 검색", Color.WHITE, color(R.color.text_primary));
        search.setOnClickListener(v -> openSearch());
        summary.addView(search, dp(48), dp(48));
        summary.setPadding(0,0,0,dp(16));
        dashboard.addView(summary);
        weekStrip = new WeekStrip(this);
        weekStrip.setPadding(0, 0, 0, dp(14));
        dashboard.addView(weekStrip, new LinearLayout.LayoutParams(-1,-2));
        recoverButton = secondaryButton("저장 오류 · 정상 과제 복구하기");
        recoverButton.setOnClickListener(v -> showRecovery());
        dashboard.addView(recoverButton);
        resumeDraft = secondaryButton("기기에 보관한 초안 이어쓰기");
        resumeDraft.setOnClickListener(v -> restoreDraft(plannerUid));
        dashboard.addView(resumeDraft);
        if (!plannerUid.isEmpty()) {
            LinearLayout source = row();
            String[] labels = {"전체","개인","그룹"};
            for (int i=0;i<labels.length;i++) {
                int index = i;
                TextView tab = text(labels[i],14,color(R.color.text_primary),Typeface.BOLD);
                tab.setGravity(Gravity.CENTER);
                tab.setMinimumHeight(dp(48));
                tab.setFocusable(true);
                tab.setOnClickListener(v -> { scope = index; refreshHome(); });
                source.addView(tab,flexible());
                scopes[i] = tab;
            }
            dashboard.addView(source);
            groupStatus = text("",14,color(R.color.text_secondary),Typeface.NORMAL);
            groupStatus.setMinimumHeight(dp(48));
            groupStatus.setGravity(Gravity.CENTER);
            groupStatus.setOnClickListener(v -> homeGroups.start(plannerUid,this::updateGroups));
            dashboard.addView(groupStatus);
            groupMessage = "그룹 일정 확인 중";
        }

        nearestCard = surfaceCard(color(R.color.planner_hero), 0);
        PlannerUi.feedback(nearestCard);
        nearestCard.setPadding(dp(18), dp(16), dp(16), dp(18));
        nearestCard.setFocusable(true);
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        nearestBadge = text("", 12, color(R.color.planner_accent), Typeface.BOLD);
        nearestBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        nearestBadge.setBackground(pill(Color.WHITE, 0));
        top.addView(nearestBadge);
        TextView label = text(largeText() ? "다음 마감" : "다가오는 수행평가", 13, Color.WHITE, Typeface.BOLD);
        label.setPadding(dp(8), 0, 0, 0);
        top.addView(label, flexible());
        LinearLayout hero = row();
        hero.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout details = column();
        details.addView(top);
        nearestText = text("", 21, Color.WHITE, Typeface.BOLD);
        nearestText.setPadding(0, dp(14), 0, 0);
        nearestText.setMaxLines(2);
        nearestText.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(nearestText);
        hero.addView(details, flexible());
        ImageView illustration = new ImageView(this);
        illustration.setImageResource(R.drawable.ill_planner);
        illustration.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int artSize = dp(getResources().getConfiguration().screenWidthDp < 360 ? 58 : 78);
        if (getResources().getConfiguration().fontScale < 1.2f) hero.addView(illustration, artSize, artSize);
        nearestCard.addView(hero);
        nearestMetaText = text("", 14, color(R.color.planner_subtle), Typeface.NORMAL);
        nearestMetaText.setPadding(0, dp(6), 0, 0);
        nearestCard.addView(nearestMetaText);
        dashboard.addView(nearestCard);
        overdueCard = row();
        overdueCard.setBackground(roundRect(color(R.color.danger_soft), 0, dp(16)));
        overdueCard.setGravity(Gravity.CENTER_VERTICAL);
        overdueCard.setMinimumHeight(dp(48));
        overdueCard.setPadding(dp(16), dp(8), dp(12), dp(8));
        overdueText = text("", 14, color(R.color.danger), Typeface.BOLD);
        overdueCard.addView(overdueText, flexible());
        ImageView link = new ImageView(this);
        link.setImageDrawable(tintedDrawable(R.drawable.ic_chevron_right, color(R.color.danger)));
        overdueCard.addView(link);
        overdueCard.setFocusable(true);
        PlannerUi.feedback(overdueCard);
        dashboard.addView(overdueCard);
        Button openGroup = secondaryButton(plannerUid.isEmpty() ? "초대 코드로 참여" : "우리 반 일정 보기");
        openGroup.setOnClickListener(v -> startActivity(new Intent(this,GroupActivity.class)));
        dashboard.addView(openGroup);
        importButton = secondaryButton("로그인 전 일정 확인하기");
        importButton.setOnClickListener(v -> showImport());
        dashboard.addView(importButton);
        return dashboard;
    }

    private View buildFormPanel() {
        LinearLayout panel = card();
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        formHeading = sectionTitle("수행평가 등록");
        if (largeText()) formHeading.setTextSize(15);
        head.addView(formHeading, flexible());
        FrameLayout close = closeButtonTarget("작성 내용 유지하고 닫기", color(R.color.surface_soft), color(R.color.text_primary));
        close.setOnClickListener(v -> leavePage());
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(head);
        formBody = column();

        titleInput = editText("예: 과학 실험 보고서");
        titleInput.setContentDescription("과제명");
        titleInput.setSingleLine(true);
        titleInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        formBody.addView(label("과제명"));
        formBody.addView(titleInput);

        dueDateButton = secondaryButton("마감일 선택");
        dueDateButton.setOnClickListener(view -> pickDate());
        formBody.addView(label("마감일"));
        formBody.addView(dueDateButton);
        LinearLayout quick = row();
        String[] dayLabels = {"오늘", "내일", largeText() ? "7일 뒤" : "일주일 뒤"};
        for (int i = 0; i < dayLabels.length; i++) {
            final int offset = i == 2 ? 7 : i;
            TextView chip = text(dayLabels[i], largeText() ? 12 : 14, color(R.color.text_secondary), Typeface.BOLD);
            chip.setMinimumHeight(dp(48));
            chip.setGravity(Gravity.CENTER);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                selectedDueDate = startOfToday();
                selectedDueDate.add(Calendar.DATE, offset);
                updateDueDate();
            });
            quickDates[i] = chip;
            LinearLayout.LayoutParams params = flexible();
            params.setMargins(i == 0 ? 0 : dp(6), dp(6), 0, 0);
            quick.addView(chip, params);
        }
        formBody.addView(quick);

        subjectInput = editText("예: 통합과학");
        subjectInput.setSingleLine(true);
        subjectInput.setContentDescription("과목");
        titleInput.setNextFocusForwardId(subjectInput.getId());
        LinearLayout choices = row();
        LinearLayout subjectColumn = column();
        subjectColumn.addView(label("과목"));
        subjectColumn.addView(subjectInput);
        choices.addView(subjectColumn, flexible());
        formBody.addView(choices);

        periodSpinner = spinner(getResources().getStringArray(R.array.assignment_periods));
        periodSpinner.setContentDescription("교시");
        LinearLayout periodColumn = column();
        periodColumn.addView(label("교시"));
        periodColumn.addView(periodSpinner);
        periodErrorText = errorText("교시를 선택해 주세요");
        periodColumn.addView(periodErrorText);
        LinearLayout.LayoutParams periodParams = flexible();
        periodParams.leftMargin = dp(10);
        choices.addView(periodColumn, periodParams);
        if (getResources().getConfiguration().screenWidthDp < 360 || getResources().getConfiguration().fontScale > 1.15f) {
            choices.setOrientation(LinearLayout.VERTICAL);
            subjectColumn.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            periodColumn.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        }
        periodSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                periodErrorText.setVisibility(View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        HorizontalScrollView recent = new HorizontalScrollView(this);
        recentSubjects = row();
        recent.addView(recentSubjects);
        formBody.addView(recent);
        refreshSubjects();

        detailInput = editText("준비물, 제출 방법 등");
        detailInput.setContentDescription("세부 내용");
        detailInput.setMinLines(2);
        detailInput.setGravity(Gravity.TOP | Gravity.START);
        formBody.addView(label("세부내용 (선택)"));
        formBody.addView(detailInput);
        publicationStatus = text("", 13, color(R.color.text_secondary), Typeface.NORMAL);
        formBody.addView(publicationStatus);
        retryPublication = secondaryButton("이전 공개 과제 삭제 다시 시도");
        retryPublication.setOnClickListener(view -> AssignmentSync.get(this).retry());
        formBody.addView(retryPublication);

        Button photoButton = secondaryButton("사진 첨부");
        photoButton.setCompoundDrawablesWithIntrinsicBounds(tintedDrawable(R.drawable.ic_photo, color(R.color.text_primary)), null, null, null);
        photoButton.setCompoundDrawablePadding(dp(8));
        photoButton.setOnClickListener(view -> pickPhotos());
        formBody.addView(label("첨부사진"));
        formBody.addView(photoButton);

        photoCountText = text("사진을 여러 장 첨부할 수 있어요", 13, color(R.color.text_secondary), Typeface.NORMAL);
        photoCountText.setPadding(0, dp(6), 0, dp(12));
        formBody.addView(photoCountText);

        photoPreviewScroll = new HorizontalScrollView(this);
        photoPreviewScroll.setHorizontalScrollBarEnabled(false);
        photoPreviewScroll.setVisibility(View.GONE);
        photoPreviewList = row();
        photoPreviewScroll.addView(photoPreviewList);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        previewParams.bottomMargin = dp(14);
        formBody.addView(photoPreviewScroll, previewParams);

        formActions = row();
        formActions.setPadding(dp(16), dp(10), dp(16), dp(10));
        formActions.setBackgroundColor(Color.WHITE);
        formActions.setElevation(dp(4));
        formSaveButton = primaryButton("등록하기");
        formSaveButton.setOnClickListener(view -> saveAssignmentFromForm());
        formActions.addView(formSaveButton, flexible());

        formCancelButton = secondaryButton("수정 취소");
        formCancelButton.setVisibility(View.GONE);
        formCancelButton.setOnClickListener(view -> cancelFormEditing());
        LinearLayout.LayoutParams cancelParams = flexible();
        cancelParams.leftMargin = dp(8);
        formActions.addView(formCancelButton, cancelParams);


        panel.addView(formBody);

        return panel;
    }

    private View buildWeekPanel() {
        LinearLayout panel = column();
        panel.setPadding(0, dp(6), 0, 0);
        LinearLayout options = row();
        options.setBackground(pill(color(R.color.outline), 0));
        options.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] names = {"이번 주", "예정", "완료"};
        for (int i = 0; i < names.length; i++) {
            int index = i;
            TextView option = text(names[i], 14, color(R.color.text_secondary), Typeface.BOLD);
            option.setGravity(Gravity.CENTER);
            option.setMinimumHeight(dp(48));
            option.setFocusable(true);
            option.setOnClickListener(v -> {
                filter = index;
                refreshWeek();
            });
            filters[i] = option;
            options.addView(option, flexible());
        }
        panel.addView(options);
        listHeading = text("", 17, color(R.color.text_primary), Typeface.BOLD);
        listHeading.setPadding(dp(2), dp(16), 0, dp(10));
        panel.addView(listHeading);
        weekList = column();
        panel.addView(weekList);
        return panel;
    }

    private View buildCalendarPanel() {
        LinearLayout pageLayout = column();
        LinearLayout panel = card();
        panel.setPadding(dp(6), dp(12), dp(6), dp(12));
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(sectionTitle("월간 캘린더"), flexible());
        Button today = compactButton("오늘");
        today.setContentDescription("오늘 날짜로 이동");
        today.setOnClickListener(v -> selectDay(startOfToday()));
        heading.addView(today);
        heading.setPadding(0, 0, 0, dp(12));
        pageLayout.addView(heading);
        pageLayout.addView(panel);
        dayAgenda = column();
        pageLayout.addView(dayAgenda);

        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER_VERTICAL);

        ImageButton prev = iconImageButton(R.drawable.ic_chevron_left, "이전 달", color(R.color.surface_soft), color(R.color.text_primary));
        prev.setOnClickListener(view -> {
            moveMonth(-1);
        });
        controls.addView(prev, new LinearLayout.LayoutParams(dp(48), dp(48)));

        monthTitle = text("", 17, color(R.color.text_primary), Typeface.BOLD);
        monthTitle.setGravity(Gravity.CENTER);
        monthTitle.setMinimumHeight(dp(48));
        monthTitle.setCompoundDrawablesWithIntrinsicBounds(null, null, tintedDrawable(R.drawable.ic_expand_more_outline, color(R.color.planner_accent)), null);
        monthTitle.setFocusable(true);
        monthTitle.setOnClickListener(v -> new DatePickerDialog(this, (picker, y, m, d) -> {
            Calendar chosen = startOfToday();
            chosen.set(y, m, d);
            selectDay(chosen);
        }, visibleMonth.get(Calendar.YEAR), visibleMonth.get(Calendar.MONTH), selectedCalendarDay.get(Calendar.DATE)).show());
        controls.addView(monthTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageButton next = iconImageButton(R.drawable.ic_chevron_right, "다음 달", color(R.color.surface_soft), color(R.color.text_primary));
        next.setOnClickListener(view -> {
            moveMonth(1);
        });
        controls.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        controls.setPadding(dp(4), 0, dp(4), dp(14));
        panel.addView(controls);
        calendarGrid = new GridLayout(this);
        calendarGrid.setColumnCount(7);
        calendarGrid.setUseDefaultMargins(false);
        panel.addView(calendarGrid, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return pageLayout;
    }

    private void moveMonth(int delta) {
        Calendar next = (Calendar) visibleMonth.clone();
        next.add(Calendar.MONTH, delta);
        next.set(Calendar.DATE, Math.min(selectedCalendarDay.get(Calendar.DATE), next.getActualMaximum(Calendar.DATE)));
        selectDay(next);
    }

    private void selectDay(Calendar day) {
        scrollOffsets[MONTH] = 0;
        selectedCalendarDay = (Calendar) day.clone();
        visibleMonth = (Calendar) day.clone();
        visibleMonth.set(Calendar.DAY_OF_MONTH, 1);
        refreshCalendar();
    }

    private View buildReminderPanel() {
        LinearLayout panel = card();
        LinearLayout reminderHeader = row();
        reminderHeader.setGravity(Gravity.CENTER_VERTICAL);
        reminderHeader.addView(sectionTitle("알림 설정"), flexible());
        reminderOff = outlinedButton("알림 끄기");
        reminderOff.setTextColor(color(R.color.danger));
        reminderOff.setPadding(dp(10),0,dp(10),0);
        reminderHeader.addView(reminderOff);
        panel.addView(reminderHeader);
        reminderBody = column();
        reminderSummary = text("", 14, color(R.color.text_primary), Typeface.NORMAL);
        reminderSummary.setPadding(dp(14), dp(14), dp(14), dp(14));
        reminderSummary.setBackground(roundRect(color(R.color.lavender_soft), 0, dp(16)));
        reminderBody.addView(reminderSummary);
        TextView notice = text("개인·그룹 과제의 마감일과 새 그룹 일정을 알려드려요. 게스트도 받을 수 있어요. 그룹 알림은 약 30분마다 확인해 늦어질 수 있어요.", 14, color(R.color.text_secondary), Typeface.NORMAL);
        notice.setPadding(0, dp(12), 0, dp(8));
        reminderBody.addView(notice);

        reminderDaySpinner = spinner(new String[]{"1일 전", "2일 전", "3일 전", "7일 전", "마감 당일"});
        reminderDaySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                reminderDraftDays = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        reminderDaySpinner.setContentDescription("마감 전 알림 날짜");
        reminderBody.addView(label("마감일 기준"));
        reminderBody.addView(reminderDaySpinner);

        reminderTimeButton = secondaryButton("알림 시간 선택");
        reminderTimeButton.setOnClickListener(view -> pickReminderTime());
        reminderBody.addView(label("알림 시간"));
        reminderBody.addView(reminderTimeButton);

        LinearLayout actions = row();
        Button save = primaryButton("알림 켜기");
        reminderSave = save;
        save.setPadding(dp(6), dp(6), dp(6), dp(6));
        save.setOnClickListener(view -> {
            if (reminderDraftTime == null || reminderDraftTime.isEmpty()) {
                Toast.makeText(this, "알림 시간을 먼저 선택해 주세요", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!prefs.edit().putInt(KEY_REMINDER_DAYS, reminderDraftDays)
                    .putString(KEY_REMINDER_TIME, reminderDraftTime)
                    .putBoolean(ReminderScheduler.ENABLED, true).commit()) {
                Toast.makeText(this, "설정을 저장하지 못했어요. 저장 공간을 확인해 주세요", Toast.LENGTH_LONG).show();
                return;
            }
            ReminderScheduler.reschedule(this);
            requestReminderPermission();
            Toast.makeText(this, "알림 설정을 저장했어요", Toast.LENGTH_SHORT).show();
            refreshReminderSummary();
        });
        actions.addView(save, new LinearLayout.LayoutParams(0, -2, 1.7f));

        Button cancel = secondaryButton("취소");
        cancel.setOnClickListener(view -> {
            loadReminderDraftFromSavedSettings();
            Toast.makeText(this, "변경을 취소했어요. 이전 설정을 유지해요.", Toast.LENGTH_SHORT).show();
            refreshReminderSummary();
        });
        LinearLayout.LayoutParams cancelParams = flexible();
        cancelParams.leftMargin = dp(8);
        actions.addView(cancel, cancelParams);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        actionParams.topMargin = dp(12);
        reminderBody.addView(actions, actionParams);

        reminderOff.setOnClickListener(v -> {
            prefs.edit().putBoolean(ReminderScheduler.ENABLED, false).commit();
            ReminderScheduler.reschedule(this);
            getSystemService(android.app.NotificationManager.class).cancel(8202);
            refreshReminderSummary();
        });
        Button test = outlinedButton("알림 테스트");
        test.setContentDescription("테스트 알림 보내기");
        test.setOnClickListener(v -> {
            if (!ReminderScheduler.test(this)) requestReminderPermission();
            else Toast.makeText(this, "휴대폰의 알림창을 확인해 주세요", Toast.LENGTH_SHORT).show();
        });

        LinearLayout systemSettings = new LinearLayout(this);
        reminderSystemSettings = systemSettings;
        systemSettings.setOrientation(LinearLayout.VERTICAL);
        systemSettings.setPadding(dp(12), dp(12), dp(12), dp(12));
        systemSettings.setBackground(roundRect(color(R.color.surface_soft), 0, dp(18)));
        systemSettings.setVisibility(prefs.getBoolean(ReminderScheduler.ENABLED, false)
            && !ReminderScheduler.allowed(this) ? View.VISIBLE : View.GONE);
        Button more = outlinedButton(systemSettings.getVisibility() == View.VISIBLE ? "추가 설정 접기" : "추가 설정 보기");
        reminderMoreButton = more;
        more.setContentDescription("휴대폰 알림 권한과 정확한 시간 설정 "
            + (systemSettings.getVisibility() == View.VISIBLE ? "접기" : "펼치기"));
        more.setOnClickListener(v -> {
            boolean opening = systemSettings.getVisibility() != View.VISIBLE;
            systemSettings.setVisibility(opening ? View.VISIBLE : View.GONE);
            more.setText(opening ? "추가 설정 접기" : "추가 설정 보기");
            more.setContentDescription("휴대폰 알림 권한과 정확한 시간 설정 " + (opening ? "접기" : "펼치기"));
        });
        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        moreParams.topMargin = dp(16);
        reminderBody.addView(more, moreParams);
        LinearLayout.LayoutParams systemParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        systemParams.topMargin = dp(12);
        reminderBody.addView(systemSettings, systemParams);
        TextView permissionHelp = text("알림이 안 오거나 늦게 올 때 확인해 주세요.", 13, color(R.color.text_secondary), Typeface.NORMAL);
        permissionHelp.setPadding(dp(2), 0, dp(2), dp(12));
        systemSettings.addView(permissionHelp);
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(-1,-2);
        testParams.bottomMargin = dp(10);
        systemSettings.addView(test, testParams);
        Button permission = secondaryButton("휴대폰 알림 설정 열기");
        permission.setBackground(pill(color(R.color.surface_primary), 0));
        permission.setOnClickListener(v -> openNotificationSettings());
        systemSettings.addView(permission, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            Button exact = secondaryButton("정확한 시간 알림 허용");
            exact.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
                } catch (android.content.ActivityNotFoundException e) {
                    Toast.makeText(this, "휴대폰 설정에서 ‘알람 및 리마인더’를 확인해 주세요", Toast.LENGTH_LONG).show();
                }
            });
            exact.setBackground(pill(color(R.color.surface_primary), 0));
            LinearLayout.LayoutParams exactParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            exactParams.topMargin = dp(12);
            systemSettings.addView(exact, exactParams);
        }
        loadReminderDraftFromSavedSettings();
        panel.addView(reminderBody);
        return panel;
    }

    private void saveAssignmentFromForm() {
        String title = titleInput.getText().toString().trim();
        boolean hasMissingRequiredField = false;
        View firstMissingField = null;
        if (title.isEmpty()) {
            titleInput.setError("과제명을 입력해 주세요");
            hasMissingRequiredField = true;
            firstMissingField = titleInput;
        }

        String subject = currentSubjectFromForm();
        if (subject.isEmpty()) {
            subjectInput.setError("과목을 입력해 주세요");
            hasMissingRequiredField = true;
            if (firstMissingField == null) {
                firstMissingField = subjectInput;
            }
        }

        String period = periodSpinner.getSelectedItem().toString();
        if ("선택".equals(period)) {
            periodErrorText.setVisibility(View.VISIBLE);
            hasMissingRequiredField = true;
            if (firstMissingField == null) {
                firstMissingField = periodSpinner;
            }
        }

        if (hasMissingRequiredField) {
            if (firstMissingField != null) {
                View missing = firstMissingField;
                missing.requestFocus();
                missing.post(() -> missing.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, missing.getWidth(), missing.getHeight() + dp(40)), true));
            }
            Toast.makeText(this, "입력하지 않은 항목을 확인해 주세요", Toast.LENGTH_SHORT).show();
            return;
        }

        Assignment assignment;
        boolean isNewAssignment = editingAssignmentId == null;
        if (isNewAssignment) {
            assignment = new Assignment();
            assignment.id = java.util.UUID.randomUUID().toString();
        } else {
            Assignment original = findAssignmentById(editingAssignmentId);
            if (original == null) {
                Toast.makeText(this, "수정할 수행평가를 찾을 수 없습니다", Toast.LENGTH_SHORT).show();
                editingAssignment = null;
                editingAssignmentId = null;
                updateFormMode();
                return;
            }
            assignment = original.copy();
            if (assignment.dueMillis != selectedDueDate.getTimeInMillis()) assignment.extraReminder = 0;
        }
        assignment.title = title;
        assignment.subject = subject;
        assignment.detail = detailInput.getText().toString().trim();
        assignment.period = period;
        assignment.dueMillis = selectedDueDate.getTimeInMillis();
        assignment.photos.clear();
        for (Uri uri : selectedPhotos) {
            assignment.photos.add(uri.toString());
        }

        List<Assignment> next = new ArrayList<>(assignments);
        if (isNewAssignment) next.add(assignment);
        else next.set(next.indexOf(findAssignmentById(assignment.id)),assignment);
        persist(next, () -> {
            editingAssignment = null;
            editingAssignmentId = null;
            rememberSubject(subject);
            clearForm();
            updateFormMode();
            if (page == FORM && returnPage == MONTH) {
                selectedCalendarDay = startOfDay(assignment.dueMillis);
                visibleMonth = (Calendar) selectedCalendarDay.clone();
                visibleMonth.set(Calendar.DATE,1);
            } else if (!assignment.complete && assignment.dueMillis >= startOfToday().getTimeInMillis()) {
                filter = UPCOMING;
                if (scope == CLASS) scope = ALL;
            }
            refreshUi();
            leavePage();
            savedNotice(assignment);
        });
    }

    private void updateDueDate() {
        dueDateButton.setText(dateFormat.format(selectedDueDate.getTime()));
        Calendar day = startOfToday();
        for (int i = 0; i < quickDates.length; i++) {
            if (i > 0) day.add(Calendar.DATE, i == 1 ? 1 : 6);
            boolean selected = sameDay(day.getTimeInMillis(), selectedDueDate.getTimeInMillis());
            TextView chip = quickDates[i];
            chip.setSelected(selected);
            chip.setBackground(pill(color(selected ? R.color.lavender_soft : R.color.surface_primary), color(selected ? R.color.planner_focus : R.color.outline)));
            chip.setTextColor(color(selected ? R.color.planner_accent : R.color.text_secondary));
            PlannerUi.feedback(chip);
        }
    }

    private void pickDate() {
        new DatePickerDialog(
            this,
            (view, year, month, dayOfMonth) -> {
                selectedDueDate.set(year, month, dayOfMonth, 0, 0, 0);
                selectedDueDate.set(Calendar.MILLISECOND, 0);
                updateDueDate();
            },
            selectedDueDate.get(Calendar.YEAR),
            selectedDueDate.get(Calendar.MONTH),
            selectedDueDate.get(Calendar.DAY_OF_MONTH)
        ).show();
    }

    private void pickReminderTime() {
        Calendar now = Calendar.getInstance();
        int initialHour = now.get(Calendar.HOUR_OF_DAY);
        int initialMinute = now.get(Calendar.MINUTE);
        if (reminderDraftTime != null && reminderDraftTime.matches("\\d{2}:\\d{2}")) {
            try {
                initialHour = Integer.parseInt(reminderDraftTime.substring(0, 2));
                initialMinute = Integer.parseInt(reminderDraftTime.substring(3, 5));
            } catch (NumberFormatException ignored) {
                initialHour = now.get(Calendar.HOUR_OF_DAY);
                initialMinute = now.get(Calendar.MINUTE);
            }
        }
        new TimePickerDialog(
            this,
            (view, hourOfDay, minute) -> {
                reminderDraftTime = String.format(Locale.KOREAN, "%02d:%02d", hourOfDay, minute);
                updateReminderTimeButton();
            },
            initialHour,
            initialMinute,
            true
        ).show();
    }

    private void pickPhotos() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, reconnecting == null);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        waitingForPhoto = true;
        startActivityForResult(Intent.createChooser(intent, getString(R.string.photo_chooser_title)), PHOTO_REQUEST_CODE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PHOTO_REQUEST_CODE || !waitingForPhoto) return;
        waitingForPhoto = false;
        if (!plannerUid.equals(PersonalCalendar.currentUid()) || resultCode != RESULT_OK || data == null) {
            reconnecting = null;
            return;
        }

        ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int index = 0; index < clipData.getItemCount(); index++) {
                persistAndAddPhoto(clipData.getItemAt(index).getUri());
            }
        } else if (data.getData() != null) {
            persistAndAddPhoto(data.getData());
        }
        reconnecting = null;
        refreshPhotoStatusText();
        refreshPhotoPreview();
    }

    private void persistAndAddPhoto(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            Toast.makeText(this,"이 사진은 계속 읽을 수 없어요. 기기에 저장한 뒤 다시 선택해 주세요.",Toast.LENGTH_LONG).show();
            return;
        }
        int index = selectedPhotos.indexOf(reconnecting);
        if (index >= 0) selectedPhotos.set(index,uri);
        else selectedPhotos.add(uri);
    }

    private void refreshPhotoPreview() {
        if (photoPreviewList == null || photoPreviewScroll == null) {
            return;
        }
        photoPreviewList.removeAllViews();
        photoPreviewScroll.setVisibility(selectedPhotos.isEmpty() ? View.GONE : View.VISIBLE);
        for (Uri uri : selectedPhotos) {
            FrameLayout thumbnail = new FrameLayout(this);
            thumbnail.setPadding(0, 0, dp(8), 0);

            ImageView image = new ImageView(this);

            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setContentDescription("선택한 사진 미리보기");
            image.setBackground(roundRect(color(R.color.surface_soft), 0, dp(16)));
            image.setClipToOutline(true);
            image.setOnClickListener(view -> openPhoto(uri));
            thumbnail.addView(image, new FrameLayout.LayoutParams(dp(88), dp(88)));
            PhotoThumbnails.load(image, uri, dp(88), R.drawable.ic_photo, () -> {
                if (isDestroyed() || thumbnail.getParent() != photoPreviewList) return;
                Button retry = compactButton("다시 연결");
                retry.setContentDescription("사진 다시 연결");
                retry.setPadding(0,0,0,0);
                retry.setOnClickListener(v -> { reconnecting = uri; pickPhotos(); });
                thumbnail.addView(retry,new FrameLayout.LayoutParams(dp(88),dp(48),Gravity.BOTTOM));
            });

            ImageView removeButton = closeVisual(color(R.color.danger),Color.WHITE);
            FrameLayout removeTarget = iconTouchTarget(removeButton, dp(24), "첨부사진 삭제");
            removeTarget.setOnClickListener(view -> removeSelectedPhoto(uri));
            FrameLayout.LayoutParams removeParams = new FrameLayout.LayoutParams(dp(48), dp(48));
            removeParams.gravity = Gravity.TOP | Gravity.RIGHT;
            thumbnail.addView(removeTarget, removeParams);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(96), dp(88));
            params.rightMargin = dp(8);
            photoPreviewList.addView(thumbnail, params);
        }
    }

    private void removeSelectedPhoto(Uri uri) {
        selectedPhotos.remove(uri);
        refreshPhotoStatusText();
        refreshPhotoPreview();
    }

    private void refreshPhotoStatusText() {
        if (photoCountText == null) {
            return;
        }
        photoCountText.setText(selectedPhotos.isEmpty() ? "사진을 여러 장 첨부할 수 있어요" : selectedPhotos.size() + "장 선택됨");
    }

    private void updateGroups(java.util.Map<String,HomeGroups.Group> groups, String message) {
        shared.clear();
        groupMessage = message;
        for (String id : groups.keySet()) {
            HomeGroups.Group group = groups.get(id);
            for (com.google.firebase.firestore.DocumentSnapshot doc : group.tasks) {
                Assignment task = new Assignment();
                task.groupId = id; task.id = doc.getId();
                task.title = doc.getString("title"); task.period = doc.getString("period");
                task.subject = group.name + " · " + doc.getString("subject");
                Long due = doc.getLong("dueMillis");
                if (due == null) continue;
                task.dueMillis = startOfDay(due).getTimeInMillis();
                task.complete = Boolean.TRUE.equals(doc.getBoolean("complete")) || GroupProgress.done(this,plannerUid,id,task.id);
                shared.add(task);
            }
        }
        refreshHome();
    }

    private List<Assignment> homeItems() {
        if (scope == PERSONAL || plannerUid.isEmpty()) return assignments;
        if (scope == CLASS) return shared;
        List<Assignment> items = new ArrayList<>(assignments);
        items.addAll(shared);
        return items;
    }
    private boolean missingGroups() { return scope != PERSONAL && !groupMessage.isEmpty(); }

    private void refreshHome() {
        recoverButton.setVisibility(damaged ? View.VISIBLE : View.GONE);
        resumeDraft.setVisibility(prefs.contains(PersonalCalendar.DRAFT + plannerUid) && !hasDraftChanges() ? View.VISIBLE : View.GONE);
        importButton.setVisibility(!plannerUid.isEmpty() && (prefs.contains(PersonalCalendar.DRAFT)
            || !"[]".equals(prefs.getString(PersonalCalendar.LOCAL,"[]"))) ? View.VISIBLE : View.GONE);
        if (groupStatus != null) {
            groupStatus.setVisibility(missingGroups() ? View.VISIBLE : View.GONE);
            groupStatus.setText(groupMessage);
            for (int i=0;i<scopes.length;i++) {
                scopes[i].setSelected(i == scope);
                scopes[i].setBackground(pill(i == scope ? color(R.color.lavender) : Color.TRANSPARENT,0));
            }
        }
        refreshHeaderSummary();
        refreshNearest();
        refreshWeek();
    }

    private void refreshUi() {
        refreshHome();
        refreshCalendar();
        refreshReminderSummary();
        updateDueDate();
    }

    private void refreshNearest() {
        Assignment nearestUpcoming = null;
        List<Assignment> overdueItems = new ArrayList<>();
        long today = startOfToday().getTimeInMillis();
        for (Assignment assignment : homeItems()) {
            if (assignment.complete) {
                continue;
            }
            if (assignment.dueMillis < today) {
                overdueItems.add(assignment);
                continue;
            }
            if (nearestUpcoming == null || compareDue(assignment, nearestUpcoming) < 0) {
                nearestUpcoming = assignment;
            }
        }
        Collections.sort(overdueItems, (a, b) -> Long.compare(a.dueMillis, b.dueMillis));

        if (nearestUpcoming == null) {
            nearestBadge.setText("새 일정");
            boolean groupOnly = scope == CLASS;
            nearestText.setText(missingGroups() ? groupMessage : groupOnly ? "예정된 그룹 과제가 없어요"
                : scope == PERSONAL || plannerUid.isEmpty() ? "예정된 개인 과제가 없어요" : "예정된 과제가 없어요");
            nearestMetaText.setText(groupOnly ? "우리 반 일정 보기" : "내 과제 등록");
            nearestCard.setOnClickListener(v -> {
                if (groupOnly) startActivity(new Intent(this,GroupActivity.class));
                else openFormAndScroll();
            });
            nearestCard.setContentDescription(nearestText.getText() + ", " + nearestMetaText.getText());
        } else {
            Assignment target = nearestUpcoming;
            nearestText.setText(target.title);
            String dueLabel = sameDay(target.dueMillis, today) ? "오늘 마감" : dDayText(target.dueMillis);
            nearestBadge.setText(dueLabel);
            nearestMetaText.setText(target.subject + "  ·  " + shortDateFormat.format(target.dueMillis) + "  ·  " + target.period);
            nearestCard.setOnClickListener(view -> showDetail(target));
            nearestCard.setContentDescription("다가오는 수행평가, " + target.title + ", " + dueLabel + ", 상세 보기");
        }

        if (overdueItems.isEmpty()) {
            overdueCard.setVisibility(View.GONE);
            overdueCard.setOnClickListener(null);
        } else {
            overdueCard.setVisibility(View.VISIBLE);
            overdueText.setText("기한 지난 과제 " + overdueItems.size() + "개");
            ArrayList<Assignment> overdueCopy = new ArrayList<>(overdueItems);
            overdueCard.setContentDescription("기한 지난 과제 " + overdueItems.size() + "개, 목록 보기");
            overdueCard.setOnClickListener(view -> showAssignmentListDialog(
                "기한 지난 과제",
                overdueCopy.size() + "개의 미완료 과제가 지나갔어요.",
                overdueCopy
            ));
        }
    }

    private void refreshHeaderSummary() {
        Calendar weekStart = ReminderTime.sunday(startOfToday());
        Calendar weekEnd = (Calendar) weekStart.clone();
        weekEnd.add(Calendar.DAY_OF_MONTH, 7);
        long today = startOfToday().getTimeInMillis();
        int weekCount = 0;
        int upcomingCount = 0;
        for (Assignment assignment : homeItems()) {
            if (assignment.complete) {
                continue;
            }
            if (assignment.dueMillis >= weekStart.getTimeInMillis() && assignment.dueMillis < weekEnd.getTimeInMillis()) {
                weekCount++;
            }
            if (assignment.dueMillis >= today) {
                upcomingCount++;
            }
        }
        dateHeading.setText(new SimpleDateFormat(largeText() ? "M.d (E)" : "M월 d일 EEEE", Locale.KOREAN).format(today));
        String separator = largeText() ? "\n" : "  ·  ";
        brandSubtitle.setText(missingGroups() ? "확인된 일정만 표시 중"
                : "이번 주 미완료 " + weekCount + "개" + separator + "예정 " + upcomingCount + "개");
    }

    private int compareDue(Assignment a, Assignment b) {
        int result = Long.compare(a.dueMillis, b.dueMillis);
        return result == 0 ? Integer.compare(Periods.order(a.period), Periods.order(b.period)) : result;
    }

    private List<Assignment> itemsOn(Calendar date) { return itemsOn(date, assignments); }
    private List<Assignment> itemsOn(Calendar date, List<Assignment> source) {
        List<Assignment> items = new ArrayList<>();
        long start = date.getTimeInMillis();
        Calendar end = (Calendar) date.clone();
        end.add(Calendar.DATE, 1);
        for (Assignment item : source) {
            if (item.dueMillis >= start && item.dueMillis < end.getTimeInMillis()) items.add(item);
        }
        Collections.sort(items, this::compareDue);
        return items;
    }

    private boolean largeText() {
        return getResources().getConfiguration().fontScale > 1.35f;
    }

    // Keep all seven targets on screen, using two rows when 48dp per day won't fit.
    private static final class WeekStrip extends ViewGroup {
        private final int gap, minimum;
        private int firstRow, rowHeight;

        WeekStrip(Context context) {
            super(context);
            float density = getResources().getDisplayMetrics().density;
            gap = Math.round(4 * density);
            minimum = (int)Math.ceil(48 * density);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            firstRow = width >= minimum * 7 + gap * 6 ? 7 : 4;
            rowHeight = minimum;
            for (int i = 0; i < getChildCount(); i++) {
                int count = i < firstRow ? firstRow : 3;
                View tile = getChildAt(i);
                tile.measure(MeasureSpec.makeMeasureSpec((width + gap) / count - gap, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                rowHeight = Math.max(rowHeight, tile.getMeasuredHeight());
            }
            setMeasuredDimension(width, (firstRow == 7 ? rowHeight : 2 * rowHeight + gap) + getPaddingBottom());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < getChildCount(); i++) {
                boolean top = i < firstRow;
                int x = (getWidth() + gap) * (top ? i : i - firstRow) / (top ? firstRow : 3);
                int y = top ? 0 : rowHeight + gap;
                View tile = getChildAt(i);
                tile.layout(x, y, x + tile.getMeasuredWidth(), y + rowHeight);
            }
        }
    }

    private void refreshWeek() {
        weekList.removeAllViews();
        weekStrip.removeAllViews();
        Calendar today = startOfToday();
        Calendar cursor = ReminderTime.sunday(today);
        List<Assignment> home = homeItems();
        List<Assignment> items = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Calendar day = (Calendar) cursor.clone();
            List<Assignment> dayItems = itemsOn(day,home);
            if (filter == WEEK) items.addAll(dayItems);
            boolean current = today.getTimeInMillis() == day.getTimeInMillis();
            int ink = current ? Color.WHITE : calendarDateColor(true, i == 0, i == 6, holidayInfo(day) != null);
            LinearLayout tile = column();
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(dp(68));
            tile.setPadding(0, dp(6), 0, dp(6));
            tile.setBackground(roundRect(current ? color(R.color.planner_accent) : Color.WHITE, 0, dp(15)));
            tile.addView(text(new SimpleDateFormat("E", Locale.KOREAN).format(day.getTime()), 12, ink, Typeface.NORMAL), -2, -2);
            TextView number = text(String.valueOf(day.get(Calendar.DATE)), 16, ink, Typeface.BOLD);
            number.setPadding(0, dp(3), 0, dp(4));
            tile.addView(number, -2, -2);
            View dot = new View(this);
            dot.setBackground(circle(current ? Color.WHITE : color(R.color.planner_accent)));
            dot.setVisibility(dayItems.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            tile.addView(dot, dp(5), dp(5));
            tile.setFocusable(true);
            tile.setContentDescription((current ? "오늘, " : "") + dateFormat.format(day.getTime()) + ", " + taskCount(dayItems) + ", 캘린더 보기");
            tile.setOnClickListener(v -> {
                if (scope != PERSONAL && !shared.isEmpty()) {
                    showAssignmentListDialog(dateFormat.format(day.getTime()),taskCount(dayItems),dayItems);
                    return;
                }
                selectDay(day);
                showPage(MONTH);
            });
            weekStrip.addView(tile, new ViewGroup.LayoutParams(-2,-2));
            cursor.add(Calendar.DATE, 1);
        }
        for (int i = 0; i < filters.length; i++) {
            filters[i].setSelected(i == filter);
            filters[i].setBackground(pill(i == filter ? Color.WHITE : Color.TRANSPARENT, 0));
            filters[i].setTextColor(color(i == filter ? R.color.planner_accent : R.color.text_secondary));
        }
        if (filter != WEEK) {
            for (Assignment item : home) {
                if (filter == DONE ? item.complete : !item.complete && item.dueMillis >= today.getTimeInMillis()) items.add(item);
            }
            Collections.sort(items, (a, b) -> filter == DONE ? compareDue(b, a) : compareDue(a, b));
        }
        String label = filter == WEEK ? "이번 주 수행평가" : filter == DONE ? "완료한 수행평가" : "예정된 수행평가";
        listHeading.setText(missingGroups() ? label + " · 확인 중" : label + "  " + items.size() + "개");
        if (items.isEmpty()) {
            TextView empty = text(missingGroups() ? groupMessage : filter == WEEK ? "이번 주에 등록된 과제가 없어요."
                : filter == DONE ? "완료한 과제가 여기에 모여요." : "다가오는 과제가 없어요.",
                15, color(R.color.text_secondary), Typeface.NORMAL);
            empty.setPadding(dp(12), dp(24), dp(12), dp(24));
            empty.setGravity(Gravity.CENTER);
            empty.setBackground(roundRect(Color.WHITE, 0, dp(18)));
            weekList.addView(empty);
        }
        addAgendaPage(items,0);
    }

    private void addAgendaPage(List<Assignment> items,int start) {
        int end = Math.min(items.size(),start+30);
        for (int i=start;i<end;i++) weekList.addView(assignmentRow(items.get(i)));
        if (end < items.size()) {
            Button more = secondaryButton("일정 더 보기");
            more.setOnClickListener(v -> { weekList.removeView(more); addAgendaPage(items,end); });
            weekList.addView(more);
        }
    }

    private void refreshCalendar() {
        calendarGrid.removeAllViews();
        monthTitle.setText(String.format(Locale.KOREAN, "%d년 %d월", visibleMonth.get(Calendar.YEAR), visibleMonth.get(Calendar.MONTH) + 1));
        monthTitle.setContentDescription(monthTitle.getText() + ", 날짜로 바로 이동");

        String[] weekdays = {"일", "월", "화", "수", "목", "금", "토"};
        for (int index = 0; index < weekdays.length; index++) {
            int weekdayColor = color(R.color.text_secondary);
            if (index == 0) {
                weekdayColor = color(R.color.calendar_holiday);
            } else if (index == 6) {
                weekdayColor = color(R.color.calendar_saturday);
            }
            TextView cell = text(weekdays[index], 12, weekdayColor, Typeface.BOLD);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, 0, 0, dp(8));
            calendarGrid.addView(cell, cellParams());
        }

        Calendar cursor = (Calendar) visibleMonth.clone();
        int firstDayOffset = cursor.get(Calendar.DAY_OF_WEEK) - 1;
        cursor.add(Calendar.DAY_OF_MONTH, -firstDayOffset);

        int weeks = (firstDayOffset + visibleMonth.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        for (int i = 0; i < weeks * 7; i++) {
            calendarGrid.addView(dayCell(cursor), cellParams());
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }
        dayAgenda.removeAllViews();
        boolean sameMonth = visibleMonth.get(Calendar.YEAR) == selectedCalendarDay.get(Calendar.YEAR)
            && visibleMonth.get(Calendar.MONTH) == selectedCalendarDay.get(Calendar.MONTH);
        if (!sameMonth) {
            dayAgenda.addView(text("날짜를 눌러 일정을 확인하세요.", 14, color(R.color.text_secondary), Typeface.NORMAL));
            return;
        }
        List<Assignment> selected = itemsOn(selectedCalendarDay);
        HolidayInfo holiday = holidayInfo(selectedCalendarDay);
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView date = text(dateFormat.format(selectedCalendarDay.getTime()) + (holiday == null ? "" : " · " + holiday.shortName),
            16, color(R.color.text_primary), Typeface.BOLD);
        heading.addView(date, flexible());
        Button add = compactButton("등록");
        add.setContentDescription("선택한 날짜에 수행평가 등록");
        add.setOnClickListener(v -> openNewAssignment((Calendar) selectedCalendarDay.clone()));
        heading.addView(add);
        heading.setPadding(0, 0, 0, dp(8));
        dayAgenda.addView(heading);
        if (selected.isEmpty()) dayAgenda.addView(text("이날은 등록된 과제가 없어요.", 14, color(R.color.text_secondary), Typeface.NORMAL));
        for (Assignment item : selected) dayAgenda.addView(assignmentRow(item));
    }

    // API 23's Layout constant is identical to the newer LineBreaker constant in the SDK annotation.
    @android.annotation.SuppressLint("WrongConstant")
    private void balanceHolidayLabel(TextView label) {
        label.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
    }

    private View dayCell(Calendar day) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(6), dp(2), dp(5));
        cell.setMinimumHeight(dp(52));

        boolean inVisibleMonth = day.get(Calendar.MONTH) == visibleMonth.get(Calendar.MONTH);
        HolidayInfo holiday = holidayInfo(day);
        boolean isSunday = day.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY;
        boolean isSaturday = day.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY;
        int textColor = calendarDateColor(inVisibleMonth, isSunday, isSaturday, holiday != null);
        TextView number = text(String.valueOf(day.get(Calendar.DAY_OF_MONTH)), 14, textColor, Typeface.BOLD);
        number.setGravity(Gravity.CENTER);
        boolean isSelected = sameDay(day.getTimeInMillis(), selectedCalendarDay.getTimeInMillis());
        boolean isToday = sameDay(day.getTimeInMillis(), startOfToday().getTimeInMillis());
        if (isSelected) {
            number.setBackground(circle(color(R.color.planner_accent)));
            number.setTextColor(Color.WHITE);
        } else if (isToday) {
            number.setBackground(circle(color(R.color.lavender)));
            number.setTextColor(color(R.color.planner_accent));
        } else if (holiday != null && inVisibleMonth) {
            number.setBackground(circle(color(R.color.holiday_soft)));
        }
        number.setSingleLine(true);
        if (android.os.Build.VERSION.SDK_INT >= 26)
            number.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        cell.addView(number, new LinearLayout.LayoutParams(-1, dp(32)));

        if (holiday != null && inVisibleMonth) {
            TextView holidayLabel = text(holiday.shortName, 9, color(R.color.calendar_holiday), Typeface.BOLD);
            holidayLabel.setGravity(Gravity.CENTER);
            holidayLabel.setPadding(0,dp(1),0,dp(1));
            balanceHolidayLabel(holidayLabel);
            LinearLayout.LayoutParams holidayParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            );
            holidayParams.topMargin = dp(3);
            cell.addView(holidayLabel, holidayParams);
        }

        List<Assignment> dayAssignments = itemsOn(day);
        if (!dayAssignments.isEmpty()) {
            View dot = new View(this);
            boolean allComplete = true;
            for (Assignment assignment : dayAssignments) {
                if (!assignment.complete) {
                    allComplete = false;
                    break;
                }
            }
            dot.setBackground(circle(color(allComplete ? R.color.planner_done : R.color.planner_accent)));
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(6), dp(6));
            dotParams.topMargin = holiday != null && inVisibleMonth ? dp(3) : dp(5);
            if (allComplete) {
                ImageView check = new ImageView(this);
                check.setImageDrawable(tintedDrawable(R.drawable.ic_check_circle_outline,color(R.color.planner_done)));
                cell.addView(check, dp(16),dp(16));
            } else cell.addView(dot, dotParams);
        }
        Calendar clickedDay = (Calendar) day.clone();
        cell.setFocusable(true);
        cell.setSelected(isSelected);
        cell.setContentDescription((isToday ? "오늘, " : "") + dateFormat.format(day.getTime())
            + (holiday == null ? "" : ", " + holiday.shortName) + ", " + taskCount(dayAssignments));
        cell.setOnClickListener(view -> selectDay(clickedDay));
        return cell;
    }

    private String taskCount(List<Assignment> tasks) {
        int left = 0;
        for (Assignment task : tasks) if (!task.complete) left++;
        return "과제 " + tasks.size() + "개 중 " + left + "개 남음";
    }

    private Dialog openSearch() {
        Dialog dialog = new Dialog(this, R.style.AppTheme);
        LinearLayout screen = column();
        screen.setFitsSystemWindows(true);
        screen.setBackgroundColor(color(R.color.app_background));
        LinearLayout bar = row();
        bar.setPadding(dp(4),dp(8),dp(8),dp(8));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = iconImageButton(R.drawable.ic_chevron_left, "검색 닫기", Color.TRANSPARENT, color(R.color.text_primary));
        back.setOnClickListener(v -> dialog.dismiss());
        bar.addView(back,dp(48),dp(48));
        EditText query = editText("개인 과제 검색");
        query.setContentDescription("개인 과제 검색");
        query.setSingleLine(true);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        bar.addView(query, flexible());
        ImageButton clear = iconImageButton(R.drawable.ic_close, "검색어 지우기", Color.TRANSPARENT, color(R.color.text_secondary));
        clear.setOnClickListener(v -> query.setText(""));
        bar.addView(clear,dp(48),dp(48));
        screen.addView(bar);
        TextView count = text("",14,color(R.color.text_secondary),Typeface.BOLD);
        count.setPadding(dp(16),dp(10),dp(16),dp(14));
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.addView(count);
        ScrollView scroll = new ScrollView(this);
        LinearLayout results = column();
        results.setPadding(dp(16),0,dp(16),dp(16));
        scroll.addView(results);
        screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Runnable search = () -> {
            String key = query.getText().toString().trim().toLowerCase(Locale.ROOT);
            clear.setVisibility(key.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            results.removeAllViews();
            List<Assignment> matches = new ArrayList<>();
            for (Assignment item : assignments) {
                String haystack = item.title + " " + item.subject + " " + item.period + " " + item.detail;
                if (haystack.toLowerCase(Locale.ROOT).contains(key)) matches.add(item);
            }
            Collections.sort(matches, (a,b) -> a.complete == b.complete ? compareDue(a,b) : a.complete ? 1 : -1);
            count.setText(matches.isEmpty() ? (key.isEmpty() ? "아직 저장된 과제가 없어요." : "검색 결과가 없어요. 다른 단어를 입력해 보세요.")
                : (key.isEmpty() ? "내 과제 전체" : "검색 결과") + "  " + matches.size() + "개");
            addSearchPage(matches,0,results,dialog);
            scroll.scrollTo(0,0);
        };
        query.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(android.text.Editable s) {
                query.removeCallbacks(search);
                query.postDelayed(search, 120);
            }
        });
        dialog.setOnDismissListener(d -> query.removeCallbacks(search));
        search.run();
        dialog.setContentView(screen);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        query.requestFocus();
        dialog.show();
        return dialog;
    }

    private void addSearchPage(List<Assignment> matches, int start, LinearLayout results, Dialog dialog) {
        int end = Math.min(matches.size(),start+25);
        for (int i=start;i<end;i++) {
            Assignment item = matches.get(i);
            View result = assignmentRow(item,false);
            result.setOnClickListener(v -> { dialog.dismiss(); showDetail(item); });
            results.addView(result);
        }
        if (end < matches.size()) {
            Button more = secondaryButton("검색 결과 더 보기");
            more.setOnClickListener(v -> { results.removeView(more); addSearchPage(matches,end,results,dialog); });
            results.addView(more);
        }
    }

    private View assignmentRow(Assignment item) {
        return assignmentRow(item, true);
    }

    private View assignmentRow(Assignment item, boolean quickAction) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(72));
        line.setPadding(dp(12), dp(10), dp(6), dp(10));
        line.setBackground(roundRect(Color.WHITE, 0, dp(18)));
        PlannerUi.feedback(line);
        line.setOnClickListener(v -> showDetail(item));
        line.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        line.setLayoutParams(params);
        long today = startOfToday().getTimeInMillis();
        boolean late = !item.complete && item.dueMillis < today;
        boolean due = !item.complete && sameDay(today, item.dueMillis);
        int ink = color(item.complete ? R.color.planner_done : late || due ? R.color.danger : R.color.planner_accent);
        int background = color(item.complete ? R.color.completed : late || due ? R.color.danger_soft : R.color.lavender_soft);
        TextView date = text(new SimpleDateFormat("M.d\nE", Locale.KOREAN).format(item.dueMillis), 13, ink, Typeface.BOLD);
        date.setGravity(Gravity.CENTER);
        date.setMinimumHeight(dp(48));
        date.setBackground(roundRect(background, 0, dp(14)));
        boolean narrow = getResources().getConfiguration().screenWidthDp < 355 || getResources().getConfiguration().fontScale > 1.18f;
        if (!narrow) line.addView(date, new LinearLayout.LayoutParams(dp(54), -2));
        LinearLayout copy = column();
        copy.setPadding(narrow ? 0 : dp(12), 0, dp(4), 0);
        TextView name = text(item.title, 16, color(R.color.text_primary), Typeface.BOLD);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(name);
        TextView meta = text(item.subject + " · " + item.period, 13, color(R.color.text_secondary), Typeface.NORMAL);
        meta.setPadding(0, dp(5), 0, 0);
        meta.setMaxLines(2);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(meta);
        line.addView(copy, flexible());
        String state = item.complete ? "완료" : late ? "기한 지남" : due ? "오늘 마감" : dDayText(item.dueMillis);
        TextView status = text(state, 13, ink, Typeface.BOLD);
        if (narrow) {
            status.setText(shortDateFormat.format(item.dueMillis) + " · " + state);
            status.setPadding(0,dp(4),0,0);
            copy.addView(status);
        } else line.addView(status, -2, -2);
        if (quickAction && item.groupId == null) {
            ImageButton toggle = iconImageButton(item.complete ? R.drawable.ic_check_circle_outline : R.drawable.ic_pending,
                item.title + (item.complete ? " 미완료로 변경" : " 완료로 변경"), Color.TRANSPARENT,
                color(item.complete ? R.color.planner_done : R.color.text_secondary));
            toggle.setElevation(0);
            toggle.setOnClickListener(v -> toggleCompletion(item,true));
            line.addView(toggle,dp(48),dp(48));
        } else {
            ImageView arrow = new ImageView(this);
            arrow.setImageDrawable(tintedDrawable(R.drawable.ic_chevron_right,color(R.color.text_secondary)));
            line.addView(arrow,dp(32),dp(24));
        }
        line.setContentDescription(item.title + ", " + item.subject + ", " + item.period + ", " + dateFormat.format(item.dueMillis) + ", " + state + ", 상세 보기");
        return line;
    }

    private void toggleCompletion(Assignment item, boolean allowUndo) {
        if (findAssignmentById(item.id) != item) return;
        undoBar.removeCallbacks(hideUndo);
        undoBar.setVisibility(View.GONE);
        Assignment changed = item.copy();
        changed.complete = !item.complete;
        if (changed.complete) changed.extraReminder = 0;
        List<Assignment> next = new ArrayList<>(assignments);
        next.set(next.indexOf(item),changed);
        persist(next, () -> {
            refreshUi();
            if (!allowUndo) return;
            undoText.setText(changed.complete ? "완료했어요" : "미완료로 변경했어요");
            undoButton.setOnClickListener(v -> toggleCompletion(changed,false));
            undoBar.setVisibility(View.VISIBLE);
            undoBar.postDelayed(hideUndo,6500);
        });
    }

    private void showAssignmentListDialog(String titleValue, String subtitleValue, List<Assignment> items) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(22), dp(22), dp(18));
        card.setBackground(roundRect(color(R.color.surface_primary), 0, dp(28)));

        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.addView(text(titleValue, 21, color(R.color.text_primary), Typeface.BOLD));
        TextView count = text(subtitleValue, 13, color(R.color.text_secondary), Typeface.NORMAL);
        count.setPadding(0, dp(6), 0, 0);
        copy.addView(count);
        head.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        FrameLayout close = closeButtonTarget("안내창 닫기", color(R.color.surface_soft), color(R.color.text_primary));
        close.setOnClickListener(view -> dialog.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(head);

        ScrollView listScroll = new MaxHeightScrollView(this, (int) (getResources().getDisplayMetrics().heightPixels * 0.52f));
        listScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(list, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        listParams.topMargin = dp(18);
        card.addView(listScroll, listParams);

        for (Assignment assignment : items) {
            list.addView(dayDialogRow(assignment, dialog));
        }

        dialog.setContentView(card);
        dialog.show();
        styleCenteredDialog(dialog, 0.92f, 420);
    }

    private View dayDialogRow(Assignment assignment, Dialog parentDialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setBackground(roundRect(assignment.complete ? color(R.color.completed) : color(R.color.surface_soft), 0, dp(20)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(assignment.title + ", " + assignment.period + ", 상세 보기");

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(tintedDrawable(R.drawable.ic_assignment, color(R.color.text_primary)));
        icon.setPadding(dp(9), dp(9), dp(9), dp(9));
        icon.setBackground(circle(color(R.color.surface_primary)));
        row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(assignment.title, 16, color(R.color.text_primary), Typeface.BOLD);
        title.setSingleLine(false);
        copy.addView(title);
        String metaText = assignment.subject + " · " + assignment.period + (assignment.complete ? " · 완료" : "");
        TextView meta = text(metaText, 13, color(R.color.text_secondary), Typeface.NORMAL);
        meta.setPadding(0, dp(5), 0, 0);
        copy.addView(meta);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        copyParams.leftMargin = dp(12);
        row.addView(copy, copyParams);

        TextView dday = text(dDayText(assignment.dueMillis), 12, color(R.color.text_primary), Typeface.BOLD);
        dday.setPadding(dp(10), dp(5), dp(10), dp(5));
        dday.setBackground(pill(color(R.color.lavender), 0));
        row.addView(dday);

        row.setOnClickListener(view -> {
            parentDialog.dismiss();
            showDetail(assignment);
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dp(10);
        row.setLayoutParams(params);
        return row;
    }

    private void showDetail(Assignment assignment) {
        if (assignment.groupId != null) {
            startActivity(new Intent(this,GroupActivity.class).putExtra("noticeMember",plannerUid)
                .putExtra("noticeGroup",assignment.groupId).putExtra("noticeTask",assignment.id));
            return;
        }
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(22), dp(22), dp(22));
        card.setBackground(roundRect(color(R.color.surface_primary), 0, dp(28)));

        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(assignment.title, 22, color(R.color.text_primary), Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout close = closeButtonTarget("상세 정보 닫기", color(R.color.surface_soft), color(R.color.text_primary));
        close.setOnClickListener(view -> dialog.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ScrollView detailScroll = new MaxHeightScrollView(this, (int) (getResources().getDisplayMetrics().heightPixels * 0.48f));
        detailScroll.setFillViewport(false);
        detailScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        detailScroll.setClipToPadding(false);
        LinearLayout detailContent = new LinearLayout(this);
        detailContent.setOrientation(LinearLayout.VERTICAL);
        detailScroll.addView(detailContent, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        detailContent.addView(head);
        TextView meta = text(assignment.subject + " · " + assignment.period + " · " + dateFormat.format(assignment.dueMillis), 13, color(R.color.text_secondary), Typeface.NORMAL);
        meta.setPadding(0, dp(10), 0, 0);
        detailContent.addView(meta);

        TextView dday = text(assignment.complete ? "완료" : dDayText(assignment.dueMillis), 13, color(R.color.text_primary), Typeface.BOLD);
        dday.setPadding(dp(12), dp(6), dp(12), dp(6));
        dday.setBackground(pill(assignment.complete ? color(R.color.completed) : color(R.color.butter_yellow), 0));
        LinearLayout.LayoutParams ddayParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ddayParams.topMargin = dp(14);
        detailContent.addView(dday, ddayParams);

        if (!assignment.detail.isEmpty()) {
            TextView detailLabel = eyebrow("세부 내용");
            detailLabel.setPadding(0, dp(20), 0, dp(8));
            detailContent.addView(detailLabel);
            TextView detail = text(assignment.detail, 15, color(R.color.text_primary), Typeface.NORMAL);
            detail.setPadding(dp(16), dp(14), dp(16), dp(14));
            detail.setBackground(roundRect(color(R.color.surface_soft), 0, dp(18)));
            detailContent.addView(detail);
        }

        if (!assignment.photos.isEmpty()) {
            TextView photoLabel = eyebrow("첨부사진");
            photoLabel.setPadding(0, dp(20), 0, dp(8));
            detailContent.addView(photoLabel);
            detailContent.addView(detailPhotos(assignment.photos));
        }

        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        scrollParams.weight = 1;
        scrollParams.topMargin = dp(6);
        card.addView(detailScroll, scrollParams);

        LinearLayout actions = row();
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(14);
        Button delete = actionButton("삭제", color(R.color.danger_soft), color(R.color.danger));
        delete.setOnClickListener(view -> confirmDelete(assignment, dialog));
        actions.addView(delete, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button edit = actionButton("수정", color(R.color.lavender_soft), color(R.color.text_primary));
        edit.setOnClickListener(view -> {
            dialog.dismiss();
            editAssignment(assignment);
        });
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        editParams.leftMargin = dp(8);
        actions.addView(edit, editParams);
        Button complete = actionButton(assignment.complete ? "완료 취소" : "완료", color(R.color.planner_accent), Color.WHITE);
        complete.setContentDescription(assignment.complete ? "미완료로 변경" : "완료로 변경");
        for (Button action : new Button[]{delete, edit, complete}) {
            action.setPadding(dp(4), dp(6), dp(4), dp(6));
        }
        actions.setGravity(Gravity.CENTER_VERTICAL);
        complete.setOnClickListener(view -> {
            toggleCompletion(assignment,true);
            dialog.dismiss();
        });
        LinearLayout.LayoutParams completeParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f);
        completeParams.leftMargin = dp(8);
        actions.addView(complete, completeParams);
        card.addView(actions, actionsParams);

        dialog.setContentView(card);
        dialog.show();
        styleCenteredDialog(dialog, 0.92f, 440);
    }

    private HorizontalScrollView detailPhotos(List<String> attachments) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout photos = row();
        for (String photo : attachments) {
            ImageView image = new ImageView(this);
            PhotoThumbnails.load(image, Uri.parse(photo), dp(92), R.drawable.ic_photo, () -> {
                image.setContentDescription("사진을 열 수 없어요. 수정 화면에서 다시 연결하세요.");
                image.setOnClickListener(v -> Toast.makeText(this,"수정 화면에서 ‘사진 다시 연결’을 선택해 주세요.",Toast.LENGTH_LONG).show());
            });
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setContentDescription("첨부사진 크게 보기");
            image.setBackground(roundRect(color(R.color.surface_soft), 0, dp(16)));
            image.setClipToOutline(true);
            image.setOnClickListener(view -> openPhoto(Uri.parse(photo)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(92), dp(92));
            params.rightMargin = dp(8);
            photos.addView(image, params);
        }
        scroll.addView(photos);
        return scroll;
    }

    private void confirmDelete(Assignment assignment, Dialog parentDialog) {
        Dialog confirm = new Dialog(this);
        confirm.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(22), dp(22), dp(22));
        card.setBackground(roundRect(color(R.color.surface_primary), 0, dp(26)));
        card.addView(text("‘" + assignment.title + "’ 과제를 삭제할까요?", 20, color(R.color.text_primary), Typeface.BOLD));
        TextView message = text("삭제하면 되돌릴 수 없어요.", 14, color(R.color.text_secondary), Typeface.NORMAL);
        message.setPadding(0, dp(10), 0, dp(20));
        card.addView(message);
        LinearLayout actions = row();
        Button cancel = actionButton("취소", color(R.color.surface_soft), color(R.color.text_primary));
        cancel.setOnClickListener(view -> confirm.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
        Button delete = actionButton("삭제", color(R.color.danger), Color.WHITE);
        delete.setOnClickListener(view -> {
            List<Assignment> next = new ArrayList<>(assignments);
            if (!next.remove(assignment)) return;
            persist(next,()-> {
                refreshUi();
                confirm.dismiss();
                parentDialog.dismiss();
            });
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, -2, 1);
        deleteParams.leftMargin = dp(8);
        actions.addView(delete, deleteParams);
        card.addView(actions);
        ScrollView content = new ScrollView(this);
        content.addView(card);
        confirm.setContentView(content);
        confirm.show();
        styleCenteredDialog(confirm, 0.88f, 400);
    }

    private void editAssignment(Assignment assignment) {
        if (assignment.id != null && assignment.id.equals(editingAssignmentId)) {
            showPage(FORM);
            return;
        }
        Runnable loadEditForm = () -> {
            prefs.edit().remove(PersonalCalendar.DRAFT+plannerUid).apply();
            loadAssignmentIntoForm(assignment);
        };
        if ((hasDraftChanges() || prefs.contains(PersonalCalendar.DRAFT+plannerUid)) && (editingAssignmentId == null || !editingAssignmentId.equals(assignment.id))) {
            showDiscardDraftDialog(loadEditForm);
            return;
        }
        loadEditForm.run();
    }

    private void loadAssignmentIntoForm(Assignment assignment) {
        editingAssignment = assignment;
        editingAssignmentId = assignment.id;
        titleInput.setText(assignment.title);
        detailInput.setText(assignment.detail);
        selectedPhotos.clear();
        for (String photo : assignment.photos) {
            selectedPhotos.add(Uri.parse(photo));
        }
        refreshPhotoStatusText();
        refreshPhotoPreview();
        selectedDueDate.setTimeInMillis(assignment.dueMillis);
        dueDateButton.setText(dateFormat.format(selectedDueDate.getTime()));
        setSpinnerValue(periodSpinner, assignment.period);
        subjectInput.setText(assignment.subject);
        subjectInput.setError(null);
        showFormBody();
        updateFormMode();
        scrollTo(formSection);
        titleInput.requestFocus();
    }

    private void showNavigationMenu() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(28), dp(24), dp(28));
        panel.setBackground(sidePanelBackground());

        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("메뉴", 24, color(R.color.text_primary), Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout close = closeButtonTarget("메뉴 닫기", color(R.color.surface_soft), color(R.color.text_primary));
        close.setOnClickListener(view -> dialog.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(head);

        TextView mainLabel = eyebrow("주요 화면");
        mainLabel.setPadding(0, dp(28), 0, dp(8));
        panel.addView(mainLabel);
        panel.addView(sideMenuButton(R.drawable.ic_find, "개인 과제 검색", dialog, this::openSearch));
        panel.addView(sideMenuButton(R.drawable.ic_week, "이번 주 수행평가", dialog, () -> scrollTo(weekSection)));
        panel.addView(sideMenuButton(R.drawable.ic_calendar, "캘린더 보기", dialog, () -> scrollTo(calendarSection)));
        panel.addView(sideMenuButton(R.drawable.ic_group_outline, "내 그룹 · 그룹 일정", dialog,
            () -> startActivity(new Intent(this, GroupActivity.class))));

        TextView settingLabel = eyebrow("과제 및 계정");
        settingLabel.setPadding(0, dp(24), 0, dp(8));
        panel.addView(settingLabel);
        panel.addView(sideMenuButton(R.drawable.ic_add_outline, "수행평가 등록", dialog, this::openFormAndScroll));
        panel.addView(sideMenuButton(R.drawable.ic_notifications, "알림 설정", dialog, this::openReminderAndScroll));


        FirebaseUser account = firebaseAuth.getCurrentUser();
        boolean signedIn = account != null && !account.isAnonymous();
        panel.addView(sideMenuButton(R.drawable.ic_person, signedIn ? "마이페이지" : account != null ? "게스트 계정 관리" : "로그인", dialog,
            () -> startActivity(new android.content.Intent(this, signedIn ? MyPageActivity.class : AuthActivity.class))));

        ScrollView menuScroll = new ScrollView(this);
        menuScroll.setFillViewport(true);
        menuScroll.addView(panel);
        dialog.setContentView(menuScroll);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.END);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min((int) (getResources().getDisplayMetrics().widthPixels * 0.86f), dp(360));
            attributes.height = WindowManager.LayoutParams.MATCH_PARENT;
            attributes.dimAmount = 0.42f;
            attributes.windowAnimations = R.style.SidePanelAnimation;
            window.setAttributes(attributes);
        }
        dialog.show();

        if (window != null) {
            window.setLayout(
                Math.min((int) (getResources().getDisplayMetrics().widthPixels * 0.86f), dp(360)),
                WindowManager.LayoutParams.MATCH_PARENT
            );
        }
    }

    private Button sideMenuButton(int iconRes, String value, Dialog dialog, Runnable action) {
        Button button = new Button(this);
        styleAppButton(button, dp(52));
        button.setText(value);
        button.setTextColor(color(R.color.text_primary));
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setPadding(dp(18), 0, dp(18), 0);
        button.setCompoundDrawablesWithIntrinsicBounds(tintedDrawable(iconRes, color(R.color.text_primary)), null, null, null);
        button.setCompoundDrawablePadding(dp(12));
        button.setBackground(roundRect(color(R.color.surface_soft), 0, dp(16)));
        PlannerUi.feedback(button);
        button.setOnClickListener(view -> {
            dialog.dismiss();
            rootScrollView.post(action);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dp(8);
        button.setLayoutParams(params);
        return button;
    }

    private void openFormAndScroll() {
        openNewAssignment(startOfToday());
    }

    private void openNewAssignment(Calendar due) {
        Runnable openNewForm = () -> {
            editingAssignment = null;
            editingAssignmentId = null;
            clearForm(due);
            updateFormMode();
            showFormBody();
            scrollTo(formSection);
        };
        if (hasDraftChanges() || prefs.contains(PersonalCalendar.DRAFT + plannerUid)) {
            showDiscardDraftDialog(openNewForm);
            return;
        }
        openNewForm.run();
    }

    private void rememberSubject(String subject) {
        JSONArray list = new JSONArray().put(subject);
        for (String old : subjects()) if (!subject.equals(old) && list.length()<4) list.put(old);
        prefs.edit().putString("subjects."+plannerUid,list.toString()).apply();
        refreshSubjects();
    }
    private List<String> subjects() {
        List<String> recent = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(prefs.getString("subjects."+plannerUid,"[]"));
            for (int i=0;i<list.length();i++) recent.add(list.getString(i));
        } catch (JSONException ignored) { }
        return recent;
    }
    private void refreshSubjects() {
        recentSubjects.removeAllViews();
        for (String name : subjects()) {
            Button chip = compactButton(name);
            chip.setMaxWidth(dp(150));
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setOnClickListener(v -> subjectInput.setText(name));
            recentSubjects.addView(chip);
        }
    }

    private void showFormBody() {
        if (formBody != null) {
            formBody.setVisibility(View.VISIBLE);
            updateDueDate();
        }
    }

    private void openReminderAndScroll() {
        if (reminderBody != null) {
            reminderBody.setVisibility(View.VISIBLE);
        }
        scrollTo(reminderSection);
    }

    private void scrollTo(View target) {
        if (target == null || rootScrollView == null) {
            return;
        }
        if (target == weekSection) {
            filter = WEEK;
            refreshWeek();
            showPage(HOME);
            rootScrollView.post(() -> {
                if (page == HOME) rootScrollView.smoothScrollTo(0, Math.max(0, target.getTop() - dp(12)));
            });
        } else if (target == calendarSection) showPage(MONTH);
        else if (target == formSection) showPage(FORM);
        else if (target == reminderSection) showPage(REMINDERS);
    }

    private void openPhoto(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (Exception exception) {
            Toast.makeText(this, "사진을 열 수 없습니다", Toast.LENGTH_SHORT).show();
        }
    }

    private void resetDueDate(Calendar due) {
        selectedDueDate = (Calendar) due.clone();
        initialDueMillis = selectedDueDate.getTimeInMillis();
    }

    private void clearForm() {
        clearForm(startOfToday());
    }

    private void clearForm(Calendar due) {
        prefs.edit().remove(PersonalCalendar.DRAFT + plannerUid).apply();
        resumeDraft.setVisibility(View.GONE);
        titleInput.setText("");
        detailInput.setText("");
        subjectInput.setText("");
        subjectInput.setError(null);
        periodSpinner.setSelection(0);
        periodErrorText.setVisibility(View.GONE);
        selectedPhotos.clear();
        resetDueDate(due);
        updateDueDate();
        refreshPhotoStatusText();
        refreshPhotoPreview();
    }

    private void cancelFormEditing() {
        Runnable cancel = () -> {
            editingAssignment = null;
            editingAssignmentId = null;
            clearForm();
            updateFormMode();
            Toast.makeText(this, "수정을 취소했어요", Toast.LENGTH_SHORT).show();
        };
        if (hasDraftChanges()) {
            showDiscardDraftDialog(cancel);
        } else {
            cancel.run();
        }
    }

    private void updateFormMode() {
        boolean editing = editingAssignmentId != null;
        if (formHeading != null) {
            formHeading.setText(editing ? "수행평가 수정" : "수행평가 등록");
        }
        if (formSaveButton != null) {
            formSaveButton.setText(editing ? "수정 저장" : "등록하기");
        }
        if (formCancelButton != null) {
            formCancelButton.setVisibility(editing ? View.VISIBLE : View.GONE);
        }
    }

    private boolean hasDraftChanges() {
        if (titleInput == null || detailInput == null || subjectInput == null || periodSpinner == null) {
            return false;
        }
        if (editingAssignmentId != null) {
            Assignment original = findAssignmentById(editingAssignmentId);
            if (original == null) {
                return true;
            }
            return !original.title.equals(titleInput.getText().toString().trim())
                || !original.detail.equals(detailInput.getText().toString().trim())
                || !original.subject.equals(currentSubjectFromForm())
                || !original.period.equals(periodSpinner.getSelectedItem().toString())
                || original.dueMillis != selectedDueDate.getTimeInMillis()
                || !samePhotos(original.photos, selectedPhotos);
        }
        boolean dueDateChanged = selectedDueDate != null && !sameDay(selectedDueDate.getTimeInMillis(), initialDueMillis);
        return titleInput.getText().toString().trim().length() > 0
            || detailInput.getText().toString().trim().length() > 0
            || !currentSubjectFromForm().isEmpty()
            || periodSpinner.getSelectedItemPosition() != 0
            || !selectedPhotos.isEmpty()
            || dueDateChanged;
    }

    private String currentSubjectFromForm() {
        return subjectInput.getText().toString().trim();
    }

    private boolean samePhotos(List<String> originalPhotos, List<Uri> currentPhotos) {
        if (originalPhotos.size() != currentPhotos.size()) {
            return false;
        }
        for (int i = 0; i < originalPhotos.size(); i++) {
            if (!originalPhotos.get(i).equals(currentPhotos.get(i).toString())) {
                return false;
            }
        }
        return true;
    }

    private void showDiscardDraftDialog(Runnable onDiscard) {
        Dialog confirm = new Dialog(this);
        confirm.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(22), dp(22), dp(22));
        card.setBackground(roundRect(color(R.color.surface_primary), 0, dp(26)));
        card.addView(text("작성 중인 내용을 버릴까요?", 20, color(R.color.text_primary), Typeface.BOLD));
        TextView message = text("지금 작성한 내용은 사라져요.", 14, color(R.color.text_secondary), Typeface.NORMAL);
        message.setPadding(0, dp(10), 0, dp(20));
        card.addView(message);
        LinearLayout actions = row();
        Button keep = actionButton("계속 작성", color(R.color.surface_soft), color(R.color.text_primary));
        keep.setOnClickListener(view -> confirm.dismiss());
        actions.addView(keep, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button discard = actionButton("버리기", color(R.color.danger), Color.WHITE);
        discard.setOnClickListener(view -> {
            confirm.dismiss();
            onDiscard.run();
        });
        LinearLayout.LayoutParams discardParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        discardParams.leftMargin = dp(8);
        actions.addView(discard, discardParams);
        card.addView(actions);
        confirm.setContentView(card);
        confirm.show();
        styleCenteredDialog(confirm, 0.88f, 400);
    }

    private void restoreTransientState(Bundle savedInstanceState) {
        titleInput.setText(savedInstanceState.getString(STATE_TITLE, ""));
        detailInput.setText(savedInstanceState.getString(STATE_DETAIL, ""));
        subjectInput.setText(savedInstanceState.getString(STATE_CUSTOM_SUBJECT, ""));
        periodSpinner.setSelection(clampSpinnerIndex(periodSpinner, savedInstanceState.getInt(STATE_PERIOD_INDEX, 0)));
        initialDueMillis = savedInstanceState.getLong(STATE_INITIAL_DUE, initialDueMillis);
        selectedDueDate.setTimeInMillis(savedInstanceState.getLong(STATE_DUE_MILLIS, initialDueMillis));
        dueDateButton.setText(dateFormat.format(selectedDueDate.getTime()));

        selectedPhotos.clear();
        ArrayList<String> photoStrings = savedInstanceState.getStringArrayList(STATE_PHOTOS);
        if (photoStrings != null) {
            for (String photo : photoStrings) {
                selectedPhotos.add(Uri.parse(photo));
            }
        }
        refreshPhotoStatusText();
        refreshPhotoPreview();

        editingAssignmentId = savedInstanceState.getString(STATE_EDITING_ID);
        editingAssignment = editingAssignmentId == null ? null : findAssignmentById(editingAssignmentId);
        if (editingAssignmentId != null && editingAssignment == null) {
            editingAssignmentId = null;
        }

        visibleMonth.setTimeInMillis(savedInstanceState.getLong(STATE_VISIBLE_MONTH, visibleMonth.getTimeInMillis()));
        selectedCalendarDay.setTimeInMillis(savedInstanceState.getLong(STATE_SELECTED_DAY, selectedCalendarDay.getTimeInMillis()));
        reminderDraftDays = savedInstanceState.getInt(STATE_REMINDER_DRAFT_DAYS, prefs.getInt(KEY_REMINDER_DAYS, 0));
        reminderDraftTime = savedInstanceState.getString(STATE_REMINDER_DRAFT_TIME, prefs.getString(KEY_REMINDER_TIME, null));
        reminderDaySpinner.setSelection(clampSpinnerIndex(reminderDaySpinner, reminderDraftDays));
        updateReminderTimeButton();
        updateFormMode();

        if (savedInstanceState.getBoolean(STATE_FORM_VISIBLE, false)) {
            showFormBody();
        }
        if (savedInstanceState.getBoolean(STATE_REMINDER_VISIBLE, false) && reminderBody != null) {
            reminderBody.setVisibility(View.VISIBLE);
        }
    }

    private int clampSpinnerIndex(Spinner spinner, int index) {
        if (spinner == null || spinner.getCount() == 0) {
            return 0;
        }
        return Math.max(0, Math.min(index, spinner.getCount() - 1));
    }

    private Assignment findAssignmentById(String id) {
        if (id == null) {
            return null;
        }
        for (Assignment assignment : assignments) {
            if (id.equals(assignment.id)) {
                return assignment;
            }
        }
        return null;
    }

    private void loadReminderDraftFromSavedSettings() {
        reminderDraftDays = prefs.getInt(KEY_REMINDER_DAYS, 0);
        reminderDraftTime = prefs.getString(KEY_REMINDER_TIME, null);
        if (reminderDaySpinner != null) {
            reminderDaySpinner.setSelection(clampSpinnerIndex(reminderDaySpinner, reminderDraftDays));
        }
        updateReminderTimeButton();
    }

    private void updateReminderTimeButton() {
        if (reminderTimeButton != null) {
            reminderTimeButton.setText(reminderDraftTime == null || reminderDraftTime.isEmpty() ? "알림 시간 선택" : reminderDraftTime);
        }
    }

    private void refreshReminderSummary() {
        if (reminderSummary == null) return;
        boolean enabled = prefs.getBoolean(ReminderScheduler.ENABLED, false);
        reminderOff.setVisibility(enabled ? View.VISIBLE : View.GONE);
        reminderSave.setText(enabled ? "변경 저장" : "알림 켜기");
        boolean allowed = enabled && ReminderScheduler.allowed(this);
        reminderSummary.setBackground(roundRect(color(allowed ? R.color.completed : enabled ? R.color.butter_yellow : R.color.lavender_soft),0,dp(16)));
        reminderSummary.setTextColor(color(allowed ? R.color.planner_done : R.color.text_primary));
        reminderSummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (!enabled) {
            reminderSummary.setText("알림 꺼짐\n마감일 기준과 시간을 선택해 주세요.");
            return;
        }
        String day = reminderDaySpinner.getItemAtPosition(clampSpinnerIndex(reminderDaySpinner, prefs.getInt(KEY_REMINDER_DAYS, 0))).toString();
        String time = prefs.getString(KEY_REMINDER_TIME, "시간 미선택");
        if (!allowed) {
            if (reminderSystemSettings != null && reminderMoreButton != null) {
                reminderSystemSettings.setVisibility(View.VISIBLE);
                reminderMoreButton.setText("추가 설정 접기");
                reminderMoreButton.setContentDescription("휴대폰 알림 권한과 정확한 시간 설정 접기");
            }
            reminderSummary.setText(day + " · " + time + " 저장됨\n휴대폰에서 알림이 차단돼 있어요. ‘휴대폰 알림 설정 열기’에서 허용해 주세요.");
            return;
        }
        long next = prefs.getLong(ReminderScheduler.PENDING, -1);
        reminderSummary.setText(day + " · " + time + " 알림 켜짐\n"
            + (next > 0 ? "다음 개인 알림: " + new SimpleDateFormat("M월 d일 HH:mm", Locale.KOREAN).format(new java.util.Date(next))
                : "예약된 개인 알림이 없어요.")
            + (ReminderScheduler.exact(this) ? "" : "\n절전 상태에서는 늦게 올 수 있어요. ‘추가 설정’에서 ‘정확한 시간 알림 허용’을 눌러 주세요."));
    }

    private void requestReminderPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8205);
        } else if (!ReminderScheduler.allowed(this)) openNotificationSettings();
    }

    private void openNotificationSettings() {
        Intent settings = android.os.Build.VERSION.SDK_INT >= 26
            ? new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, ReminderScheduler.CHANNEL)
            : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
        try { startActivity(settings); }
        catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "휴대폰 설정에서 앱 알림을 허용해 주세요", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 8205) {
            ReminderScheduler.reschedule(this);
            refreshReminderSummary();
            if (!ReminderScheduler.allowed(this)) Toast.makeText(this, "알림을 받으려면 휴대폰 설정에서 알림을 허용해 주세요", Toast.LENGTH_LONG).show();
        }
    }

    private void loadAssignments() {
        PersonalCalendar.Read data = PersonalCalendar.read(prefs,plannerUid);
        loadedJson = data.raw;
        damaged = data.damaged;
        assignments.clear();
        try {
            for (JSONObject task : data.valid) assignments.add(Assignment.fromJson(task));
        } catch (JSONException invalid) { damaged = true; }
    }

    private void showRecovery() {
        PersonalCalendar.Read data = PersonalCalendar.read(prefs,plannerUid);
        String[] titles = new String[data.valid.size()];
        for (int i=0;i<titles.length;i++) titles[i] = data.valid.get(i).optString("title");
        AlertDialog.Builder prompt = new AlertDialog.Builder(this)
            .setTitle("일부 과제를 읽지 못했어요 · 저장 잠금")
            .setNegativeButton("닫기",null);
        if (titles.length == 0) prompt.setMessage("원본을 보존했어요. 복구 가능한 항목이 없어 저장을 중단했어요.");
        else prompt.setItems(titles,null).setPositiveButton("정상 항목 " + titles.length + "개 복구",(d,w) -> {
            if (PersonalCalendar.recover(prefs,plannerUid,data)) {
                AssignmentSync.get(this).migrate();
                loadAssignments();
                ReminderScheduler.reschedule(this);
                refreshUi();
                Toast.makeText(this,"원본을 따로 보관하고 정상 과제를 복구했어요.",Toast.LENGTH_LONG).show();
            } else Toast.makeText(this,"복구하지 못했어요. 다시 확인해 주세요.",Toast.LENGTH_LONG).show();
        });
        prompt.show();
    }

    // Callers replace modified objects rather than mutating the list shown on screen.
    private void persist(List<Assignment> next, Runnable success) {
        if (saving || !checkAccount()) return;
        if (damaged) { showRecovery(); return; }
        saving = true;
        formSaveButton.setEnabled(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        String before = loadedJson;
        Context app = getApplicationContext();
        PersonalCalendar.WRITER.execute(() -> {
            JSONArray array = new JSONArray();
            for (Assignment item : next) array.put(item.toJson());
            String json = array.toString();
            boolean ok = before.equals(prefs.getString(PersonalCalendar.key(plannerUid),"[]"))
                && PersonalCalendar.save(prefs,plannerUid,json);
            if (ok) {
                try { ReminderScheduler.reschedule(app); }
                catch (RuntimeException failure) { prefs.edit().remove(ReminderScheduler.PENDING).apply(); }
            }
            runOnUiThread(() -> {
                saving = false;
                if (isDestroyed() || isFinishing()) return;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                formSaveButton.setEnabled(true);
                if (!checkAccount()) return;
                if (!ok) {
                    loadAssignments();
                    refreshUi();
                    Toast.makeText(this,"저장하지 못했어요. 입력 내용을 확인하고 다시 시도해 주세요.",Toast.LENGTH_LONG).show();
                    return;
                }
                assignments.clear(); assignments.addAll(next);
                loadedJson = json;
                success.run();
            });
        });
    }

    private void keepDraft() {
        String key = PersonalCalendar.DRAFT + plannerUid;
        if (!hasDraftChanges()) return;
        try {
            JSONObject data = new JSONObject().put("title",titleInput.getText().toString())
                .put("subject",subjectInput.getText().toString()).put("detail",detailInput.getText().toString())
                .put("period",periodSpinner.getSelectedItemPosition()).put("due",selectedDueDate.getTimeInMillis())
                .put("initial",initialDueMillis).put("edit",editingAssignmentId);
            JSONArray photos = new JSONArray();
            for (Uri uri : selectedPhotos) photos.put(uri.toString());
            prefs.edit().putString(key,data.put("photos",photos).toString()).apply();
        } catch (JSONException e) { Toast.makeText(this,"초안을 보관하지 못했어요.",Toast.LENGTH_LONG).show(); }
    }

    private void restoreDraft(String owner) {
        if (!checkAccount() || (!owner.isEmpty() && !owner.equals(plannerUid))) return;
        Runnable restore = () -> {
            try {
                JSONObject data = new JSONObject(prefs.getString(PersonalCalendar.DRAFT + owner,""));
                Bundle b = new Bundle();
                b.putString(STATE_TITLE,data.getString("title"));
                b.putString(STATE_CUSTOM_SUBJECT,data.getString("subject"));
                b.putString(STATE_DETAIL,data.getString("detail"));
                b.putInt(STATE_PERIOD_INDEX,data.getInt("period"));
                b.putLong(STATE_DUE_MILLIS,data.getLong("due"));
                b.putLong(STATE_INITIAL_DUE,data.getLong("initial"));
                if (owner.equals(plannerUid)) b.putString(STATE_EDITING_ID,data.optString("edit",null));
                ArrayList<String> photos = new ArrayList<>();
                JSONArray saved = data.getJSONArray("photos");
                for (int i=0;i<saved.length();i++) photos.add(saved.getString(i));
                b.putStringArrayList(STATE_PHOTOS,photos);
                restoreTransientState(b);
                showPage(FORM);
            } catch (JSONException invalid) { Toast.makeText(this,"초안을 읽지 못했어요.",Toast.LENGTH_LONG).show(); }
        };
        if (hasDraftChanges() || (!owner.equals(plannerUid) && prefs.contains(PersonalCalendar.DRAFT+plannerUid))) showDiscardDraftDialog(restore); else restore.run();
    }

    private void showImport() {
        if (plannerUid.isEmpty() || !checkAccount()) return;
        PersonalCalendar.Read data = PersonalCalendar.read(prefs,"");
        List<JSONObject> choices = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (JSONObject task : data.valid) {
            if (findAssignmentById(task.optString("id")) != null) continue;
            choices.add(task);
            names.add(task.optString("title") + " · " + task.optString("subject") + " · "
                + shortDateFormat.format(task.optLong("dueMillis")));
        }
        boolean[] selected = new boolean[choices.size()];
        AlertDialog.Builder prompt = new AlertDialog.Builder(this).setTitle("로그인 전 일정 · 내 과제만 선택")
            .setNegativeButton("닫기",null);
        if (choices.isEmpty()) prompt.setMessage("새로 가져올 과제가 없어요.");
        else prompt.setMultiChoiceItems(names.toArray(new String[0]),selected,(d,i,checked)->selected[i]=checked)
            .setPositiveButton("선택한 과제 복사",(d,w) -> {
                List<Assignment> next = new ArrayList<>(assignments);
                try {
                    for (int i=0;i<choices.size();i++) if (selected[i] && findAssignmentById(choices.get(i).getString("id")) == null)
                        next.add(Assignment.fromJson(choices.get(i)));
                } catch (JSONException invalid) { return; }
                int count = next.size() - assignments.size();
                if (count == 0) return;
                persist(next,()-> {
                    scope = ALL; filter = WEEK;
                    refreshUi();
                    Toast.makeText(this,count+"개를 복사했어요. 로그인 전 원본은 그대로예요.",Toast.LENGTH_LONG).show();
                });
            });
        if (prefs.contains(PersonalCalendar.DRAFT)) prompt.setNeutralButton("초안 가져오기",(d,w)->restoreDraft(""));
        importDialog = prompt.show();
        importDialog.setOnDismissListener(d -> importDialog = null);
    }

    private void savedNotice(Assignment item) {
        String info = ReminderScheduler.status(this,item.toJson());
        String message = "과제를 저장했어요. " + info;
        Calendar morning = startOfToday();
        morning.add(Calendar.DATE,1);
        morning.set(Calendar.HOUR_OF_DAY,7);
        if (!isFinishing() && hasWindowFocus() && info.endsWith("시간이 지났어요.") &&
                startOfDay(morning.getTimeInMillis()).getTimeInMillis() <= item.dueMillis) {
            new AlertDialog.Builder(this).setMessage(message)
                .setNegativeButton("그대로 두기",null)
                .setPositiveButton("내일 오전 7시에 알림 받기",(d,w) -> {
                    if (findAssignmentById(item.id) != item || item.complete) return;
                    Assignment copy = item.copy();
                    copy.extraReminder = morning.getTimeInMillis();
                    List<Assignment> next = new ArrayList<>(assignments);
                    next.set(next.indexOf(item),copy);
                    persist(next,()-> {
                        refreshUi();
                        Toast.makeText(this,ReminderScheduler.status(this,copy.toJson()),Toast.LENGTH_LONG).show();
                    });
                }).show();
        } else Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }

    private String dDayText(long dueMillis) {
        long diff = (startOfDay(dueMillis).getTimeInMillis() - startOfToday().getTimeInMillis()) / 86_400_000L;
        if (diff == 0) {
            return "D-day";
        }
        return diff > 0 ? "D-" + diff : "D+" + Math.abs(diff);
    }

    private Calendar startOfToday() {
        return startOfDay(System.currentTimeMillis());
    }

    private Calendar startOfDay(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    private boolean sameDay(long first, long second) {
        Calendar a = startOfDay(first);
        Calendar b = startOfDay(second);
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private int calendarDateColor(boolean inVisibleMonth, boolean isSunday, boolean isSaturday, boolean isHoliday) {
        if (!inVisibleMonth) {
            return color(R.color.calendar_muted);
        }
        if (isHoliday || isSunday) {
            return color(R.color.calendar_holiday);
        }
        if (isSaturday) {
            return color(R.color.calendar_saturday);
        }
        return color(R.color.text_primary);
    }

    private HolidayInfo holidayInfo(Calendar day) {
        return HolidayInfo.forDay(day);
    }

    private boolean setSpinnerValue(Spinner spinner, String value) {
        for (int i = 0; i < spinner.getCount(); i++) {
            if (spinner.getItemAtPosition(i).toString().equals(value)) {
                spinner.setSelection(i);
                return true;
            }
        }
        return false;
    }

    private LinearLayout card() {
        return surfaceCard(color(R.color.surface_primary), color(R.color.outline));
    }

    private LinearLayout surfaceCard(int backgroundColor, int strokeColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(roundRect(backgroundColor, strokeColor, dp(24)));
        card.setElevation(0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(14);
        card.setLayoutParams(params);
        return card;
    }

    private TextView sectionTitle(String value) {
        TextView title = text(value, 23, color(R.color.text_primary), Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(8));
        return title;
    }

    private TextView eyebrow(String value) {
        TextView view = text(value, 12, color(R.color.text_secondary), Typeface.BOLD);
        view.setPadding(0, 0, 0, dp(6));
        return view;
    }

    private TextView label(String value) {
        TextView label = text(value, 13, color(R.color.text_primary), Typeface.BOLD);
        label.setPadding(0, dp(10), 0, dp(6));
        return label;
    }

    private TextView errorText(String value) {
        TextView view = text(value, 12, color(R.color.danger), Typeface.BOLD);
        view.setPadding(dp(4), 0, dp(4), dp(8));
        view.setVisibility(View.GONE);
        return view;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, style);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private EditText editText(String hint) {
        EditText input = new EditText(this);
        input.setId(View.generateViewId());
        input.setSaveEnabled(false);
        input.setHint(hint);
        input.setTextSize(16);
        input.setTextColor(color(R.color.text_primary));
        input.setHintTextColor(color(R.color.text_secondary));
        input.setSingleLine(false);
        input.setMinHeight(dp(52));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        PlannerUi.field(input, R.color.surface_soft);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        input.setLayoutParams(params);
        return input;
    }

    private Spinner spinner(String[] items) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(dp(52));
        spinner.setPadding(dp(8), 0, dp(8), 0);
        android.graphics.drawable.LayerDrawable field = new android.graphics.drawable.LayerDrawable(new Drawable[]{
            roundRect(color(R.color.surface_soft), 0, dp(16)),
            tintedDrawable(R.drawable.ic_expand_more_outline, color(R.color.text_secondary))
        });
        field.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
        field.setLayerInsetRight(1, dp(10));
        spinner.setBackground(field);
        spinner.setPadding(dp(4), 0, dp(34), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        spinner.setLayoutParams(params);
        return spinner;
    }

    private Button primaryButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(Color.WHITE);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        styleAppButton(button, dp(52));
        button.setBackground(pill(color(R.color.planner_accent), 0));
        PlannerUi.feedback(button);
        return button;
    }

    private Button secondaryButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(color(R.color.text_primary));
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        styleAppButton(button, dp(50));
        button.setBackground(pill(color(R.color.surface_soft), 0));
        PlannerUi.feedback(button);
        return button;
    }

    private Button outlinedButton(String value) {
        Button button = secondaryButton(value);
        button.setBackground(pill(color(R.color.surface_primary), color(R.color.outline)));
        PlannerUi.feedback(button);
        return button;
    }

    private Button compactButton(String value) {
        Button button = secondaryButton(value);
        button.setMinWidth(dp(72));
        styleAppButton(button, dp(50));
        button.setPadding(dp(16), dp(2), dp(16), dp(3));
        button.setBackground(pill(color(R.color.lavender_soft), 0));
        return button;
    }

    private ImageButton iconImageButton(int iconRes, String description, int backgroundColor, int iconColor) {
        ImageButton button = new ImageButton(this);
        button.setImageDrawable(tintedDrawable(iconRes, iconColor));
        button.setContentDescription(description);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setBackground(circle(backgroundColor));
        PlannerUi.feedback(button);
        button.setElevation(dp(1));
        return button;
    }

    private ImageView closeVisual(int backgroundColor, int iconColor) {
        ImageView button = new ImageView(this);
        button.setImageDrawable(tintedDrawable(R.drawable.ic_close,iconColor));
        button.setPadding(dp(5),dp(5),dp(5),dp(5));
        button.setBackground(circle(backgroundColor));
        return button;
    }

    private FrameLayout closeButtonTarget(String description, int backgroundColor, int iconColor) {
        return iconTouchTarget(closeVisual(backgroundColor, iconColor), dp(30), description);
    }

    private FrameLayout iconTouchTarget(View visual, int visualSize, String description) {
        FrameLayout target = new FrameLayout(this);
        target.setContentDescription(description);
        target.setClickable(true);
        target.setFocusable(true);
        target.setMinimumWidth(dp(48));
        target.setMinimumHeight(dp(48));
        visual.setClickable(false);
        visual.setFocusable(false);
        FrameLayout.LayoutParams visualParams = new FrameLayout.LayoutParams(visualSize, visualSize);
        visualParams.gravity = Gravity.CENTER;
        target.addView(visual, visualParams);
        return target;
    }

    private Button actionButton(String value, int backgroundColor, int textColor) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(textColor);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        styleAppButton(button, dp(52));
        button.setBackground(pill(backgroundColor, 0));
        PlannerUi.feedback(button);
        return button;
    }

    private void styleAppButton(Button button, int minHeight) {
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinHeight(minHeight);
        button.setMinimumHeight(minHeight);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(16), dp(2), dp(16), dp(3));
        button.setElevation(0);
        button.setStateListAnimator(null);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Buttons may have different font sizes or line counts on a narrow phone.
        row.setBaselineAligned(false);
        return row;
    }

    private GridLayout.LayoutParams cellParams() {
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(0, 0, 0, 0);
        return params;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private GradientDrawable pill(int color, int strokeColor) {
        return roundRect(color, strokeColor, dp(100));
    }

    private GradientDrawable border(int strokeColor, int color, int radius) {
        return roundRect(color == 0 ? Color.WHITE : color, strokeColor, radius);
    }

    private GradientDrawable roundRect(int color, int strokeColor, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (strokeColor != 0) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private GradientDrawable dashedRoundRect(int color, int strokeColor, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), strokeColor, dp(4), dp(4));
        return drawable;
    }

    private GradientDrawable sidePanelBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color(R.color.surface_primary));
        float radius = dp(24);
        drawable.setCornerRadii(new float[]{radius, radius, 0, 0, 0, 0, radius, radius});
        drawable.setStroke(dp(1), color(R.color.outline));
        return drawable;
    }

    private Drawable tintedDrawable(int drawableRes, int tintColor) {
        Drawable drawable = getDrawable(drawableRes).mutate();
        drawable.setTint(tintColor);
        return drawable;
    }

    private void styleCenteredDialog(Dialog dialog, float widthFraction, int maxWidthDp) {
        styleCenteredDialog(dialog, widthFraction, maxWidthDp, 0f);
    }

    private void styleCenteredDialog(Dialog dialog, float widthFraction, int maxWidthDp, float heightFraction) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.CENTER);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.dimAmount = 0.42f;
        window.setAttributes(attributes);
        int width = Math.min((int) (getResources().getDisplayMetrics().widthPixels * widthFraction), dp(maxWidthDp));
        int height = heightFraction > 0f
            ? (int) (getResources().getDisplayMetrics().heightPixels * heightFraction)
            : WindowManager.LayoutParams.WRAP_CONTENT;
        window.setLayout(width, height);
    }

    private int color(int resourceId) {
        return getResources().getColor(resourceId, getTheme());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static class MaxHeightScrollView extends ScrollView {
        private final int maxHeight;

        MaxHeightScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int bound = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED ? maxHeight
                : Math.min(maxHeight, MeasureSpec.getSize(heightMeasureSpec));
            int cappedHeightSpec = MeasureSpec.makeMeasureSpec(bound, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, cappedHeightSpec);
        }
    }

    private static class Assignment {
        String id, groupId;
        long extraReminder;
        String title = "";
        String subject = "";
        String detail = "";
        String period = "1교시";
        long dueMillis;
        boolean complete;
        final List<String> photos = new ArrayList<>();

        Assignment copy() {
            Assignment result = new Assignment();
            result.id=id; result.title=title; result.subject=subject; result.detail=detail; result.period=period;
            result.dueMillis=dueMillis; result.complete=complete; result.extraReminder=extraReminder;
            result.photos.addAll(photos);
            return result;
        }

        JSONObject toJson() {
            JSONObject object = new JSONObject();
            try {
                object.put("id", id);
                object.put("title", title);
                object.put("subject", subject);
                object.put("detail", detail);
                object.put("period", period);
                object.put("dueMillis", dueMillis);
                object.put("complete", complete);
                if (extraReminder > 0) object.put("extraReminder",extraReminder);
                object.put("visibility", "private");
                object.put("cloudId", "");
                object.put("ownerUid", "");
                JSONArray photoArray = new JSONArray();
                for (String photo : photos) {
                    photoArray.put(photo);
                }
                object.put("photos", photoArray);
            } catch (JSONException ignored) {
            }
            return object;
        }

        static Assignment fromJson(JSONObject object) throws JSONException {
            Assignment assignment = new Assignment();
            assignment.id = object.optString("id");
            assignment.title = object.optString("title");
            assignment.subject = object.optString("subject");
            assignment.detail = object.optString("detail");
            assignment.period = object.optString("period", "1교시");
            assignment.dueMillis = object.optLong("dueMillis", System.currentTimeMillis());
            assignment.complete = object.optBoolean("complete", false);
            assignment.extraReminder = object.optLong("extraReminder",0);
            JSONArray photoArray = object.optJSONArray("photos");
            if (photoArray != null) {
                for (int i = 0; i < photoArray.length(); i++) {
                    assignment.photos.add(photoArray.optString(i));
                }
            }
            return assignment;
        }
    }
}
