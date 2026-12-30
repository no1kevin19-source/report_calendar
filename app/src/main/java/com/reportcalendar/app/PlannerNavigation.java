package com.reportcalendar.app;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import com.google.firebase.auth.*;

/** A single set of navigation controls for the planner, group workspace and account. */
final class PlannerNavigation {
    static final int HOME=0, MONTH=1, FORM=2, GROUP=3, REMINDERS=4;
    static final int ACCOUNT=5, SEARCH=6, WEEK_LIST=7, NEW_TASK=8;
    static final String DESTINATION="planner.destination";

    interface Listener { void open(int destination); }
    private final Activity host;
    private final Listener listener;
    final View header;
    final LinearLayout bottomBar;
    final TextView[] tabs = new TextView[5];
    private Button accountButton;
    private FrameLayout viewport;

    PlannerNavigation(Activity host, Listener listener) {
        this.host = host;
        this.listener = listener;
        header = buildHeader();
        bottomBar = row();
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(6), dp(6), dp(6), dp(8));
        bottomBar.setBackgroundColor(Color.WHITE);
        bottomBar.setElevation(dp(5));
        addTab(HOME, "홈", R.drawable.ic_home_outline);
        addTab(MONTH, largeText() ? "달력" : "캘린더", R.drawable.ic_event_outline);
        addTab(FORM, "등록", R.drawable.ic_add_outline);
        addTab(GROUP, "그룹", R.drawable.ic_group_outline);
        addTab(REMINDERS, "알림", R.drawable.ic_notifications_outline);
        updateAccount();
    }

    // Leave the bars mounted when snapshots or account changes rebuild the middle pane.
    void display(View pane, int destination) {
        if (viewport == null) {
            LinearLayout root = new LinearLayout(host);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setFitsSystemWindows(true);
            root.setBackgroundColor(color(R.color.app_background));
            root.addView(header);
            viewport = new FrameLayout(host);
            root.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
            root.addView(bottomBar);
            host.setContentView(root);
        }
        viewport.removeAllViews();
        viewport.addView(pane,new FrameLayout.LayoutParams(-1,-1));
        host.getWindow().setStatusBarColor(color(R.color.app_background));
        host.getWindow().setNavigationBarColor(android.os.Build.VERSION.SDK_INT >= 27 ? Color.WHITE : color(R.color.charcoal));
        updateAccount();
        boolean draft = ReminderScheduler.prefs(host).contains(PersonalCalendar.DRAFT + PersonalCalendar.currentUid());
        select(destination,draft);
    }

    static void openScreen(Activity host, int target) {
        Intent intent;
        if (target == GROUP) {
            intent = new Intent(host,GroupActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        } else if (target == ACCOUNT) {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            intent = new Intent(host,user != null && !user.isAnonymous() ? MyPageActivity.class : AuthActivity.class);
        } else {
            intent = new Intent(host,MainActivity.class).putExtra(DESTINATION,target)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        host.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
        if (!(host instanceof MainActivity) && target != ACCOUNT) host.finish();
    }

    void select(int page, boolean draft) {
        boolean account = page == ACCOUNT;
        accountButton.setSelected(account);
        accountButton.setTextColor(account ? Color.WHITE : color(R.color.planner_accent));
        accountButton.setBackground(roundRect(color(account ? R.color.planner_accent : R.color.lavender_soft),0,dp(28)));
        PlannerUi.feedback(accountButton);
        tabs[FORM].setText(draft ? (host.getResources().getConfiguration().fontScale > 1.3f ? "계속" : "이어쓰기") : "등록");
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
        if (page == GROUP) {
            if (!draft && host.getResources().getConfiguration().fontScale <= 1.15f)
                tabs[FORM].setText("개인 등록");
            tabs[FORM].setContentDescription(draft ? "개인 수행평가 이어쓰기" : "개인 수행평가 등록");
        }
    }

    private View buildHeader() {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(6), dp(8), dp(4));
        ImageView logo = new ImageView(host);
        logo.setImageDrawable(tintedDrawable(R.drawable.ic_event_available_outline, Color.WHITE));
        logo.setBackground(roundRect(color(R.color.planner_accent), 0, dp(11)));
        logo.setPadding(dp(5), dp(5), dp(5), dp(5));
        header.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView title = text(host.getString(R.string.app_name), largeText() ? 12 : 17, color(R.color.text_primary), Typeface.BOLD);
        if (largeText() && host.getResources().getConfiguration().screenWidthDp < 350)
            title.setText(host.getString(R.string.app_name).replace(' ', '\n'));
        title.setPadding(dp(8), 0, dp(4), 0);
        if (host.getResources().getConfiguration().screenWidthDp < 360 || host.getResources().getConfiguration().fontScale > 1.2f)
            header.removeView(logo);
        header.addView(title, flexible());
        accountButton = new Button(host);
        styleAppButton(accountButton, dp(50));
        accountButton.setTypeface(Typeface.DEFAULT_BOLD);
        accountButton.setTextSize(13);
        accountButton.setMinWidth(dp(48));
        accountButton.setMinimumWidth(dp(48));
        accountButton.setPadding(dp(8), 0, dp(8), 0);
        header.addView(accountButton);
        ImageButton menuButton = icon(R.drawable.ic_menu,"메뉴 열기");
        menuButton.setElevation(0);
        menuButton.setOnClickListener(v -> showNavigationMenu());
        header.addView(menuButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return header;
    }

    void updateAccount() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        boolean signedIn = user != null && !user.isAnonymous();
        accountButton.setText(signedIn ? "내 정보" : user != null ? "게스트" : "로그인");
        accountButton.setContentDescription(signedIn ? "마이페이지 열기" : user != null ? "게스트 계정 관리" : "로그인 화면 열기");
        accountButton.setOnClickListener(v -> listener.open(ACCOUNT));
    }

    private void addTab(int index, String label, int icon) {
        TextView tab = text(label, 12, color(R.color.text_secondary), Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setMinimumHeight(dp(54));
        tab.setMaxLines(2);
        if (android.os.Build.VERSION.SDK_INT >= 26) tab.setAutoSizeTextTypeUniformWithConfiguration(10, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tab.setPadding(0, dp(4), 0, dp(4));
        tab.setCompoundDrawablePadding(dp(3));
        tab.setCompoundDrawablesWithIntrinsicBounds(null, tintedDrawable(icon, Color.WHITE), null, null);
        tab.setOnClickListener(v -> listener.open(index));
        tab.setFocusable(true);
        tabs[index] = tab;
        LinearLayout.LayoutParams params = flexible();
        params.setMargins(dp(2), 0, dp(2), 0);
        bottomBar.addView(tab, params);
    }

    private void showNavigationMenu() {
        Dialog dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout panel = new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(28), dp(24), dp(28));
        panel.setBackground(sidePanelBackground());

        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("메뉴", 24, color(R.color.text_primary), Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton close = icon(R.drawable.ic_close,"메뉴 닫기");
        close.setOnClickListener(view -> dialog.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(head);

        TextView mainLabel = eyebrow("주요 화면");
        mainLabel.setPadding(0, dp(28), 0, dp(8));
        panel.addView(mainLabel);
        panel.addView(sideMenuButton(R.drawable.ic_find, "개인 과제 검색", dialog, () -> listener.open(SEARCH)));
        panel.addView(sideMenuButton(R.drawable.ic_week, "이번 주 수행평가", dialog, () -> listener.open(WEEK_LIST)));
        panel.addView(sideMenuButton(R.drawable.ic_calendar, "캘린더 보기", dialog, () -> listener.open(MONTH)));
        panel.addView(sideMenuButton(R.drawable.ic_group_outline, "내 그룹 · 그룹 일정", dialog, () -> listener.open(GROUP)));

        TextView settingLabel = eyebrow("과제 및 계정");
        settingLabel.setPadding(0, dp(24), 0, dp(8));
        panel.addView(settingLabel);
        panel.addView(sideMenuButton(R.drawable.ic_add_outline, "수행평가 등록", dialog, () -> listener.open(NEW_TASK)));
        panel.addView(sideMenuButton(R.drawable.ic_notifications, "알림 설정", dialog, () -> listener.open(REMINDERS)));
        FirebaseUser account = FirebaseAuth.getInstance().getCurrentUser();
        boolean signedIn = account != null && !account.isAnonymous();
        panel.addView(sideMenuButton(R.drawable.ic_person, signedIn ? "마이페이지" : account != null ? "게스트 계정 관리" : "로그인", dialog,
            () -> listener.open(ACCOUNT)));
        panel.addView(sideMenuButton(R.drawable.ic_feedback, "오류 신고 및 피드백", dialog, this::sendFeedback));

        ScrollView menuScroll = new ScrollView(host);
        menuScroll.setFillViewport(true);
        menuScroll.addView(panel);
        dialog.setContentView(menuScroll);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.END);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = Math.min((int) (host.getResources().getDisplayMetrics().widthPixels * 0.86f), dp(360));
            attributes.height = WindowManager.LayoutParams.MATCH_PARENT;
            attributes.dimAmount = 0.42f;
            attributes.windowAnimations = R.style.SidePanelAnimation;
            window.setAttributes(attributes);
        }
        dialog.show();

        if (window != null) {
            window.setLayout(
                Math.min((int) (host.getResources().getDisplayMetrics().widthPixels * 0.86f), dp(360)),
                WindowManager.LayoutParams.MATCH_PARENT
            );
        }
    }

    private static final String SUPPORT_EMAIL = "assssupport@gmail.com";

    static Intent feedbackIntent() {
        String subject = "수행평가 매니저 피드백";
        String body = "어떤 화면에서 문제가 생겼나요?\n\n어떤 문제가 발생했나요?\n\n";
        // Only user-entered information is sent. Never include account or assignment data.
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + SUPPORT_EMAIL
                + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body)))
                .putExtra(Intent.EXTRA_EMAIL, new String[]{SUPPORT_EMAIL})
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, body);
    }

    private void sendFeedback() {
        try {
            host.startActivity(feedbackIntent());
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            new AlertDialog.Builder(host).setTitle("오류 신고 및 피드백")
                .setMessage("메일 앱을 열 수 없어요. 아래 주소로 피드백을 보내 주세요.\n\n" + SUPPORT_EMAIL)
                .setNegativeButton("닫기", null)
                .setPositiveButton("주소 복사", (dialog, which) -> {
                    host.getSystemService(android.content.ClipboardManager.class)
                        .setPrimaryClip(android.content.ClipData.newPlainText("피드백", SUPPORT_EMAIL));
                    Toast.makeText(host, "메일 주소를 복사했어요.", Toast.LENGTH_SHORT).show();
                }).show();
        }
    }

    private Button sideMenuButton(int iconRes, String value, Dialog dialog, Runnable action) {
        Button button = new Button(host);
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
            header.post(action);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dp(8);
        button.setLayoutParams(params);
        return button;
    }

    private ImageButton icon(int id, String desc) {
        ImageButton button = new ImageButton(host);
        button.setImageDrawable(tintedDrawable(id,color(R.color.text_primary)));
        button.setContentDescription(desc);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setBackground(roundRect(Color.TRANSPARENT,0,dp(24)));
        PlannerUi.feedback(button);
        return button;
    }

    private int dp(int value) { return Math.round(value * host.getResources().getDisplayMetrics().density); }
    private int color(int id) { return host.getColor(id); }
    private boolean largeText() { return host.getResources().getConfiguration().fontScale > 1.35f; }
    private LinearLayout.LayoutParams flexible() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }
    private TextView eyebrow(String value) {
        TextView view = text(value, 12, color(R.color.text_secondary), Typeface.BOLD);
        view.setPadding(0, 0, 0, dp(6));
        return view;
    }
    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(host);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, style);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(dp(2), 1f);
        return view;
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
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Buttons may have different font sizes or line counts on a narrow phone.
        row.setBaselineAligned(false);
        return row;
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
    private GradientDrawable sidePanelBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color(R.color.surface_primary));
        float radius = dp(24);
        drawable.setCornerRadii(new float[]{radius, radius, 0, 0, 0, 0, radius, radius});
        drawable.setStroke(dp(1), color(R.color.outline));
        return drawable;
    }

    private Drawable tintedDrawable(int drawableRes, int tintColor) {
        Drawable drawable = host.getDrawable(drawableRes).mutate();
        drawable.setTint(tintColor);
        return drawable;
    }
}
