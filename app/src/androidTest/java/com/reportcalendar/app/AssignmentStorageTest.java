package com.reportcalendar.app;

import android.content.*;
import android.os.Build;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import android.provider.Settings;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

/** Offline disposable-emulator tests; no production Firebase writes or account creation. */
@RunWith(AndroidJUnit4.class)
public class AssignmentStorageTest {
    private Context context;
    private SharedPreferences prefs;
    private Map<String, ?> before;
    @Before public void setup() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertTrue("Disposable emulator required", Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk"));
        if ("com.reportcalendar.groupqa".equals(context.getPackageName())) {
            assertEquals("demo-report-calendar",FirebaseApp.getInstance().getOptions().getProjectId());
        } else {
            assertEquals(1, Settings.Global.getInt(context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0));
            assertEquals(0, Settings.Global.getInt(context.getContentResolver(), Settings.Global.WIFI_ON, 0));
        }
        prefs = context.getSharedPreferences("report_calendar_native", 0);
        before = new HashMap<>(prefs.getAll());
        prefs.edit().clear().putString("assignments", "[]").commit();
        FirebaseApp.initializeApp(context);
        FirebaseAuth.getInstance().signOut();
    }
    @After public void restore() {
        if (before == null) return;
        SharedPreferences.Editor e = prefs.edit().clear();
        for (Map.Entry<String, ?> item : before.entrySet()) {
            Object v = item.getValue(); String k = item.getKey();
            if (v instanceof String) e.putString(k, (String)v);
            else if (v instanceof Integer) e.putInt(k, (Integer)v);
            else if (v instanceof Long) e.putLong(k, (Long)v);
            else if (v instanceof Boolean) e.putBoolean(k, (Boolean)v);
            else if (v instanceof Float) e.putFloat(k, (Float)v);
            else if (v instanceof Set) e.putStringSet(k, (Set<String>)v);
        }
        assertTrue(e.commit());
        assertEquals(before, prefs.getAll());
    }
    private Object field(Object target, String name) {
        try { Field f=target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private void call(Object target, String name) {
        try { Method m=target.getClass().getDeclaredMethod(name); m.setAccessible(true); m.invoke(target); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private JSONArray saved() {
        try { return new JSONArray(prefs.getString("assignments", "[]")); }
        catch (JSONException e) { throw new AssertionError(e); }
    }
    private JSONObject queue() {
        try { return new JSONObject(prefs.getString("assignment_public_outbox", "{}")); }
        catch (JSONException e) { throw new AssertionError(e); }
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
    private void fill(MainActivity a) {
        ((EditText)field(a,"titleInput")).setText("테스트 과제");
        ((EditText)field(a,"subjectInput")).setText("통합과학");
        ((Spinner)field(a,"periodSpinner")).setSelection(1);
    }
    private TextView tab(MainActivity a, int index) {
        return ((TextView[]) field(a, "tabs"))[index];
    }

    private void capture(MainActivity a, String name) {
        android.view.View root = a.getWindow().getDecorView();
        android.graphics.Bitmap image = android.graphics.Bitmap.createBitmap(root.getWidth(), root.getHeight(),
            android.graphics.Bitmap.Config.ARGB_8888);
        root.draw(new android.graphics.Canvas(image));
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(
                new java.io.File(context.getExternalFilesDir(null), name + ".png"))) {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        } finally { image.recycle(); }
    }

    @Test public void agendaFiltersAndDateNavigationKeepData() throws Exception {
        Calendar due = Calendar.getInstance();
        due.set(Calendar.HOUR_OF_DAY, 0);
        due.set(Calendar.MINUTE, 0);
        due.set(Calendar.SECOND, 0);
        due.set(Calendar.MILLISECOND, 0);
        JSONArray tasks = new JSONArray();
        String[] names = {"영어 발표 준비", "실험 보고서 제출", "함수 그래프 그리기", "독서 감상문", "우리 동네 지도 만들기"};
        String[] subjects = {"영어", "과학", "수학", "국어", "사회"};
        int[] offsets = {0, 0, 1, 0, 3};
        for (int i = 0; i < names.length; i++) {
            Calendar day = (Calendar) due.clone();
            day.add(Calendar.DATE, offsets[i]);
            tasks.put(new JSONObject().put("id", "sample" + i).put("title", names[i])
                .put("subject", subjects[i]).put("period", (i + 1) + "교시")
                .put("dueMillis", day.getTimeInMillis()).put("complete", i == 3));
        }
        prefs.edit().putString("assignments", tasks.toString()).commit();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                assertTrue(tab(a, 0).isSelected());
                assertEquals(names[0], ((TextView)field(a, "nearestText")).getText().toString());
                capture(a, "04-home");
                TextView[] filters = (TextView[])field(a, "filters");
                filters[2].performClick();
                assertEquals(1, ((LinearLayout)field(a, "weekList")).getChildCount());
                filters[1].performClick();
                assertEquals(4, ((LinearLayout)field(a, "weekList")).getChildCount());
                ((android.view.ViewGroup)field(a, "weekStrip")).getChildAt(due.get(Calendar.DAY_OF_WEEK)-1).performClick();
                assertTrue(tab(a, 1).isSelected());
                assertEquals(4, ((LinearLayout)field(a,"dayAgenda")).getChildCount());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                capture(a, "05-month");
                tab(a, 2).performClick();
                fill(a);
                ((EditText)field(a, "titleInput")).setText("실험 결과 발표");
            });
            screen.recreate();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                assertTrue(((LinearLayout)field(a, "formActions")).isShown());
                capture(a, "06-form");
                call(a, "leavePage");
                assertTrue(tab(a, 1).isSelected());
                assertEquals("이어쓰기", tab(a, 2).getText().toString());
                tab(a, 4).performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                capture(a, "07-reminders");
                tab(a, 2).performClick();
                assertEquals("실험 결과 발표", ((EditText)field(a, "titleInput")).getText().toString());
            });
        }
        assertEquals(tasks.toString(), saved().toString());
    }

    @Test public void quickCompletionUndoAndDateShortcuts() throws Exception {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                tab(a, 2).performClick();
                fill(a);
                ((TextView[])field(a, "quickDates"))[1].performClick();
                assertTrue(((TextView[])field(a, "quickDates"))[1].isSelected());
                call(a, "saveAssignmentFromForm");
            });
            awaitWrite(screen);
            screen.onActivity(a -> {
                assertEquals(1,saved().length());
                Calendar target = Calendar.getInstance();
                target.add(Calendar.DATE,1);
                assertEquals(GroupCalendar.key(target),GroupCalendar.key(GroupCalendar.day(saved().optJSONObject(0).optLong("dueMillis"))));
                LinearLayout item=(LinearLayout)((LinearLayout)field(a,"weekList")).getChildAt(0);
                item.getChildAt(item.getChildCount()-1).performClick();
            });
            awaitWrite(screen);
            screen.onActivity(a -> {
                assertTrue(saved().optJSONObject(0).optBoolean("complete"));
                ((Button)field(a,"undoButton")).performClick();
            });
            awaitWrite(screen);
            screen.onActivity(a -> {
                Calendar target = Calendar.getInstance(); target.add(Calendar.DATE,1);
                assertFalse(saved().optJSONObject(0).optBoolean("complete"));
                assertEquals(1,saved().length());
                assertEquals(0,queue().length());
                tab(a,1).performClick();
                try {
                    Method select=MainActivity.class.getDeclaredMethod("selectDay",Calendar.class);
                    select.setAccessible(true);
                    select.invoke(a,GroupCalendar.day(target.getTimeInMillis()));
                } catch(Exception e){throw new AssertionError(e);}
                tab(a,2).performClick();
                assertEquals(GroupCalendar.key(target),GroupCalendar.key((Calendar)field(a,"selectedDueDate")));
            });
        }
    }

    @Test public void narrowCalendarWithLargerText() throws Exception {
        // Keep display changes local to this test window.
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                a.getWindow().setLayout(Math.round(320*a.getResources().getDisplayMetrics().density),-1);
                Calendar christmas = GroupCalendar.day(System.currentTimeMillis());
                christmas.set(Calendar.MONTH,Calendar.DECEMBER);
                christmas.set(Calendar.DAY_OF_MONTH,25);
                try {
                    Method m=MainActivity.class.getDeclaredMethod("selectDay",Calendar.class);
                    m.setAccessible(true);
                    m.invoke(a,christmas);
                } catch(Exception e){throw new AssertionError(e);}
                tab(a,1).performClick();
                enlargeText(a.getWindow().getDecorView(),1.3f/a.getResources().getConfiguration().fontScale);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> {
                LinearLayout grid=(LinearLayout)field(a,"calendarGrid");
                assertEquals(320,Math.round(a.getWindow().getDecorView().getWidth()/a.getResources().getDisplayMetrics().density));
                boolean seen=false;
                for(int week=1;week<grid.getChildCount();week++){
                    LinearLayout days=(LinearLayout)grid.getChildAt(week);
                    assertEquals(7,days.getChildCount());
                    for(int i=0;i<7;i++){
                    LinearLayout cell=(LinearLayout)days.getChildAt(i);
                    assertTrue(Math.abs(cell.getWidth()-days.getWidth()/7)<=1);
                    assertEquals(days.getHeight(),cell.getHeight());
                    assertTrue(cell.getHeight()>=Math.round(60*a.getResources().getDisplayMetrics().density));
                    assertEquals(cell.getChildAt(0).getWidth(),cell.getChildAt(0).getHeight());
                    assertTrue(cell.getRight()<=grid.getWidth());
                    if(cell.getChildCount()>1 && cell.getChildAt(1) instanceof TextView){
                        TextView name=(TextView)cell.getChildAt(1);
                        if("성탄절".contentEquals(name.getText())) {
                            seen=true;
                            assertEquals(9f*1.3f,name.getTextSize()/a.getResources().getDisplayMetrics().density,0.6f);
                            assertEquals(3,name.getLayout().getLineEnd(name.getLineCount()-1));
                            assertTrue(name.getLayout().getHeight()<=name.getHeight());
                        }
                    }
                }
                }
                assertTrue(seen);
                capture(a,"calendar-320");
            });
        }
    }

    private void enlargeText(android.view.View view,float factor) {
        if(view instanceof TextView) {
            TextView label=(TextView)view;
            if(Build.VERSION.SDK_INT>=26) label.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,label.getTextSize()*factor);
        } else if(view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) enlargeText(group.getChildAt(i),factor);
        }
    }

    @Test public void searchIncludesDetailsAndCompletedTasks() throws Exception {
        JSONArray data = new JSONArray();
        data.put(new JSONObject().put("id","one").put("title","실험").put("subject","과학").put("detail","A4 준비").put("complete",true));
        data.put(new JSONObject().put("id","two").put("title","회화").put("subject","영어"));
        prefs.edit().putString("assignments",data.toString()).commit();
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            android.app.Dialog[] dialog = new android.app.Dialog[1];
            EditText[] query = new EditText[1];
            TextView[] count = new TextView[1];
            screen.onActivity(a -> {
                try {
                    Method open=MainActivity.class.getDeclaredMethod("openSearch");
                    open.setAccessible(true);
                    dialog[0]=(android.app.Dialog)open.invoke(a);
                    android.view.ViewGroup root=dialog[0].findViewById(android.R.id.content);
                    LinearLayout screenRoot=(LinearLayout)root.getChildAt(0);
                    query[0]=(EditText)((LinearLayout)screenRoot.getChildAt(0)).getChildAt(1);
                    count[0]=(TextView)screenRoot.getChildAt(1);
                } catch(Exception e){throw new AssertionError(e);}
            });
            for(String term:new String[]{"a4","영어","실험","없는 과제",""}) {
                screen.onActivity(a -> query[0].setText(term));
                Thread.sleep(300);
                screen.onActivity(a -> assertTrue(count[0].getText().toString().contains(
                    term.isEmpty() ? "2개" : term.equals("없는 과제") ? "결과가 없어요" : "1개")));
            }
            screen.onActivity(a -> dialog[0].dismiss());
            assertEquals(data.toString(),saved().toString());
        }
    }

    @Test public void legacyJsonDefaultsToPrivateAndNeverQueues() throws Exception {
        prefs.edit().putString("assignments", "[{\"id\":\"legacy\",\"title\":\"기존 과제\",\"photos\":[\"content://local/photo\"]}]").commit();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                Object item=((List<?>)field(a,"assignments")).get(0);
                assertEquals(1, ((List<?>)field(item,"photos")).size());
                assertEquals(0, queue().length());
            });
        }
        assertEquals("legacy", saved().getJSONObject(0).getString("id"));
    }
    @Test public void privateRegistrationIsLocalOnly() throws Exception {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> { fill(a); call(a,"saveAssignmentFromForm"); });
            awaitWrite(screen);
        }
        assertEquals(1, saved().length());
        assertEquals("private", saved().getJSONObject(0).getString("visibility"));
        assertEquals("통합과학", saved().getJSONObject(0).getString("subject"));
        assertEquals("1교시", saved().getJSONObject(0).getString("period"));
        assertEquals(0, queue().length());
    }
    // Stream 50 MP PNGs one scanline at a time so the fixture itself never allocates a full bitmap.
    private void chunk(DataOutputStream out, String type, byte[] bytes) throws IOException {
        byte[] tag = type.getBytes("US-ASCII");
        CRC32 crc = new CRC32(); crc.update(tag); crc.update(bytes);
        out.writeInt(bytes.length); out.write(tag); out.write(bytes); out.writeInt((int)crc.getValue());
    }
    private void largePng(Uri uri, int shade) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] row = new byte[8193];
        Arrays.fill(row,1,row.length,(byte)shade);
        try (DeflaterOutputStream stream = new DeflaterOutputStream(compressed)) {
            for (int y=0;y<6144;y++) stream.write(row);
        }
        try (DataOutputStream out = new DataOutputStream(context.getContentResolver().openOutputStream(uri))) {
            out.writeLong(0x89504e470d0a1a0aL);
            chunk(out,"IHDR",java.nio.ByteBuffer.allocate(13).putInt(8192).putInt(6144).put((byte)8).array());
            chunk(out,"IDAT",compressed.toByteArray());
            chunk(out,"IEND",new byte[0]);
        }
    }
    @Test public void severalLargeImagesUseBoundedPreviews() throws Exception {
        Assume.assumeTrue("com.reportcalendar.groupqa".equals(context.getPackageName()) && Build.VERSION.SDK_INT >= 29);
        List<Uri> originals = new ArrayList<>();
        List<ImageView> images = new ArrayList<>();
        ContentResolver resolver = context.getContentResolver();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            for (int i=0;i<3;i++) {
                ContentValues meta = new ContentValues();
                meta.put(MediaStore.Images.Media.DISPLAY_NAME,"qa-"+System.nanoTime()+".png");
                meta.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
                Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,meta);
                assertNotNull(uri); originals.add(uri);
                largePng(uri,40+i*60);
            }
            screen.onActivity(a -> {
                tab(a,2).performClick();
                ((List<Uri>)field(a,"selectedPhotos")).addAll(originals);
                call(a,"refreshPhotoPreview");
                LinearLayout previews = (LinearLayout)field(a,"photoPreviewList");
                ArrayList<String> values = new ArrayList<>();
                for (int i=0;i<3;i++) {
                    images.add((ImageView)((FrameLayout)previews.getChildAt(i)).getChildAt(0));
                    values.add(originals.get(i).toString());
                }
                try {
                    Method detail=MainActivity.class.getDeclaredMethod("detailPhotos",List.class);
                    detail.setAccessible(true);
                    HorizontalScrollView strip=(HorizontalScrollView)detail.invoke(a,values);
                    LinearLayout photos=(LinearLayout)strip.getChildAt(0);
                    for(int i=0;i<3;i++) images.add((ImageView)photos.getChildAt(i));
                } catch(Exception e) {throw new AssertionError(e);}
            });
            int[] loaded={0};
            for(int attempt=0;attempt<300 && loaded[0]<6;attempt++) {
                Thread.sleep(100);
                screen.onActivity(a->{
                    loaded[0]=0;
                    for(ImageView image:images) if(image.getDrawable() instanceof BitmapDrawable) {
                        Bitmap bitmap=((BitmapDrawable)image.getDrawable()).getBitmap();
                        assertTrue(bitmap.getWidth()<=512 && bitmap.getHeight()<=512);
                        assertEquals(bitmap.getWidth()*3,bitmap.getHeight()*4);
                        loaded[0]++;
                    }
                });
            }
            assertEquals(6,loaded[0]);
            screen.onActivity(a->{
                LinearLayout previews=(LinearLayout)field(a,"photoPreviewList");
                ((FrameLayout)previews.getChildAt(1)).getChildAt(1).performClick();
                assertEquals(Arrays.asList(originals.get(0),originals.get(2)),field(a,"selectedPhotos"));
            });
            try (InputStream original = resolver.openInputStream(originals.get(1))) { assertNotNull(original); }
        } finally {
            for (Uri uri : originals) resolver.delete(uri,null,null);
        }
    }
    @Test public void untouchedCalendarDateIsNotADraftAfterRotation() {
        Calendar target=GroupCalendar.day(System.currentTimeMillis());
        target.add(Calendar.DATE,10);
        try (ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a->{
                tab(a,1).performClick();
                try {
                    Method select=MainActivity.class.getDeclaredMethod("selectDay",Calendar.class);
                    select.setAccessible(true); select.invoke(a,target);
                } catch (Exception e) { throw new AssertionError(e); }
                tab(a,2).performClick();
                assertEquals(target.getTimeInMillis(),((Calendar)field(a,"selectedDueDate")).getTimeInMillis());
            });
            screen.recreate();
            screen.onActivity(a->{
                call(a,"leavePage");
                assertEquals("등록",tab(a,2).getText().toString());
                tab(a,2).performClick();
                ((TextView[])field(a,"quickDates"))[0].performClick();
            });
            screen.recreate();
            screen.onActivity(a->{
                call(a,"leavePage");
                assertEquals("이어쓰기",tab(a,2).getText().toString());
                assertEquals(0,saved().length());
            });
        }
    }
    @Test public void eighthPeriodSurvivesRecreationAndLocalSave() throws Exception {
        try (ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a->{
                tab(a,2).performClick(); fill(a);
                Spinner periods = (Spinner)field(a,"periodSpinner");
                assertEquals(11,periods.getCount());
                periods.setSelection(8);
            });
            screen.recreate();
            screen.onActivity(a->call(a,"saveAssignmentFromForm"));
            awaitWrite(screen);
            assertEquals("8교시",saved().getJSONObject(0).getString("period"));
            assertEquals(0,queue().length());
        }
    }
    @Test public void blankSubjectRequiresTyping() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                tab(a, 2).performClick();
                fill(a);
                EditText subject = (EditText)field(a,"subjectInput");
                assertTrue(subject.isShown());
                subject.setText("   ");
                call(a,"saveAssignmentFromForm");
                assertNotNull(subject.getError());
                assertEquals(0, saved().length());
            });
        }
    }
    @Test public void feedbackOpensEmailWithoutPersonalData() {
        android.content.Intent mail = MainActivity.feedbackIntent();
        assertEquals(android.content.Intent.ACTION_SENDTO, mail.getAction());
        assertTrue(mail.getDataString().startsWith("mailto:assssupport@gmail.com?"));
        assertArrayEquals(new String[]{"assssupport@gmail.com"},mail.getStringArrayExtra(android.content.Intent.EXTRA_EMAIL));
        assertFalse(mail.hasExtra(android.content.Intent.EXTRA_STREAM));
        assertNull(mail.getClipData());
    }

    @Test public void personalRegistrationHasNoSharingControls() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                tab(a,2).performClick();
                LinearLayout form=(LinearLayout)field(a,"formBody");
                ArrayList<android.view.View> matches=new ArrayList<>();
                form.findViewsWithText(matches,"공개 범위",android.view.View.FIND_VIEWS_WITH_TEXT);
                assertTrue(matches.isEmpty());
                form.findViewsWithText(matches,"비공개로 전환",android.view.View.FIND_VIEWS_WITH_TEXT);
                form.findViewsWithText(matches,"공개",android.view.View.FIND_VIEWS_WITH_TEXT);
                assertTrue(matches.isEmpty());
                assertTrue(((EditText)field(a,"detailInput")).isShown());
            });
        }
    }
    @Test public void rotationKeepsPersonalDraftLocal() throws Exception {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> { tab(a,2).performClick(); fill(a); });
            screen.recreate();
            screen.onActivity(a -> {
                assertEquals("통합과학", ((EditText)field(a,"subjectInput")).getText().toString());
                assertEquals("테스트 과제", ((EditText)field(a,"titleInput")).getText().toString());
                call(a,"saveAssignmentFromForm");
            });
            awaitWrite(screen);
            assertEquals("private",saved().getJSONObject(0).getString("visibility"));
            assertEquals(0,queue().length());
        }
    }
    @Test public void retiredPublicTasksStayEditableAndQueueOnlyOwnedDeletes() throws Exception {
        JSONArray tasks = new JSONArray();
        for (String id : Arrays.asList("mine","cloud-other")) {
            tasks.put(new JSONObject().put("id",id).put("cloudId",id.equals("mine")?"own":"other")
                .put("ownerUid",id.equals("mine")?"alice":"bob").put("visibility","public")
                .put("title","원본").put("period","1교시").put("subject","과학").put("complete",true)
                .put("dueMillis",1234567890L).put("photos",new JSONArray().put("content://local/photo")));
        }
        JSONObject out = new JSONObject().put("pending",new JSONObject().put("ownerUid","alice")
            .put("delete",false).put("data",new JSONObject().put("title","민감한 내용")));
        prefs.edit().putString("assignments",tasks.toString()).putString("assignment_public_outbox",out.toString()).commit();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            String migrated = saved().toString(), pending = queue().toString();
            screen.recreate();
            assertEquals(migrated,saved().toString());
            assertEquals(pending,queue().toString());
            assertEquals(2,saved().length());
            assertEquals(2,queue().length());
            for (String key : Arrays.asList("own","pending")) {
                assertTrue(queue().getJSONObject(key).getBoolean("delete"));
                assertFalse(queue().getJSONObject(key).has("data"));
            }
            for (int i=0;i<2;i++) {
                JSONObject local=saved().getJSONObject(i);
                assertEquals("",local.getString("cloudId"));
                assertEquals("",local.getString("ownerUid"));
                assertEquals("private",local.getString("visibility"));
                assertEquals("원본",local.getString("title"));
                assertEquals(1234567890L,local.getLong("dueMillis"));
                assertTrue(local.getBoolean("complete"));
                assertEquals("content://local/photo",local.getJSONArray("photos").getString(0));
            }
            screen.onActivity(a -> {
                try {
                    Object other=((List<?>)field(a,"assignments")).get(1);
                    Method toggle=MainActivity.class.getDeclaredMethod("toggleCompletion",other.getClass(),boolean.class);
                    toggle.setAccessible(true); toggle.invoke(a,other,false);
                } catch(Exception e) {throw new AssertionError(e);}
            });
            awaitWrite(screen);
            screen.onActivity(a -> {
                try {
                    Object other=((List<?>)field(a,"assignments")).get(1);
                    assertFalse(saved().getJSONObject(1).getBoolean("complete"));
                    Method edit=MainActivity.class.getDeclaredMethod("editAssignment",other.getClass());
                    edit.setAccessible(true); edit.invoke(a,other);
                    fill(a); call(a,"saveAssignmentFromForm");

                } catch(Exception e) {throw new AssertionError(e);}
            });
            awaitWrite(screen);
            assertEquals("테스트 과제",saved().getJSONObject(1).getString("title"));
            assertEquals(pending,queue().toString());
        }
    }

    @Test public void damagedMiddleItemRequiresRecoveryAndPreservesRaw() throws Exception {
        String raw = "[{\"id\":\"a\",\"title\":\"첫째\"},42,{\"id\":\"b\",\"title\":\"둘째\"}]";
        prefs.edit().putString("assignments",raw).commit();
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                assertTrue((boolean)field(a,"damaged"));
                assertEquals(2,((List<?>)field(a,"assignments")).size());
                assertFalse(PersonalCalendar.save(prefs,"","[]"));
                assertEquals(raw,prefs.getString("assignments",""));
                assertTrue(PersonalCalendar.recover(prefs,"",PersonalCalendar.read(prefs,"")));
                assertEquals(2,saved().length());
                assertTrue(prefs.getAll().containsValue(raw));
            });
        }
    }
    @Test public void actualScreenKeepsFormAndControlsReachable() throws Exception {
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                tab(a,2).performClick(); fill(a);
                EditText title = (EditText)field(a,"titleInput");
                title.setText("통합과학 실험 준비물과 발표 보고서 제출 날짜에 관한 아주 긴 제목");
                title.requestFocus();
                title.post(() -> a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(title,0));
            });
            Thread.sleep(900);
            screen.onActivity(a -> {
                Button save=(Button)field(a,"formSaveButton");
                android.graphics.Rect visible = new android.graphics.Rect();
                assertTrue(save.getGlobalVisibleRect(visible));
                assertEquals(save.getHeight(),visible.height());
                assertTrue(visible.height() >= 48*a.getResources().getDisplayMetrics().density);
                for (TextView chip : (TextView[])field(a,"quickDates")) assertEquals(1,chip.getLineCount());
                capture(a,"large-form");
                call(a,"leavePage");
            });
            Thread.sleep(600);
            screen.onActivity(a-> {
                TextView resume = tab(a,2);
                assertEquals("수행평가 이어쓰기",resume.getContentDescription());
                assertTrue(resume.isShown());
                assertEquals(0,resume.getLayout().getEllipsisCount(0));
                android.view.ViewGroup strip = (android.view.ViewGroup)field(a,"weekStrip");
                assertEquals(7, strip.getChildCount());
                for(int i=0;i<7;i++) {
                    android.view.View day = strip.getChildAt(i);
                    float min = 48 * a.getResources().getDisplayMetrics().density;
                    assertTrue(day.getWidth() >= min && day.getHeight() >= min);
                    assertTrue(day.getLeft() >= 0 && day.getRight() <= strip.getWidth());
                    assertTrue(day.getBottom() <= strip.getHeight());
                }
                capture(a,"large-home");
                resume.performClick();
                assertTrue(((EditText)field(a,"titleInput")).getText().length()>25);
            });
        }
    }

    @Test public void unknownPeriodAndThreeHundredRows() throws Exception {
        JSONArray tasks = new JSONArray();
        for (int i=0;i<300;i++) tasks.put(new JSONObject().put("id","bulk"+i).put("title","기존"+i).put("dueMillis",System.currentTimeMillis()));
        prefs.edit().putString("assignments",tasks.toString()).commit();
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            long start = android.os.SystemClock.elapsedRealtime();
            screen.onActivity(a -> {
                assertTrue(((LinearLayout)field(a,"weekList")).getChildCount()<=31);
                tab(a,2).performClick(); fill(a);
                ((Spinner)field(a,"periodSpinner")).setSelection(9);
                call(a,"saveAssignmentFromForm");
            });
            awaitWrite(screen);
            android.util.Log.i("PlannerQA","300 rows: form + save + refresh "+(android.os.SystemClock.elapsedRealtime()-start)+" ms");
            assertEquals("미정",saved().getJSONObject(300).getString("period"));
            screen.onActivity(a -> {
                Object task=((List<?>)field(a,"assignments")).get(300);
                try {
                    Method edit=MainActivity.class.getDeclaredMethod("editAssignment",task.getClass());
                    edit.setAccessible(true); edit.invoke(a,task);
                    assertEquals("미정",((Spinner)field(a,"periodSpinner")).getSelectedItem());
                } catch(Exception e) {throw new AssertionError(e);}
            });
        }
    }
}
