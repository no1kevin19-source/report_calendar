package com.reportcalendar.app;

import android.content.SharedPreferences;
import android.os.Bundle;

import android.content.Context;
import android.os.Build;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.*;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Disposable emulator + localhost services only. No real users, schedules or production writes. */
@RunWith(AndroidJUnit4.class)
public class GroupUiTest {
    static boolean configured;
    Context context; FirebaseAuth auth; String group, owner;
    @Before public void setup() throws Exception {
        assertTrue(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk"));
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        if (!"com.reportcalendar.groupqa".equals(context.getPackageName()))
            assertEquals(1,android.provider.Settings.Global.getInt(context.getContentResolver(),"airplane_mode_on",0));
        if (!configured) {
            // Reuse the demo app initialized by FirebaseInitProvider; replacing it creates two heartbeat stores.
            if ("com.reportcalendar.groupqa".equals(context.getPackageName())) {
                assertEquals("demo-report-calendar", FirebaseApp.getInstance().getOptions().getProjectId());
            } else {
                for (FirebaseApp app : FirebaseApp.getApps(context)) app.delete();
                FirebaseApp.initializeApp(context,new FirebaseOptions.Builder().setProjectId("demo-report-calendar")
                    .setApplicationId("1:123456:android:qa").setApiKey("emulator-key").build());
            }
            FirebaseAuth.getInstance().useEmulator("127.0.0.1",9099);
            FirebaseFirestore.getInstance().useEmulator("127.0.0.1",8085);
            configured=true;
        }
        auth=FirebaseAuth.getInstance(); auth.signOut();
        Tasks.await(auth.createUserWithEmailAndPassword("group-"+System.nanoTime()+"@example.test","qa-only-password"),20,TimeUnit.SECONDS);
        owner=GroupStore.uid(); group=GroupStore.newId();
        Tasks.await(GroupStore.create(group,"테스트 그룹",owner,"그룹장"),20,TimeUnit.SECONDS);
    }
    @After public void cleanup() { auth.signOut(); }
    View find(View view, String value) {
        if (view instanceof TextView && value.contentEquals(((TextView)view).getText())) return view;
        if (view instanceof ViewGroup) for(int i=0;i<((ViewGroup)view).getChildCount();i++) {
            View match=find(((ViewGroup)view).getChildAt(i),value); if(match!=null)return match;
        }
        return null;
    }
    EditText input(View view,String name) {
        if(view instanceof EditText && name.contentEquals(view.getContentDescription()))return (EditText)view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++) {
            EditText result=input(((ViewGroup)view).getChildAt(i),name); if(result!=null)return result;
        }
        return null;
    }
    void tap(GroupActivity a,String name) {
        ArrayList<View> views=new ArrayList<>();
        a.getWindow().getDecorView().findViewsWithText(views,name,View.FIND_VIEWS_WITH_TEXT);
        for (View view:views) if (view.isClickable() && view instanceof TextView && name.contentEquals(((TextView)view).getText())) {
            view.performClick(); return;
        }
        fail("Missing action: "+name);
    }
    void waitFor(ActivityScenario<GroupActivity> screen,String text) throws Exception {
        boolean[] present={false};
        for(int i=0;i<200;i++) { screen.onActivity(a->present[0]=find(a.getWindow().getDecorView(),text)!=null); if(present[0])return;Thread.sleep(100); }
        fail("Missing UI: "+text);
    }
    void capture(GroupActivity a,String name) {
        View v=a.getWindow().getDecorView(); Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);v.draw(new Canvas(bitmap));
        try(FileOutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),name+".png"))) {bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
        catch(IOException e){throw new AssertionError(e);}bitmap.recycle();
    }
    private Object field(Object target, String name) {
        try {
            java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void awaitWrite(ActivityScenario<MainActivity> screen) {
        boolean[] busy = {true};
        for (int i=0;i<180;i++) {
            screen.onActivity(a -> busy[0] = (boolean) field(a,"saving"));
            if (!busy[0]) return;
            android.os.SystemClock.sleep(50);
        }
        fail("Timed out waiting for personal schedule write");
    }
    private void savePersonal(MainActivity a, String title) {
        ((TextView[]) field(a, "tabs"))[2].performClick();
        ((EditText) field(a, "titleInput")).setText(title);
        ((EditText) field(a, "subjectInput")).setText("국어");
        ((Spinner) field(a, "periodSpinner")).setSelection(1);
        ((Button) field(a, "formSaveButton")).performClick();
    }

    private void checkPersonal(ActivityScenario<MainActivity> screen, String uid, String... expected) throws Exception {
        boolean[] ready = {false};
        for (int i = 0; i < 100; i++) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                if (!uid.equals(field(a, "plannerUid"))) return;
                List<String> actual = new ArrayList<>();
                for (Object task : (List<?>) field(a, "assignments")) actual.add((String) field(task, "title"));
                assertEquals(Arrays.asList(expected), actual);
                assertEquals("", ((EditText) field(a, "titleInput")).getText().toString());
                assertTrue(((List<?>) field(a, "selectedPhotos")).isEmpty());
                ready[0] = true;
            });
            if (ready[0]) return;
            Thread.sleep(50);
        }
        fail("Personal planner did not switch accounts");
    }

    @Test public void personalSchedulesFollowLoginButGroupStillShared() throws Exception {
        Assume.assumeTrue("com.reportcalendar.groupqa".equals(context.getPackageName()));
        String email = auth.getCurrentUser().getEmail();
        String code = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        Map<String,Object> task = AssignmentPublication.fields("shared",owner,"그룹 발표","과학","1교시","",System.currentTimeMillis(),false);
        Tasks.await(GroupStore.saveAssignment(group,"shared",task,owner),20,TimeUnit.SECONDS);
        SharedPreferences p = ReminderScheduler.prefs(context);
        p.edit().clear().commit();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> savePersonal(a,"첫 계정 과제"));
            awaitWrite(screen);
            checkPersonal(screen,owner,"첫 계정 과제");
            screen.onActivity(a -> {
                ((EditText) field(a,"titleInput")).setText("비공개 초안");
                ((List) field(a,"selectedPhotos")).add(android.net.Uri.parse("content://example/private"));
                p.edit().putLong(ReminderScheduler.PENDING,System.currentTimeMillis()+60000).commit();
            });
            screen.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            auth.signOut();
            screen.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            checkPersonal(screen,"");
            assertFalse(p.contains(ReminderScheduler.PENDING));
            screen.onActivity(a -> savePersonal(a,"로그인 전 과제"));
            awaitWrite(screen);
            Tasks.await(auth.createUserWithEmailAndPassword("another-"+System.nanoTime()+"@example.test","qa-only-password"),20,TimeUnit.SECONDS);
            String other = GroupStore.uid();
            checkPersonal(screen,other);
            assertFalse(PersonalCalendar.save(p,owner,"[]"));
            Tasks.await(GroupStore.join(code,other,"친구"),20,TimeUnit.SECONDS);
            assertEquals("그룹 발표",Tasks.await(GroupStore.group(group).collection("assignments")
                .document("shared").get(Source.SERVER),20,TimeUnit.SECONDS).getString("title"));
            screen.onActivity(a -> savePersonal(a,"두 번째 계정 과제"));
            awaitWrite(screen);
            screen.recreate();
            checkPersonal(screen,other,"두 번째 계정 과제");
            auth.signOut();
            checkPersonal(screen,"","로그인 전 과제");
            Tasks.await(auth.signInWithEmailAndPassword(email,"qa-only-password"),20,TimeUnit.SECONDS);
            checkPersonal(screen,owner,"첫 계정 과제");
        } finally { p.edit().clear().commit(); }
    }

    @Test public void legacyListNeverAutomaticallyAssigned() throws Exception {
        Assume.assumeTrue("com.reportcalendar.groupqa".equals(context.getPackageName()));
        SharedPreferences p = context.getSharedPreferences("qa_legacy_calendar",0);
        String old = "[{\"title\":\"이전 과제\",\"photos\":[\"content://local/image\"]}]";
        for (String uid : new String[]{owner,""}) {
            p.edit().clear().putString("assignments",old).commit();
            assertTrue(PersonalCalendar.prepare(p,uid));
            assertTrue(PersonalCalendar.prepare(p,"another"));
            assertFalse(p.contains(PersonalCalendar.key("another")));
            assertEquals(old,p.getString("assignments",null));
            assertFalse(p.contains(PersonalCalendar.key(owner)));
        }
        p.edit().clear().commit();
    }

    @Test public void concurrentChangeAndDeletionDoNotResurrectGroupTask() throws Exception {
        Map<String,Object> original = AssignmentPublication.fields("task",owner,"초안","국어","미정","첫 내용",System.currentTimeMillis(),false);
        Tasks.await(GroupStore.saveAssignment(group,"task",original,owner),20,TimeUnit.SECONDS);
        DocumentReference ref = GroupStore.group(group).collection("assignments").document("task");
        String initial = GroupStore.version(Tasks.await(ref.get(Source.SERVER),15,TimeUnit.SECONDS));
        assertFalse(initial.isEmpty());
        try (ActivityScenario<GroupActivity> screen = ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 열기");
            screen.onActivity(a->tap(a,"그룹 열기"));
            waitFor(screen,"초안");
            screen.onActivity(a -> {
                View title = find(a.getWindow().getDecorView(),"초안");
                ((View)title.getParent().getParent().getParent()).performClick();
            });
            Map<String,Object> unrelated = AssignmentPublication.fields("other",owner,"둘째","영어","기타","",System.currentTimeMillis(),false);
            Tasks.await(GroupStore.saveAssignment(group,"other",unrelated,owner),15,TimeUnit.SECONDS);
            waitFor(screen,"둘째");
            screen.onActivity(a -> {
                android.app.Dialog dialog = (android.app.Dialog)field(a,"taskDialog");
                assertTrue(dialog.isShowing());
                find(dialog.getWindow().getDecorView(),"수정").performClick();
                assertEquals("미정",((Spinner)field(a,"periodInput")).getSelectedItem());
                input(a.getWindow().getDecorView(),"과제명").setText("작성 중");
            });
            Tasks.await(GroupStore.closeTask(group,"task",true,owner,initial),15,TimeUnit.SECONDS);
            waitFor(screen,"다른 기기에서 수정했어요 · 최신 내용");
            try {
                Tasks.await(GroupStore.writeTask(group,"task",original,owner,false,initial),15,TimeUnit.SECONDS);
                fail("Stale version accepted");
            } catch (java.util.concurrent.ExecutionException expected) { }
            DocumentSnapshot changed = Tasks.await(ref.get(Source.SERVER),15,TimeUnit.SECONDS);
            assertEquals("첫 내용",changed.getString("detail"));
            assertTrue(changed.getBoolean("complete"));
            Tasks.await(GroupStore.deleteAssignment(group,"task",owner),15,TimeUnit.SECONDS);
            waitFor(screen,"삭제된 일정이라 저장할 수 없어요. 입력 내용은 남겨 두었어요.");
            screen.onActivity(a -> {
                assertEquals("작성 중",input(a.getWindow().getDecorView(),"과제명").getText().toString());
                assertFalse(((Button)field(a,"formSave")).isEnabled());
            });
            try {
                Tasks.await(GroupStore.writeTask(group,"task",original,owner,false,GroupStore.version(changed)),15,TimeUnit.SECONDS);
                fail("Deleted task revived");
            } catch (java.util.concurrent.ExecutionException expected) { }
            assertFalse(Tasks.await(ref.get(Source.SERVER),15,TimeUnit.SECONDS).exists());
        }
    }

    @Test public void plannerBarsStayVisibleAndReturnToExistingCalendar() throws Exception {
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        android.app.Instrumentation.ActivityMonitor monitor = runner.addMonitor(GroupActivity.class.getName(),null,false);
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            MainActivity[] original = new MainActivity[1];
            screen.onActivity(a -> {
                original[0] = a;
                ((TextView[])field(a,"tabs"))[PlannerNavigation.GROUP].performClick();
            });
            GroupActivity groupPage = (GroupActivity)runner.waitForMonitorWithTimeout(monitor,12000);
            assertNotNull(groupPage);
            boolean[] loaded = {false};
            for(int i=0; i<100 && !loaded[0]; i++) {
                runner.runOnMainSync(() -> loaded[0] = find(groupPage.getWindow().getDecorView(),"그룹 열기")!=null);
                Thread.sleep(100);
            }
            assertTrue(loaded[0]);
            runner.waitForIdleSync();
            PlannerNavigation bar = (PlannerNavigation)field(groupPage,"navigation");
            runner.runOnMainSync(() -> {
                assertTrue(bar.header.isShown());
                assertTrue(bar.bottomBar.isShown());
                assertTrue(bar.tabs[PlannerNavigation.GROUP].isSelected());
                capture(groupPage,"qa-groups-list");
                tap(groupPage,"그룹 열기");
                assertTrue(bar.header.isShown());
                assertTrue(bar.bottomBar.isShown());
                bar.tabs[PlannerNavigation.MONTH].performClick();
            });
            boolean[] resumed = {false};
            for (int i=0; i<120 && !resumed[0]; i++) {
                runner.runOnMainSync(() -> resumed[0] = original[0].hasWindowFocus()
                    && ((TextView[])field(original[0],"tabs"))[PlannerNavigation.MONTH].isSelected());
                Thread.sleep(80);
            }
            assertTrue("Existing calendar did not resume",resumed[0]);
            screen.onActivity(a -> {
                assertSame(original[0],a);
                assertTrue(((TextView[])field(a,"tabs"))[PlannerNavigation.MONTH].isSelected());
            });
        } finally { runner.removeMonitor(monitor); }
    }

    @Test public void groupDeadlineStaysInsideItsGroup() throws Exception {
        Calendar tomorrow = Calendar.getInstance(); tomorrow.add(Calendar.DATE,1);
        Map<String,Object> task = AssignmentPublication.fields("home",owner,"학급 발표","과학","미정","",tomorrow.getTimeInMillis(),false);
        Tasks.await(GroupStore.saveAssignment(group,"home",task,owner),15,TimeUnit.SECONDS);
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.recreate();
            screen.onActivity(a -> {
                assertTrue(((List<?>)field(a,"assignments")).isEmpty());
                assertEquals("예정된 개인 과제가 없어요",((TextView)field(a,"nearestText")).getText().toString());
                assertNull(find(a.getWindow().getDecorView(),"학급 발표"));
            });
        }
        assertFalse(ReminderScheduler.prefs(context).contains(PersonalCalendar.key(owner)));
        try (ActivityScenario<GroupActivity> screen = ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 열기");
            screen.onActivity(a -> tap(a,"그룹 열기"));
            waitFor(screen,"전체");
            screen.onActivity(a -> tap(a,"전체"));
            waitFor(screen,"학급 발표");
        }
    }

    @Test public void groupRenamePreservesFocusedEditorAndSelection() throws Exception {
        try (ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 열기"); screen.onActivity(a->tap(a,"그룹 열기"));
            waitFor(screen,"그룹 수행평가 등록"); screen.onActivity(a->tap(a,"그룹 수행평가 등록"));
            EditText[] original = new EditText[1];
            screen.onActivity(a->{
                EditText title = input(a.getWindow().getDecorView(),"과제명");
                original[0] = title;
                title.setText("보고서 작성 중");
                assertTrue(title.requestFocus());
                title.setSelection(2,4);
            });
            Tasks.await(GroupStore.rename(group,owner,"새 그룹명",true),20,TimeUnit.SECONDS);
            waitFor(screen,"새 그룹명 · 그룹 멤버에게만 보여요.");
            screen.onActivity(a->{
                EditText title = input(a.getWindow().getDecorView(),"과제명");
                assertSame(original[0],title);
                assertTrue(title.isFocused());
                assertEquals("보고서 작성 중",title.getText().toString());
                assertEquals(2,title.getSelectionStart());
                assertEquals(4,title.getSelectionEnd());
            });
        }
    }
    @Test public void leaderFormDraftSurvivesAndSavesToGroupOnly() throws Exception {
        String localBefore=context.getSharedPreferences("report_calendar_native",0).getString("assignments","[]");
        try(ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 열기"); screen.onActivity(a->tap(a,"그룹 열기"));
            waitFor(screen,"그룹 수행평가 등록");screen.onActivity(a->tap(a,"그룹 수행평가 등록"));
            screen.onActivity(a->{ View root=a.getWindow().getDecorView();input(root,"과제명").setText("그룹 과제 초안");input(root,"과목").setText("과학"); });
            screen.recreate(); waitFor(screen,"그룹 일정 저장");
            screen.onActivity(a->{View root=a.getWindow().getDecorView();assertEquals("그룹 과제 초안",input(root,"과제명").getText().toString());
                try{java.lang.reflect.Field f=GroupActivity.class.getDeclaredField("periodInput");f.setAccessible(true);((Spinner)f.get(a)).setSelection(8);}catch(Exception e){throw new AssertionError(e);}
                capture(a,"qa-group-form");tap(a,"그룹 일정 저장");});
            waitFor(screen,"멤버");
            waitFor(screen,"그룹 수행평가 등록");
            waitFor(screen,"그룹 과제 초안");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a->capture(a,"qa-group-calendar"));
            QuerySnapshot saved=Tasks.await(GroupStore.group(group).collection("assignments").get(Source.SERVER),10,TimeUnit.SECONDS);
            assertEquals(1,saved.size()); assertEquals("8교시",saved.getDocuments().get(0).getString("period"));
            assertEquals("그룹 과제 초안",saved.getDocuments().get(0).getString("title"));
        }
        assertEquals(localBefore,context.getSharedPreferences("report_calendar_native",0).getString("assignments","[]"));
    }
    @Test public void calendarSelectionAndSettingsSurviveRecreation() throws Exception {
        Tasks.await(GroupStore.rename(group,owner,"과학 탐구반",true),10,TimeUnit.SECONDS);
        try(ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"과학 탐구반"); screen.onActivity(a->tap(a,"그룹 열기"));
            waitFor(screen,"그룹 수행평가 등록");
            screen.onActivity(a->{
                View root=a.getWindow().getDecorView();
                View day=find(root,"15");
                assertNotNull(day);
                ((View)day.getParent()).performClick();
                tap(a,"그룹 수행평가 등록");
            });
            screen.recreate();
            waitFor(screen,"그룹 일정 저장");
            screen.onActivity(a->{
                Calendar day=Calendar.getInstance();
                day.set(Calendar.DATE,15);
                String date=new java.text.SimpleDateFormat("yyyy년 M월 d일",Locale.KOREAN).format(day.getTime());
                assertNotNull(find(a.getWindow().getDecorView(),"날짜 · "+date));
            });
        }
    }
    @Test public void creatingGroupOpensCalendarWithAdminControls() throws Exception {
        try(ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 만들기");
            screen.onActivity(a->{
                tap(a,"그룹 만들기");
                input(a.getWindow().getDecorView(),"그룹 이름").setText("우리 반");
                tap(a,"만들기");
            });
            waitFor(screen,"그룹 수행평가 등록");
            screen.onActivity(a->{
                assertNotNull(find(a.getWindow().getDecorView(),"우리 반"));
                tap(a,"설정");
            });
            waitFor(screen,"그룹 이름 변경");
            screen.onActivity(a->assertNull(find(a.getWindow().getDecorView(),"그룹 탈퇴")));
        }
    }
    @Test public void fiveCharacterInvitationJoinsOriginalGroup() throws Exception {
        DocumentSnapshot invite = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS);
        String code = invite.getString("code");
        assertNotNull(code);
        assertTrue(code.matches("[A-HJ-NP-Z2-9]{5}"));
        assertEquals(code, Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code"));
        auth.signOut();
        Tasks.await(auth.createUserWithEmailAndPassword("join-"+System.nanoTime()+"@example.test","qa-only-password"),20,TimeUnit.SECONDS);
        try (ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"초대 코드로 참여");
            screen.onActivity(a -> {
                tap(a,"초대 코드로 참여");
                input(a.getWindow().getDecorView(),"초대 코드").setText(code.toLowerCase(Locale.ROOT));
                tap(a,"그룹 참여하기");
            });
            waitFor(screen,"설정");
            screen.onActivity(a -> assertNull(find(a.getWindow().getDecorView(),"그룹 수행평가 등록")));
            assertTrue(GroupStore.members(Tasks.await(GroupStore.group(group).get(Source.SERVER),10,TimeUnit.SECONDS)).contains(GroupStore.uid()));
        }
    }
    @Test public void rotatingCodeInvalidatesOldShortCode() throws Exception {
        String old = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        String current = Tasks.await(GroupStore.rotateInvite(group,owner),20,TimeUnit.SECONDS).getString("code");
        assertNotEquals(old,current);
        assertEquals(current,Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code"));
        auth.signOut();
        Tasks.await(auth.signInAnonymously(),20,TimeUnit.SECONDS);
        try {
            Tasks.await(GroupStore.join(old,GroupStore.uid(),"학생"),20,TimeUnit.SECONDS);
            fail("Revoked code accepted");
        } catch (java.util.concurrent.ExecutionException denied) {
            assertTrue(denied.getCause() instanceof FirebaseFirestoreException);
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                ((FirebaseFirestoreException)denied.getCause()).getCode());
        }
        assertEquals(group,Tasks.await(GroupStore.join(current,GroupStore.uid(),"학생"),20,TimeUnit.SECONDS));
    }

    @Test public void guestBackgroundJobAndMembershipRemoval() throws Exception {
        verifyGroupReminders(true);
    }
    @Test public void memberBackgroundJobAndMembershipRemoval() throws Exception {
        verifyGroupReminders(false);
    }
    private void verifyGroupReminders(boolean guest) throws Exception {
        assertEquals("com.reportcalendar.groupqa", context.getPackageName());
        String code = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        Calendar due = Calendar.getInstance();
        due.add(Calendar.DATE, 3);
        for (String id : Arrays.asList("scheduled","finished","past")) {
            long date = id.equals("past") ? 1000 : due.getTimeInMillis();
            Map<String,Object> item = AssignmentPublication.fields(id,owner,id,"과학","1교시","",date,id.equals("finished"));
            Tasks.await(GroupStore.saveAssignment(group,id,item,owner),20,TimeUnit.SECONDS);
        }
        auth.signOut();
        if (guest) Tasks.await(auth.signInAnonymously(),20,TimeUnit.SECONDS);
        else Tasks.await(auth.createUserWithEmailAndPassword("member-"+System.nanoTime()+"@example.test","qa-only-password"),20,TimeUnit.SECONDS);
        String member = GroupStore.uid();
        Tasks.await(GroupStore.join(code,member,"학생"),20,TimeUnit.SECONDS);
        assertEquals(group,Tasks.await(GroupStore.join(code,member,"덮어쓰기"),20,TimeUnit.SECONDS));
        assertEquals("학생",GroupStore.names(Tasks.await(GroupStore.group(group).get(Source.SERVER),15,TimeUnit.SECONDS)).get(member));
        android.app.NotificationManager nm = context.getSystemService(android.app.NotificationManager.class);
        android.app.job.JobScheduler jobs = context.getSystemService(android.app.job.JobScheduler.class);
        SharedPreferences prefs = ReminderScheduler.prefs(context);
        String local = prefs.getString("assignments",null);
        try {
            nm.cancelAll();
            assertTrue(ReminderScheduler.allowed(context));
            prefs.edit().putBoolean(ReminderScheduler.ENABLED,true).putInt("reminder_days",0)
                .putString("reminder_time","09:00").commit();
            // No Activity is open. Android must launch the service on its own.
            GroupReminderJob.configure(context,true);
            assertNotNull(jobs.getPendingJob(GroupReminderJob.PERIODIC));
            assertTrue(jobs.getPendingJob(GroupReminderJob.PERIODIC).isPersisted());
            assertNotice(nm,"새 그룹 일정 1개");
            List<GroupReminderJob.Group> results = Tasks.await(GroupReminderJob.fetch(member),20,TimeUnit.SECONDS);
            assertEquals(1,results.size());
            nm.cancelAll();
            long now = System.currentTimeMillis();
            GroupReminderJob.deliver(context,member,results,now);
            assertEquals(0,nm.getActiveNotifications().length);
            long trigger = ReminderTime.trigger(due.getTimeInMillis(),0,"09:00",TimeZone.getDefault());
            assertTrue(GroupProgress.set(context,member,group,"scheduled",true));
            GroupReminderJob.deliver(context,member,results,trigger);
            Thread.sleep(300);
            assertEquals(0,nm.getActiveNotifications().length);
            assertTrue(GroupProgress.set(context,member,group,"scheduled",false));
            GroupReminderJob.deliver(context,member,results,trigger);
            assertNotice(nm,"그룹 수행평가 알림 1개");
            nm.cancelAll();
            GroupReminderJob.deliver(context,member,results,trigger+1000);
            assertEquals(0,nm.getActiveNotifications().length);
            Tasks.await(GroupStore.leaveOrRemove(group,member,member),20,TimeUnit.SECONDS);
            List<GroupReminderJob.Group> left = Tasks.await(GroupReminderJob.fetch(member),20,TimeUnit.SECONDS);
            assertTrue(left.isEmpty());
            GroupReminderJob.deliver(context,member,left,now);
            assertEquals(0,nm.getActiveNotifications().length);
            assertEquals(local,prefs.getString("assignments",null));
            auth.signOut();
            GroupReminderJob.configure(context,false);
            assertNull(jobs.getPendingJob(GroupReminderJob.PERIODIC));
        } finally {
            prefs.edit().remove(ReminderScheduler.ENABLED).remove("reminder_time").remove("reminder_days").commit();
            GroupReminderJob.configure(context,false);
            nm.cancelAll();
        }
    }
    private void assertNotice(android.app.NotificationManager nm,String expected) throws Exception {
        for (int i=0;i<160;i++) {
            for (android.service.notification.StatusBarNotification notice : nm.getActiveNotifications()) {
                if (notice.getId()!=GroupReminderJob.NOTICE) continue;
                Bundle extras = notice.getNotification().extras;
                assertEquals(expected,extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString());
                assertTrue(extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().contains("scheduled"));
                return;
            }
            Thread.sleep(200);
        }
        fail("Notification missing: "+expected);
    }
    private void waitForAuth() throws Exception {
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        boolean[] busy = {true};
        for (int i=0;i<200;i++) {
            runner.runOnMainSync(() -> busy[0] = AuthController.get(context).state.busy);
            if (!busy[0]) return;
            Thread.sleep(100);
        }
        fail("Auth request did not finish");
    }

    @Test public void guestUpgradePreservesUidMembershipAndLocalProgress() throws Exception {
        assertEquals("com.reportcalendar.groupqa",context.getPackageName());
        String occupied = auth.getCurrentUser().getEmail();
        String code = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        auth.signOut();
        Tasks.await(auth.signInAnonymously(),20,TimeUnit.SECONDS);
        String uid = GroupStore.uid();
        Tasks.await(GroupStore.join(code,uid,"별이"),20,TimeUnit.SECONDS);
        try (ActivityScenario<MainActivity> main = ActivityScenario.launch(MainActivity.class)) {
            main.onActivity(a -> savePersonal(a,"첫 과제"));
            awaitWrite(main);
            checkPersonal(main,uid,"첫 과제");
        }
        assertTrue(GroupProgress.set(context,uid,group,"task",true));
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        runner.runOnMainSync(() -> {
            AuthController flow = AuthController.get(context);
            long id = flow.beginGoogle(false,uid);
            flow.cancelPicker(id);
            assertFalse(flow.state.busy);
            flow.upgradeEmail(uid,occupied,"qa-only-password");
        });
        waitForAuth();
        assertTrue(GroupStore.guest());
        assertEquals(uid,GroupStore.uid());
        String address = "upgrade-"+System.nanoTime()+"@example.test";
        android.app.Instrumentation.ActivityMonitor monitor = runner.addMonitor(MyPageActivity.class.getName(),null,false);
        try (ActivityScenario<AuthActivity> login = ActivityScenario.launch(AuthActivity.class)) {
            login.onActivity(a -> {
                View root = a.getWindow().getDecorView();
                assertNotNull(find(root,"로그아웃하거나 앱을 삭제하면 게스트 계정을 복구할 수 없어요."));
                assertNotNull(find(root,"Google로 회원 전환"));
                find(root,"이메일로 회원 전환").performClick();
            });
            login.recreate();
            login.onActivity(a -> {
                View root = a.getWindow().getDecorView();
                input(root,"이메일").setText(address);
                input(root,"비밀번호").setText("qa-only-password");
                input(root,"비밀번호 확인").setText("qa-only-password");
                find(root,"회원 전환하기").performClick();
            });
            waitForAuth();
            android.app.Activity page = runner.waitForMonitorWithTimeout(monitor,10000);
            assertNotNull("Member should reach My Page",page);
            runner.runOnMainSync(page::finish);
        } finally { runner.removeMonitor(monitor); }
        assertEquals(uid,GroupStore.uid());
        assertFalse(GroupStore.guest());
        assertFalse(auth.getCurrentUser().isEmailVerified());
        assertNull(emulatorDocument("users/"+uid,null));
        auth.signOut();
        Tasks.await(auth.signInWithEmailAndPassword(address,"qa-only-password"),20,TimeUnit.SECONDS);
        assertEquals(uid,GroupStore.uid());
        assertEquals("별이",GroupStore.names(Tasks.await(GroupStore.group(group).get(Source.SERVER),15,TimeUnit.SECONDS)).get(uid));
        assertTrue(GroupProgress.done(context,uid,group,"task"));
        try (ActivityScenario<MainActivity> main = ActivityScenario.launch(MainActivity.class)) {
            checkPersonal(main,uid,"첫 과제");
        }
    }

    @Test public void guestCanCancelJoinThenSelectPersonalTasksOnlyOnce() throws Exception {
        assertEquals("com.reportcalendar.groupqa",context.getPackageName());
        SharedPreferences p = ReminderScheduler.prefs(context);
        auth.signOut();
        String local = "[{\"id\":\"m\",\"title\":\"내 과제\"},{\"id\":\"n\",\"title\":\"남의 과제\"}]";
        p.edit().clear().putString("assignments",local).commit();
        try (ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                ((TextView[])field(a,"tabs"))[2].performClick();
                ((EditText)field(a,"titleInput")).setText("보관할 초안");
            });
        }
        assertTrue(p.contains(PersonalCalendar.DRAFT));
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        android.app.Instrumentation.ActivityMonitor monitor = runner.addMonitor(GroupActivity.class.getName(),null,false);
        try (ActivityScenario<AuthActivity> screen=ActivityScenario.launch(AuthActivity.class)) {
            screen.onActivity(a -> {
                find(a.getWindow().getDecorView(),"회원가입 없이 시작하기").performClick();
                android.app.AlertDialog prompt = (android.app.AlertDialog)field(a,"dialog");
                assertTrue(prompt.isShowing());
                assertNull(auth.getCurrentUser());
                prompt.getButton(-1).performClick();
            });
            android.app.Activity groupPage = runner.waitForMonitorWithTimeout(monitor,20000);
            assertNotNull(groupPage);
            runner.runOnMainSync(groupPage::finish);
        } finally { runner.removeMonitor(monitor); }
        try (ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            checkPersonal(screen,GroupStore.uid());
            screen.onActivity(a -> {
                ((Button)field(a,"importButton")).performClick();
                android.app.AlertDialog pick = (android.app.AlertDialog)field(a,"importDialog");
                pick.getListView().performItemClick(null,0,0);
                pick.getButton(-1).performClick();
            });
            runner.waitForIdleSync();
            awaitWrite(screen);
            checkPersonal(screen,GroupStore.uid(),"내 과제");
            screen.onActivity(a -> {
                ((Button)field(a,"importButton")).performClick();
                android.app.AlertDialog pick = (android.app.AlertDialog)field(a,"importDialog");
                assertEquals(1,pick.getListView().getCount());
                pick.getButton(-3).performClick();
            });
            runner.waitForIdleSync();
            screen.onActivity(a -> assertEquals("보관할 초안",((EditText)field(a,"titleInput")).getText().toString()));
            assertEquals(local,p.getString("assignments",""));
        } finally { p.edit().clear().commit(); }
    }

    @Test public void guestJoinsWithNicknameAndReadsCalendar() throws Exception {
        String code = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        Map<String,Object> task = AssignmentPublication.fields("guest-task",owner,"학급 발표","과학","1교시","",System.currentTimeMillis(),false);
        Tasks.await(GroupStore.saveAssignment(group,"guest-task",task,owner),20,TimeUnit.SECONDS);
        auth.signOut();
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        android.app.Instrumentation.ActivityMonitor monitor = runner.addMonitor(GroupActivity.class.getName(), null, false);
        try (ActivityScenario<AuthActivity> login = ActivityScenario.launch(AuthActivity.class)) {
            login.onActivity(a -> {
                View start = find(a.getWindow().getDecorView(),"회원가입 없이 시작하기");
                assertNotNull(start);
                start.performClick();
            });
            android.app.Activity opened = runner.waitForMonitorWithTimeout(monitor, 20000);
            assertNotNull("Guest login should open join screen",opened);
            runner.waitForIdleSync();
            runner.runOnMainSync(() -> {
                assertNotNull(input(opened.getWindow().getDecorView(),"닉네임"));
                opened.finish();
            });
        } finally { runner.removeMonitor(monitor); }
        assertTrue(GroupStore.guest());
        String uid = GroupStore.uid();
        try (ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"초대 코드로 참여");
            screen.onActivity(a -> {
                assertNull(find(a.getWindow().getDecorView(),"그룹 만들기"));
                tap(a,"초대 코드로 참여");
                tap(a,"그룹 참여하기");
                View root = a.getWindow().getDecorView();
                EditText nickname = input(root,"닉네임");
                assertNotNull(nickname.getError());
                nickname.setText("별이");
                input(root,"초대 코드").setText(code.toLowerCase(Locale.ROOT));
            });
            screen.recreate();
            screen.onActivity(a -> {
                assertEquals("별이",input(a.getWindow().getDecorView(),"닉네임").getText().toString());
                tap(a,"그룹 참여하기");
            });
            waitFor(screen,"학급 발표");
            screen.onActivity(a -> {
                View title = find(a.getWindow().getDecorView(),"학급 발표");
                LinearLayout row = (LinearLayout) title.getParent().getParent();
                CheckBox check = (CheckBox) row.getChildAt(0);
                assertFalse(check.isChecked());
                check.performClick();
                assertTrue(check.isChecked());
                assertNotNull(find(row,"제출 완료"));
                assertTrue(GroupProgress.done(context,uid,group,"guest-task"));
                assertFalse(GroupProgress.done(context,owner,group,"guest-task"));
                assertFalse(GroupProgress.done(context,uid,"other","guest-task"));
            });
            assertEquals(Boolean.FALSE,Tasks.await(GroupStore.group(group).collection("assignments")
                .document("guest-task").get(Source.SERVER),15,TimeUnit.SECONDS).getBoolean("complete"));
            screen.recreate();
            waitFor(screen,"제출 완료");
            screen.onActivity(a -> {
                View title = find(a.getWindow().getDecorView(),"학급 발표");
                ((View)title.getParent().getParent().getParent()).performClick();
                android.app.Dialog dialog = (android.app.Dialog) field(a,"taskDialog");
                assertNull(find(dialog.getWindow().getDecorView(),"그룹 일정 종료"));
                find(dialog.getWindow().getDecorView(),"내 제출 취소").performClick();
                assertFalse(GroupProgress.done(context,uid,group,"guest-task"));
            });
            screen.onActivity(a -> {
                assertNull(find(a.getWindow().getDecorView(),"그룹 수행평가 등록"));
                tap(a,"설정");
                assertNull(find(a.getWindow().getDecorView(),"초대 코드"));
                assertNotNull(find(a.getWindow().getDecorView(),"별이"));
            });
            assertEquals("별이",GroupStore.names(Tasks.await(GroupStore.group(group).get(Source.SERVER),15,TimeUnit.SECONDS)).get(uid));
        }
    }

    // Demo-only fixture and privileged readback after the user no longer has access.
    private org.json.JSONObject emulatorDocument(String path,String owner) throws Exception {
        assertEquals("com.reportcalendar.groupqa",context.getPackageName());
        java.net.HttpURLConnection c = (java.net.HttpURLConnection)new java.net.URL(
            "http://127.0.0.1:8085/v1/projects/demo-report-calendar/databases/(default)/documents/"+path).openConnection();
        c.setRequestProperty("Authorization","Bearer owner");
        c.setConnectTimeout(10000); c.setReadTimeout(10000);
        try {
            if (owner != null) {
                c.setRequestMethod("PATCH");
                c.setRequestProperty("Content-Type","application/json");
                c.setDoOutput(true);
                org.json.JSONObject field = new org.json.JSONObject().put("stringValue",owner);
                org.json.JSONObject body = new org.json.JSONObject().put("fields",new org.json.JSONObject().put("ownerUid",field));
                try (OutputStream output = c.getOutputStream()) { output.write(body.toString().getBytes("UTF-8")); }
            }
            if (owner == null && c.getResponseCode() == 404) return null;
            assertEquals(path,200,c.getResponseCode());
            try (Scanner data = new Scanner(c.getInputStream(),"UTF-8")) {
                return new org.json.JSONObject(data.useDelimiter("\\A").next());
            }
        } finally { c.disconnect(); }
    }
    @Test public void cleanupRemovesOwnedGroupAndLeavesForeignGroup() throws Exception {
        assertEquals("com.reportcalendar.groupqa",context.getPackageName());
        String foreign = group;
        String code = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        auth.signOut();
        String email = "cleanup-"+System.nanoTime()+"@example.test";
        Tasks.await(auth.createUserWithEmailAndPassword(email,"qa-only-password"),20,TimeUnit.SECONDS);
        String uid = GroupStore.uid();
        Tasks.await(GroupStore.join(code,uid,"회원"),20,TimeUnit.SECONDS);
        emulatorDocument("assignments/"+uid,uid);
        emulatorDocument("users/"+uid,uid);
        String own = GroupStore.newId();
        Tasks.await(GroupStore.create(own,"삭제할 그룹",uid,"관리자"),20,TimeUnit.SECONDS);
        Tasks.await(GroupStore.invite(own,uid),20,TimeUnit.SECONDS);
        Tasks.await(GroupStore.saveAssignment(own,"task",AssignmentPublication.fields("task",uid,"과제","과학","1교시","",100,false),uid),20,TimeUnit.SECONDS);
        Map<String,String> preview = Tasks.await(AccountCleanup.preview(uid),20,TimeUnit.SECONDS);
        assertEquals(Collections.singletonMap(own,"삭제할 그룹"),preview);
        SharedPreferences prefs = ReminderScheduler.prefs(context);
        String local = prefs.getString("assignments","[]");
        String queue = new org.json.JSONObject().put("own",new org.json.JSONObject().put("ownerUid",uid).put("delete",true))
            .put("other",new org.json.JSONObject().put("ownerUid",owner).put("delete",true)).toString();
        prefs.edit().putString("assignment_public_outbox",queue).commit();
        try {
            Tasks.await(new AccountCleanup(context,uid,preview).run(),40,TimeUnit.SECONDS);
            assertEquals(local,prefs.getString("assignments","[]"));
            org.json.JSONObject pending = new org.json.JSONObject(prefs.getString("assignment_public_outbox","{}"));
            assertFalse(pending.has("own")); assertTrue(pending.has("other"));
            assertTrue(Tasks.await(AccountCleanup.preview(uid),20,TimeUnit.SECONDS).isEmpty());
            assertFalse(Tasks.await(GroupStore.group(own).get(Source.SERVER),20,TimeUnit.SECONDS).exists());
            Tasks.await(new AccountCleanup(context,uid,Collections.emptyMap()).run(),30,TimeUnit.SECONDS);
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            boolean[] deleted = {false};
            AccountDeletionFlow flow = new AccountDeletionFlow(CloudStore.deletionBackend(auth.getCurrentUser(),Collections.emptyMap()),
                new DeletionJournal(context,uid),new AccountDeletionFlow.Listener(){
                    public void progress(String phase,String message) {}
                    public void finished(boolean ok,String message) {deleted[0]=ok;done.countDown();}
                });
            flow.delete(false);
            assertTrue(done.await(35,TimeUnit.SECONDS));
            assertTrue(deleted[0]);
            assertNull(auth.getCurrentUser());
            for (String path : Arrays.asList("groups/"+own, "groups/"+own+"/assignments/task",
                    "groupCodes/"+own, "groupInvites/"+own, "guestPasses/"+uid, "users/"+uid, "assignments/"+uid))
                assertNull(path, emulatorDocument(path,null));
            org.json.JSONObject fields = emulatorDocument("groups/"+foreign,null).getJSONObject("fields");
            assertFalse(fields.getJSONObject("members").toString().contains(uid));
            assertFalse(fields.getJSONObject("names").toString().contains(uid));
            assertFalse(fields.getJSONObject("ownerUid").toString().contains(uid));
        } finally { prefs.edit().remove("assignment_public_outbox").commit(); }
    }

    @Test public void memberCanViewButCannotWrite() throws Exception {
        String activeCode = Tasks.await(GroupStore.invite(group,owner),20,TimeUnit.SECONDS).getString("code");
        Map<String,Object> task=AssignmentPublication.fields("qa-task",owner,"그룹장이 등록한 과제","과학","1교시","그룹 멤버에게만 보이는 설명",System.currentTimeMillis()+86400000,false);
        Tasks.await(GroupStore.saveAssignment(group,"qa-task",task,owner),20,TimeUnit.SECONDS);
        auth.signOut(); Tasks.await(auth.createUserWithEmailAndPassword("member-"+System.nanoTime()+"@example.test","qa-only-password"),20,TimeUnit.SECONDS);
        String member=GroupStore.uid(); Tasks.await(GroupStore.join(activeCode,member,"일반 멤버"),20,TimeUnit.SECONDS);
        try(ActivityScenario<GroupActivity> screen=ActivityScenario.launch(GroupActivity.class)) {
            waitFor(screen,"그룹 열기"); screen.onActivity(a->tap(a,"그룹 열기"));
            waitFor(screen,"전체"); screen.onActivity(a->tap(a,"전체"));
            waitFor(screen,"그룹장이 등록한 과제");
            screen.onActivity(a->{View root=a.getWindow().getDecorView();assertNull(find(root,"그룹 수행평가 등록"));assertNull(find(root,"수정"));assertNull(find(root,"삭제"));assertNull(find(root,"완료로 변경"));capture(a,"qa-group-member");});
            screen.onActivity(a->tap(a,"멤버"));
            waitFor(screen,"일반 멤버 (나)");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a->{
                View root=a.getWindow().getDecorView();
                assertNotNull(find(root,"관리자"));
                assertNull(find(root,"내보내기"));
                capture(a,"qa-group-users");
                tap(a,"설정");
            });
            waitFor(screen,"표시 이름 변경");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a->{
                View root=a.getWindow().getDecorView();
                assertNull(find(root,"그룹 이름 변경"));
                assertNotNull(find(root,"그룹 탈퇴"));
                capture(a,"qa-group-settings");
            });
            Tasks.await(GroupStore.rename(group,member,"새 이름",false),10,TimeUnit.SECONDS);
            waitFor(screen,"새 이름");
            try { Tasks.await(GroupStore.rename(group,member,"그룹 이름",true),10,TimeUnit.SECONDS);fail("Member rename allowed"); }
            catch(java.util.concurrent.ExecutionException expected) { }
            try { Tasks.await(GroupStore.saveAssignment(group,"other",task,member),10,TimeUnit.SECONDS);fail("Member creation allowed"); }
            catch(java.util.concurrent.ExecutionException expected) { }
            try { Tasks.await(GroupStore.deleteAssignment(group,"qa-task",member),10,TimeUnit.SECONDS);fail("Member deletion allowed"); }
            catch(java.util.concurrent.ExecutionException expected) { }
            assertTrue(Tasks.await(GroupStore.group(group).collection("assignments").document("qa-task").get(Source.SERVER),10,TimeUnit.SECONDS).exists());
        }
    }
}
