package com.reportcalendar.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Typeface;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.Patterns;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.credentials.*;
import androidx.credentials.exceptions.*;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.*;
import java.util.ArrayList;

/** Screen only: process-owned AuthController survives rotation, back navigation and onStop. */
public class AuthActivity extends Activity {
    protected boolean isMyPage() { return false; }
    private AuthController flow;
    private LinearLayout content, accountSection;
    private PlannerNavigation navigation;
    private ScrollView accountScroll;
    private EditText email, password, confirm;
    private TextView status;
    private boolean registering, resumed, navigating;
    private boolean openingGuest;
    private boolean renderedGuest, existingLogin;
    private String guestUid;
    private long renderedResult = -1, googleRequest;
    private CancellationSignal picker;
    private AlertDialog dialog;
    private boolean profileEditing;
    private String profileNameDraft = "", profilePhotoDraft = "", profileUid = "", photoPickerUid = "";
    private EditText profileName;
    private ImageView profilePreview;
    private static final int AVATAR_REQUEST = 4902;
    private final ArrayList<View> controls = new ArrayList<>();
    private final AuthController.Observer observer = this::syncUi;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        flow = AuthController.get(this);
        if (isMyPage()) {
            navigation = new PlannerNavigation(this, this::navigate);
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::accountBack);
            }
        }
        openingGuest = saved != null ? saved.getBoolean("openingGuest") :
            getIntent().getBooleanExtra("startGuest", false) ||
            (flow.state.busy && "guest".equals(flow.state.kind));
        boolean startGuest = openingGuest && !flow.state.busy && flow.auth.getCurrentUser() == null;
        if (startGuest) openingGuest = false;
        registering = saved != null && saved.getBoolean("registering");
        existingLogin = saved != null && saved.getBoolean("existingLogin");
        if (flow.state.busy && "upgrade-email".equals(flow.state.kind)) registering = true;
        if (flow.state.busy && "register".equals(flow.state.kind)) registering = true;
        if (flow.state.accountCreated && "register".equals(flow.state.kind)) registering = false;
        if (saved != null) renderedResult = saved.getLong("renderedResult", -1);
        if (saved != null) {
            profileEditing = saved.getBoolean("profileEditing");
            profileNameDraft = saved.getString("profileName", "");
            profilePhotoDraft = saved.getString("profilePhoto", "");
            profileUid = saved.getString("profileUid", "");
            photoPickerUid = saved.getString("photoPickerUid", "");
        }
        render();
        if (startGuest || (saved != null && saved.getBoolean("guestPrompt"))) beginGuest();
        if (email != null) email.setText(saved != null ? saved.getString("email", flow.state.email) : flow.state.email);
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        flow.observe(observer);
        flow.foreground();
    }
    @Override protected void onPause() {
        resumed = false;
        flow.remove(observer);
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("registering", registering);
        out.putBoolean("existingLogin", existingLogin);
        out.putBoolean("openingGuest", openingGuest);
        out.putBoolean("guestPrompt", guestPrompt);
        out.putLong("renderedResult", renderedResult);
        if (email != null) out.putString("email", email.getText().toString());
        rememberProfileDraft();
        out.putBoolean("profileEditing", profileEditing);
        out.putString("profileName", profileNameDraft);
        out.putString("profilePhoto", profilePhotoDraft);
        out.putString("profileUid", profileUid);
        out.putString("photoPickerUid", photoPickerUid);
        // No password, Google token or reauthentication credential is serialized.
    }
    private void syncUi() {
        if (!resumed || isDestroyed() || isFinishing() || navigating) return;
        FirebaseUser user = flow.auth.getCurrentUser();
        // Email verification gates profile writes, not access to My Page.
        boolean signedIn = user != null && !user.isAnonymous();
        if (openingGuest && !flow.state.busy) {
            openingGuest = false;
            if (user != null && user.isAnonymous()) {
                openGuestGroups(true);
                return;
            }
        }
        if (!flow.state.busy && isMyPage() != signedIn) {
            navigating = true;
            startActivity(new Intent(this, signedIn ? MyPageActivity.class : AuthActivity.class));
            finish();
            return;
        }
        if (!flow.state.busy && renderedResult != flow.state.id) {
            renderedResult = flow.state.id;
            if ("profile-edit".equals(flow.state.kind) && flow.state.profileSaved) profileEditing = false;
            if (isMyPage() || renderedGuest != (user != null && user.isAnonymous())) render();
            else if (!renderedGuest && "register".equals(flow.state.kind) && flow.state.accountCreated) {
                registering = false; render();
                email.setText(flow.state.email);
            }
        }
        for (View control : controls) control.setEnabled(!flow.state.busy);
        String notice = flow.pendingDeletionUid().isEmpty() ? "" : "\n계정 삭제가 끝났는지 확인해 주세요.";
        status.setText(flow.state.message + notice);
        status.setVisibility(status.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }
    @Override public void onBackPressed() {
        if (isMyPage()) accountBack(); else super.onBackPressed();
    }

    private void accountBack() {
        if (profileEditing) confirmDiscard(this::closeEditor);
        else finish();
    }

    private void closeEditor() {
        profileEditing = false;
        render();
        syncUi();
    }

    private void navigate(int target) {
        if (target == PlannerNavigation.ACCOUNT) {
            if (profileEditing) accountBack();
            else if (accountScroll != null) accountScroll.smoothScrollTo(0,0);
            return;
        }
        confirmDiscard(() -> PlannerNavigation.openScreen(this,target));
    }

    private void confirmDiscard(Runnable next) {
        if (!profileEditing) { next.run(); return; }
        if (flow.state.busy) return;
        rememberProfileDraft();
        FirebaseUser user = flow.auth.getCurrentUser();
        if (user == null || !profileUid.equals(user.getUid())) return;
        String savedName = user.getDisplayName() == null ? "" : user.getDisplayName();
        if (savedName.equals(profileNameDraft) && ProfilePhotos.get(this,profileUid).equals(profilePhotoDraft)) {
            next.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("프로필 변경을 취소할까요?")
            .setMessage("저장하지 않은 이름과 사진은 사라져요.")
            .setPositiveButton("나가기", (d,w) -> next.run()).setNegativeButton("계속 편집",null).show();
    }

    private void render() {
        rememberProfileDraft();
        controls.clear();
        email = password = confirm = null;
        profileName = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(!isMyPage());
        int surface = isMyPage() ? getColor(R.color.app_background) : Color.WHITE;
        scroll.setBackgroundColor(surface);
        getWindow().setStatusBarColor(surface);
        getWindow().setNavigationBarColor(Color.WHITE);
        int systemFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (android.os.Build.VERSION.SDK_INT >= 26) systemFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else getWindow().setNavigationBarColor(getColor(R.color.charcoal));
        getWindow().getDecorView().setSystemUiVisibility(systemFlags);
        LinearLayout canvas = new LinearLayout(this);
        canvas.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(isMyPage() ? 16 : 24);
        content.setPadding(inset, dp(12), inset, dp(28));
        int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(560));
        canvas.addView(content, new LinearLayout.LayoutParams(width, -2));
        scroll.addView(canvas);
        if (!isMyPage()) {
            scroll.setOnApplyWindowInsetsListener((v, insets) -> {
                ViewGroup.LayoutParams layout = content.getLayoutParams();
                layout.width = Math.min(dp(560), getResources().getDisplayMetrics().widthPixels
                    - insets.getSystemWindowInsetLeft() - insets.getSystemWindowInsetRight());
                content.setLayoutParams(layout);
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                return insets;
            });
            LinearLayout toolbar = new LinearLayout(this);
            toolbar.setGravity(Gravity.CENTER_VERTICAL);
            ImageButton back = new ImageButton(this);
            back.setImageResource(R.drawable.ic_chevron_left);
            back.setBackground(shape(Color.WHITE, 24, 0));
            back.setContentDescription("캘린더로 돌아가기");
            back.setOnClickListener(v -> finish());
            toolbar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView appTitle = new TextView(this);
            appTitle.setText(R.string.app_name); appTitle.setTextSize(14);
            appTitle.setTextColor(getColor(R.color.account_muted));
            toolbar.addView(appTitle);
            content.addView(toolbar);
        }
        FirebaseUser user = flow.auth.getCurrentUser();
        renderedGuest = user != null && user.isAnonymous();
        guestUid = renderedGuest ? user.getUid() : null;
        if (isMyPage() && user != null && !user.isAnonymous()) {
            if (!user.getUid().equals(profileUid)) { profileEditing = false; profileUid = user.getUid(); }
            accountScroll = scroll;
            navigation.display(scroll,PlannerNavigation.ACCOUNT);
            LinearLayout title = new LinearLayout(this);
            title.setGravity(Gravity.CENTER_VERTICAL);
            title.setPadding(0,0,0,dp(12));
            ImageButton back = new ImageButton(this);
            back.setImageResource(R.drawable.ic_chevron_left);
            back.setColorFilter(getColor(R.color.text_primary));
            back.setBackground(shape(Color.WHITE,24,0));
            back.setContentDescription("뒤로");
            back.setOnClickListener(v -> accountBack());
            PlannerUi.feedback(back);
            title.addView(back,dp(48),dp(48));
            TextView heading = new TextView(this);
            heading.setText(profileEditing ? "프로필 편집" : "마이페이지");
            heading.setPadding(dp(12),0,0,0);
            heading.setTextSize(22);
            heading.setTextColor(getColor(R.color.text_primary));
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            title.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
            content.addView(title);
            if (profileEditing) {
                status = notice();
                buildProfileEditor(user);
                return;
            }
            profileCard(user);
            status = notice();
            accountGroup("계정 보안");
            if (!user.isEmailVerified()) {
                menuRow("인증 메일 다시 보내기", "메일함에서 인증 링크를 확인해 주세요", R.drawable.ic_notifications, flow::sendVerification, false);
            }
            menuRow("인증 완료 확인", user.isEmailVerified() ? "이메일 인증 상태 다시 확인" : "메일에서 인증한 뒤 눌러 주세요", R.drawable.ic_person, flow::checkVerification, false);
            if (hasProvider(user, "password")) menuRow("비밀번호 재설정", "이메일로 재설정 링크 받기", R.drawable.ic_assignment, () -> flow.resetPassword(user.getEmail()), false);
            else label("Google 계정의 비밀번호는 Google 계정 설정에서 변경할 수 있어요.", 14);
            accountGroup("계정 관리");
            menuRow("로그아웃", "다시 로그인하면 내 일정을 볼 수 있어요", R.drawable.ic_sign_out, () -> {
                dialog = new AlertDialog.Builder(this).setMessage("로그아웃할까요? 이 휴대폰에서 같은 계정으로 다시 로그인하면 개인 일정을 볼 수 있어요. 그룹 일정은 삭제되지 않아요.")
                    .setNegativeButton("취소", null).setPositiveButton("로그아웃", (d, w) -> flow.signOut()).show();
            }, false);
            menuRow("계정 삭제", "본인 확인 후 계정을 삭제해요", R.drawable.ic_delete_account, () -> confirmAccountDeletion(user), true);
            if (!flow.pendingDeletionUid().isEmpty()) button("계정 삭제 상태 확인", false, flow::reconcileDeletion);
        } else {
            if (renderedGuest && !registering && !existingLogin) {
                heading("게스트", "로그아웃하거나 앱을 삭제하면 게스트 계정을 복구할 수 없어요.");
                button("내 그룹 보기", false, () -> openGuestGroups(false));
                label("회원으로 전환", 18).setTypeface(null, Typeface.BOLD);
                label("새 계정을 연결하면 이 휴대폰의 개인 일정과 그룹 참여 기록을 유지할 수 있어요. 개인 일정은 다른 기기로 옮겨지지 않아요.", 14)
                    .setTextColor(getColor(R.color.account_muted));
                status = notice();
                button("이메일로 회원 전환", true, () -> { registering = true; render(); syncUi(); });
                button("Google로 회원 전환", false, () -> signInGoogle(false));
                textAction("기존 계정으로 로그인", () -> { existingLogin = true; render(); syncUi(); });
                textAction("게스트 로그아웃", () -> confirmGuestSwitch(flow::signOut, "로그아웃"));
                setContentView(scroll);
                return;
            } else if (renderedGuest) {
                heading(registering ? "이메일로 회원 전환" : "기존 계정으로 로그인",
                    registering ? "가입한 적 없는 이메일을 입력해 주세요. 지금 쓰는 일정과 그룹이 유지돼요."
                        : "기존 계정에 로그인하면 게스트 일정과 그룹 참여 기록은 이전되지 않아요.");
            } else {
                heading(registering ? "계정 만들기" : "로그인", registering ? "내 일정 관리를 시작해 보세요." : "초대 코드가 있다면 가입 없이 참여할 수 있어요.");
                if (!registering) {
                    button("회원가입 없이 시작하기", false, this::beginGuest);
                    label("게스트는 로그아웃하거나 앱을 삭제하면 계정을 복구할 수 없어요.", 14)
                        .setTextColor(getColor(R.color.account_muted));
                }
            }
            email = field("이메일", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            password = field("비밀번호", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            if (registering) confirm = field("비밀번호 확인", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            if (registering) password.setHint("6자 이상");
            addPasswordToggle();
            EditText last = registering ? confirm : password;
            last.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            last.setOnEditorActionListener((v, action, event) -> {
                if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
                submitEmail();
                return true;
            });
            status = notice();
            button(registering ? (renderedGuest ? "회원 전환하기" : "회원가입") : "이메일로 로그인", true, this::submitEmail);
            if (!registering) {
                TextView separator=label("또는",14); separator.setGravity(Gravity.CENTER); separator.setTextColor(getColor(R.color.account_muted));
                button("Google 계정으로 로그인", false, () -> confirmGuestSwitch(() -> signInGoogle(false), "계속하기"));
            }
            if (renderedGuest) textAction("게스트 관리로 돌아가기", () -> {
                existingLogin = registering = false; render(); syncUi();
            });
            else textAction(registering ? "이미 계정이 있어요 · 로그인" : "이메일로 회원가입", () -> {
                String address = email.getText().toString();
                registering = !registering; render(); email.setText(address); syncUi();
            });
            if (!registering) textAction("비밀번호 재설정", () -> {
                if (validEmail()) flow.resetPassword(email.getText().toString().trim());
            });
            if (!flow.pendingDeletionUid().isEmpty()) button("계정 삭제 상태 확인", false, flow::reconcileDeletion);
        }
        if (!isMyPage()) setContentView(scroll);
    }

    private void profileCard(FirebaseUser user) {
        LinearLayout hero = new LinearLayout(this);
        hero.setPadding(dp(18),dp(18),dp(18),dp(18));
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(shape(getColor(R.color.planner_subtle),24,0));
        LinearLayout identity = new LinearLayout(this);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar = avatarView();
        ProfilePhotos.show(this,avatar,ProfilePhotos.get(this,user.getUid()));
        identity.addView(avatar,dp(60),dp(60));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(14),0,0,0);
        TextView name = new TextView(this);
        String displayName = user.getDisplayName();
        name.setText(displayName == null || displayName.trim().isEmpty() ? "이름 미설정" : displayName);
        name.setTextColor(getColor(R.color.text_primary));
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextSize(19);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        TextView badge = new TextView(this);
        badge.setText(user.isEmailVerified() ? "이메일 인증 완료" : "이메일 인증 대기");
        badge.setTextSize(12);
        badge.setTextColor(getColor(user.isEmailVerified() ? R.color.planner_done : R.color.planner_accent));
        badge.setPadding(dp(10),dp(5),dp(10),dp(5));
        badge.setBackground(shape(Color.WHITE,16,0));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2,-2);
        params.topMargin=dp(6);
        info.addView(badge,params);
        identity.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        hero.addView(identity);
        TextView address = new TextView(this);
        address.setText(user.getEmail());
        address.setTextColor(getColor(R.color.text_primary));
        address.setTextSize(14);
        address.setPadding(0,dp(12),0,dp(14));
        hero.addView(address);
        Button edit = new Button(this);
        edit.setText("프로필 편집");
        edit.setMinHeight(dp(48));
        edit.setTextSize(15);
        edit.setTextColor(getColor(R.color.planner_accent));
        edit.setTypeface(Typeface.DEFAULT_BOLD);
        edit.setStateListAnimator(null);
        edit.setBackground(shape(Color.WHITE,16,0));
        PlannerUi.feedback(edit);
        edit.setOnClickListener(v -> {
            profileNameDraft = displayName == null ? "" : displayName;
            profilePhotoDraft = ProfilePhotos.get(this, user.getUid());
            profileEditing = true;
            render(); syncUi();
        });
        controls.add(edit);
        hero.addView(edit);
        content.addView(hero);
    }

    private void accountGroup(String title) {
        TextView section = label(title,16);
        section.setTypeface(Typeface.DEFAULT_BOLD);
        section.setPadding(dp(2),dp(20),0,dp(10));
        accountSection = new LinearLayout(this);
        accountSection.setOrientation(LinearLayout.VERTICAL);
        accountSection.setPadding(dp(12),dp(4),dp(12),dp(4));
        accountSection.setBackground(shape(Color.WHITE,22,0));
        content.addView(accountSection);
    }

    private void rememberProfileDraft() {
        if (profileEditing && profileName != null) profileNameDraft = profileName.getText().toString();
    }
    private void addPasswordToggle() {
        CheckBox toggle = new CheckBox(this);
        toggle.setText("비밀번호 표시");
        toggle.setTextColor(getColor(R.color.text_secondary));
        toggle.setTextSize(14);
        toggle.setMinHeight(dp(48));
        toggle.setSaveEnabled(false);
        toggle.setOnCheckedChangeListener((v, checked) -> {
            for (EditText input : new EditText[]{password,confirm}) {
                if (input == null) continue;
                int cursor = input.getSelectionStart();
                input.setTransformationMethod(checked ? null : android.text.method.PasswordTransformationMethod.getInstance());
                input.setSelection(Math.max(0,cursor));
            }
        });
        content.addView(toggle);
        controls.add(toggle);
    }
    private void textAction(String name, Runnable action) {
        TextView link = label(name,14);
        link.setMinHeight(dp(48));
        link.setGravity(Gravity.CENTER);
        link.setTextColor(getColor(R.color.planner_accent));
        link.setBackground(shape(Color.WHITE,14,0));
        link.setFocusable(true);
        link.setOnClickListener(v -> action.run());
        PlannerUi.feedback(link);
        controls.add(link);
    }
    private void buildProfileEditor(FirebaseUser user) {
        profilePreview = avatarView();
        ProfilePhotos.show(this,profilePreview,profilePhotoDraft);
        LinearLayout.LayoutParams photoParams=new LinearLayout.LayoutParams(dp(80),dp(80)); photoParams.gravity=Gravity.CENTER_HORIZONTAL;
        content.addView(profilePreview,photoParams);
        profileName = field("이름",InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        profileName.setText(profileNameDraft);
        profileName.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        button("프로필 사진 선택",false,() -> {
            rememberProfileDraft(); photoPickerUid=user.getUid();
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
            pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {startActivityForResult(pick,AVATAR_REQUEST);} catch (android.content.ActivityNotFoundException e) {status.setText("사진 선택 앱을 찾을 수 없어요.");}
        });
        button("기본 사진으로 변경",false,() -> {profilePhotoDraft=""; ProfilePhotos.show(this,profilePreview,"");});
        label("사진은 이 휴대폰에서만 보여요. 바꾼 내용을 적용하려면 ‘프로필 저장’을 눌러 주세요.",14).setTextColor(getColor(R.color.account_muted));
        button("프로필 저장",true,() -> {
            rememberProfileDraft();
            if (profileNameDraft.trim().isEmpty()) {profileName.setError("이름을 입력해 주세요"); return;}
            flow.updateProfile(profileNameDraft,profilePhotoDraft,profileUid);
        });
        button("편집 취소",false,this::closeEditor);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request != AVATAR_REQUEST || result != RESULT_OK || data == null || data.getData() == null) return;
        FirebaseUser user=flow.auth.getCurrentUser();
        if(user == null || !user.getUid().equals(photoPickerUid) || !profileEditing) return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())) {status.setText("기기에서 사진을 선택해 주세요."); return;}
        try {
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            profilePhotoDraft=uri.toString();
            ProfilePhotos.show(this,profilePreview,profilePhotoDraft);
        } catch (SecurityException e) {status.setText("이 사진은 저장할 수 없어요. 다른 사진을 선택해 주세요.");}
    }
    private boolean validEmail() {
        if (!Patterns.EMAIL_ADDRESS.matcher(email.getText().toString().trim()).matches()) {
            email.setError("올바른 이메일 주소를 입력해주세요."); email.requestFocus(); return false;
        }
        return true;
    }
    private void submitEmail() {
        if (flow.state.busy || !validEmail()) return;
        String address = email.getText().toString().trim();
        String secret = password.getText().toString();
        if (secret.isEmpty() || (registering && secret.length() < 6)) {
            password.setError(registering ? "비밀번호를 6자 이상 입력해주세요." : "비밀번호를 입력해주세요."); return;
        }
        if (registering && !secret.equals(confirm.getText().toString())) {
            confirm.setError("비밀번호가 일치하지 않아요."); return;
        }
        password.setText("");
        if (confirm != null) confirm.setText("");
        if (registering && renderedGuest) flow.upgradeEmail(guestUid, address, secret);
        else if (registering) flow.register(address, secret);
        else confirmGuestSwitch(() -> flow.signIn(address, secret), "로그인");
    }
    private boolean guestPrompt;
    private void beginGuest() {
        confirmLocalSwitch("게스트로 계속하기", () -> { openingGuest = true; flow.signInGuest(); });
    }
    private void confirmLocalSwitch(String title, Runnable action) {
        android.content.SharedPreferences p = ReminderScheduler.prefs(this);
        PersonalCalendar.Read local = PersonalCalendar.read(p,"");
        boolean draft = p.contains(PersonalCalendar.DRAFT);
        if (local.valid.isEmpty() && !draft && !local.damaged) { action.run(); return; }
        guestPrompt = title.startsWith("게스트");
        dialog = new AlertDialog.Builder(this).setTitle("로그인 전 일정 확인")
            .setMessage("이 휴대폰에 로그인 전에 적은 과제가 " + local.valid.size() + "개 있어요."
                + (draft ? " 작성 중인 초안도 기기에 보관했어요." : "")
                + (local.damaged ? " 읽지 못한 일정이 있어 먼저 복구해 주세요." : "")
                + "\n계정을 바꾸면 달력과 알림도 바뀌어요. 기존 과제의 알림은 멈추며, 홈에서 내 과제만 골라 가져올 수 있어요.")
            .setNegativeButton("기존 일정 확인하기", (d,w) -> {
                startActivity(new Intent(this,MainActivity.class).putExtra("reviewLocal",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            })
            .setPositiveButton(title, (d,w) -> action.run()).setOnDismissListener(d -> guestPrompt = false).show();
    }
    private void openGuestGroups(boolean join) {
        navigating = true;
        startActivity(new Intent(this, GroupActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("openJoin", join));
        finish();
    }
    private void confirmGuestSwitch(Runnable action, String title) {
        if (!GroupStore.guest()) { confirmLocalSwitch(title, action); return; }
        dialog = new AlertDialog.Builder(this).setTitle(title + " 전에 확인해 주세요")
            .setMessage("게스트 계정과 개인 일정은 다시 열 수 없고 그룹에도 다시 참여해야 해요. 유지하려면 취소하고 ‘회원으로 전환’을 선택하세요.")
            .setNegativeButton("취소", null).setPositiveButton(title, (d,w) -> action.run()).show();
    }
    private boolean hasProvider(FirebaseUser user, String name) {
        for (UserInfo provider : user.getProviderData()) if (name.equals(provider.getProviderId())) return true;
        return false;
    }
    private void confirmAccountDeletion(FirebaseUser user) {
        if (flow.state.busy) return;
        AlertDialog loading = new AlertDialog.Builder(this).setMessage("삭제할 그룹을 확인하고 있어요.")
            .setNegativeButton("취소", null).show();
        dialog = loading;
        AccountCleanup.preview(user.getUid()).addOnCompleteListener(result -> {
            if (isFinishing() || isDestroyed() || !loading.isShowing()) return;
            loading.dismiss();
            if (!resumed) return;
            if (!result.isSuccessful() || !user.getUid().equals(GroupStore.uid())) {
                Toast.makeText(this,"그룹을 확인하지 못해 삭제를 시작하지 않았어요. 연결 후 다시 시도해 주세요.",Toast.LENGTH_LONG).show();
                return;
            }
            showDeletionWarning(user, result.getResult());
        });
    }
    private void showDeletionWarning(FirebaseUser user, java.util.Map<String,String> owned) {
        StringBuilder warning = new StringBuilder("내가 그룹장인 그룹 ").append(owned.size())
            .append("개와 그 안의 일정이 모든 멤버에게서 사라져요. 되돌릴 수 없어요.");
        for (String name : owned.values()) warning.append("\n• ").append(name);
        warning.append("\n\n다른 그룹에서는 탈퇴하고 프로필과 계정을 삭제해요. 이 계정의 개인 일정은 휴대폰에 남지만 다시 열 수 없어요. 도중에 중단해도 이미 삭제된 데이터는 복구할 수 없어요.");
        dialog = new AlertDialog.Builder(this).setTitle("계정을 삭제할까요?")
            .setMessage(warning.toString())
            .setNegativeButton("취소", null).setPositiveButton("본인 인증 후 삭제", (d, w) -> {
                flow.confirmGroups(user.getUid(), owned);
                if (hasProvider(user, "password") && hasProvider(user, "google.com")) {
                    dialog = new AlertDialog.Builder(this).setTitle("본인 확인 방법")
                        .setItems(new String[]{"비밀번호 확인", "Google 계정 확인"}, (choice, index) -> {
                            if (index == 0) askPassword(); else signInGoogle(true);
                        }).setNegativeButton("취소", null).show();
                } else if (hasProvider(user, "password")) askPassword();
                else if (hasProvider(user, "google.com")) signInGoogle(true);
                else status.setText("이 계정의 본인 확인 방법은 지원되지 않아요. 삭제를 시작하지 않았어요.");
            }).show();
    }
    private void askPassword() {
        EditText secret = new EditText(this);
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setSaveEnabled(false);
        secret.setHint("현재 비밀번호"); secret.setContentDescription("계정 삭제 확인용 현재 비밀번호");
        secret.setPadding(dp(24), dp(16), dp(24), dp(16));
        dialog = new AlertDialog.Builder(this).setTitle("비밀번호 확인").setView(secret)
            .setNegativeButton("취소", (d, w) -> secret.setText(""))
            .setPositiveButton("인증하고 삭제", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = secret.getText().toString();
            if (value.isEmpty()) { secret.setError("비밀번호를 입력해주세요."); return; }
            secret.setText(""); dialog.dismiss(); flow.deleteWithPassword(value);
        }));
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    private void signInGoogle(boolean deleting) {
        if (flow.state.busy) return;
        int client = getResources().getIdentifier("default_web_client_id", "string", getPackageName());
        if (client == 0) { status.setText("지금은 Google로 로그인할 수 없어요. 이메일 로그인을 이용해 주세요."); return; }
        googleRequest = flow.beginGoogle(deleting, !deleting && renderedGuest && !existingLogin ? guestUid : null);
        if (googleRequest == 0) return;
        picker = new CancellationSignal();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
            .addCredentialOption(new GetSignInWithGoogleOption.Builder(getString(client)).build()).build();
        try {
            CredentialManager.create(getApplicationContext()).getCredentialAsync(this, request, picker,
                flow.executor(), new GoogleReply(flow, googleRequest));
        } catch (RuntimeException error) { flow.googleFailure(googleRequest, false); }
    }
    /** Never captures an Activity; late picker results are rejected by request ID and phase. */
    private static final class GoogleReply implements CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
        private final AuthController flow;
        private final long id;
        GoogleReply(AuthController flow, long id) { this.flow = flow; this.id = id; }
        public void onResult(GetCredentialResponse response) {
            try {
                Credential credential = response.getCredential();
                if (!(credential instanceof CustomCredential)
                    || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType()))
                    throw new IllegalArgumentException("Unsupported credential");
                flow.googleCredential(id, GoogleAuthProvider.getCredential(
                    GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken(), null));
            } catch (Exception error) { flow.googleFailure(id, false); }
        }
        public void onError(GetCredentialException error) {
            flow.googleFailure(id, error instanceof GetCredentialCancellationException);
        }
    }
    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color); drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }
    private void heading(String title, String subtitle) {
        TextView heading = label(title, 28); heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(12), 0, dp(4));
        TextView caption = label(subtitle, 15);
        caption.setTextColor(getColor(R.color.account_muted));
        caption.setPadding(0, dp(4), 0, dp(12));
    }
    private TextView notice() {
        TextView view = label("", 14);
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.setPadding(dp(14), dp(12), dp(14), dp(12));
        view.setBackground(shape(getColor(R.color.account_soft), 14, 0));
        LinearLayout.LayoutParams noticeParams = new LinearLayout.LayoutParams(-1, -2);
        noticeParams.topMargin = dp(16); noticeParams.bottomMargin = dp(8);
        view.setLayoutParams(noticeParams);
        view.setVisibility(View.GONE);
        // Direct validation and picker errors also reveal the notice, without a controller event.
        view.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                view.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
            }
            public void afterTextChanged(android.text.Editable e) { }
        });
        return view;
    }
    private ImageView avatarView() {
        ImageView avatar = new ImageView(this);
        avatar.setContentDescription("프로필 사진");
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(shape(Color.WHITE, 100, 0));
        avatar.setClipToOutline(true);
        return avatar;
    }
    private void menuRow(String title, String subtitle, int icon, Runnable action, boolean danger) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(72));
        row.setPadding(dp(4), dp(12), dp(4), dp(12));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(getColor(R.color.account_soft)), shape(Color.WHITE, 12, 0), null));
        ImageView symbol = new ImageView(this); symbol.setImageResource(icon);
        symbol.setColorFilter(getColor(danger ? R.color.danger : R.color.account_accent));
        symbol.setBackground(shape(getColor(danger ? R.color.danger_soft : R.color.lavender_soft),14,0));
        symbol.setPadding(dp(8),dp(8),dp(8),dp(8));
        row.addView(symbol, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout words = new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this); name.setText(title); name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(getColor(danger ? R.color.danger : R.color.text_primary));
        TextView description = new TextView(this); description.setText(subtitle); description.setTextSize(13);
        description.setTextColor(getColor(R.color.account_muted)); description.setPadding(0,dp(4),0,0);
        words.addView(name); words.addView(description);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1); params.leftMargin = dp(12);
        row.addView(words, params);
        ImageView arrow = new ImageView(this); arrow.setImageResource(R.drawable.ic_chevron_right);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(20),dp(20)));
        row.setFocusable(true); row.setContentDescription(title + ", " + subtitle);
        symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setOnClickListener(v -> action.run());
        controls.add(row);
        if (accountSection.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(getColor(R.color.outline));
            LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1,dp(1));
            space.leftMargin = dp(52);
            accountSection.addView(divider,space);
        }
        accountSection.addView(row);
    }
    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.text_primary));
        view.setPadding(0, dp(12), 0, dp(12));
        content.addView(view);
        return view;
    }

    private EditText field(String name, int type) {
        TextView label = label(name, 16);
        EditText view = new EditText(this);
        view.setId(View.generateViewId());
        label.setLabelFor(view.getId());
        view.setContentDescription(name);
        view.setInputType(type);
        view.setSingleLine(true);
        view.setTextSize(16);
        view.setMinHeight(dp(56));
        view.setSaveEnabled(false);
        view.setTextColor(getColor(R.color.text_primary));
        view.setPadding(dp(16),dp(14),dp(16),dp(14));
        PlannerUi.field(view, R.color.surface_soft);
        content.addView(view, new LinearLayout.LayoutParams(-1, -2));
        controls.add(view);
        return view;
    }

    private void button(String title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setMinHeight(dp(52));
        button.setPadding(dp(16), dp(12), dp(16), dp(12));
        button.setTextColor(getColor(primary ? R.color.surface_primary : R.color.text_primary));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(getColor(primary ? R.color.account_blue : R.color.surface_primary));
        shape.setCornerRadius(dp(14));
        if (!primary) shape.setStroke(dp(1),getColor(R.color.outline));
        button.setStateListAnimator(null);
        button.setBackground(shape);
        PlannerUi.feedback(button);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        content.addView(button, params);
        controls.add(button);
        button.setOnClickListener(v -> action.run());
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }


    @Override protected void onDestroy() {
        flow.remove(observer);
        if (dialog != null) dialog.dismiss();
        if (picker != null && flow.isPicker(googleRequest)) {
            flow.cancelPicker(googleRequest); picker.cancel();
        }
        super.onDestroy();
    }
}
