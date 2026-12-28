package com.reportcalendar.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Calendar navigation is local: no query or write on day selection. */
final class GroupCalendar extends LinearLayout {
    interface Navigation {
        void select(long day, boolean filter);
    }

    GroupCalendar(Context context, long selection, Map<Integer, Integer> counts, Map<Integer,Integer> pending, Navigation navigation) {
        super(context);
        setOrientation(VERTICAL);
        setBackground(shape(R.color.surface_primary, 20));
        setPadding(dp(4), dp(4), dp(4), dp(6));

        Calendar day = day(selection);
        day.set(Calendar.DAY_OF_MONTH, 1);
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(arrow(R.drawable.ic_chevron_left, "이전 달", () -> move(selection, -1, navigation)), dp(48), dp(48));
        TextView title = label(new SimpleDateFormat("yyyy년 M월", Locale.KOREAN).format(day.getTime()), 17, R.color.text_primary);
        title.setMinimumHeight(dp(48));
        title.setContentDescription(title.getText() + ", 날짜로 바로 이동");
        title.setFocusable(true);
        title.setCompoundDrawablesWithIntrinsicBounds(0,0,R.drawable.ic_expand_more_outline,0);
        title.setOnClickListener(v -> {
            Calendar chosen = day(selection);
            new android.app.DatePickerDialog(context, (picker, y, m, d) -> {
                chosen.set(y,m,d);
                navigation.select(chosen.getTimeInMillis(), true);
            }, chosen.get(Calendar.YEAR), chosen.get(Calendar.MONTH), chosen.get(Calendar.DATE)).show();
        });
        header.addView(title, new LayoutParams(0, -2, 1));
        header.addView(arrow(R.drawable.ic_chevron_right, "다음 달", () -> move(selection, 1, navigation)), dp(48), dp(48));
        addView(header);

        LinearLayout names = new LinearLayout(context);
        for (int i = 0; i < 7; i++) {
            TextView weekday = label("일월화수목금토".substring(i, i+1), 12,
                i == 0 ? R.color.calendar_holiday : i == 6 ? R.color.calendar_saturday : R.color.text_secondary);
            weekday.setPadding(0, dp(2), 0, dp(4));
            names.addView(weekday, new LayoutParams(0, -2, 1));
        }
        addView(names);
        int month = day.get(Calendar.MONTH);
        int offset = day.get(Calendar.DAY_OF_WEEK) - 1;
        int weeks = (offset + day.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        day.add(Calendar.DATE, -offset);
        int today = key(day(System.currentTimeMillis())), selected = key(day(selection));
        SimpleDateFormat spoken = new SimpleDateFormat("M월 d일 E요일", Locale.KOREAN);
        for (int week = 0; week < weeks; week++) {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int col = 0; col < 7; col++) {
                int key = key(day);
                int count = counts.containsKey(key) ? counts.get(key) : 0;
                boolean current = month == day.get(Calendar.MONTH);
                HolidayInfo holiday = HolidayInfo.forDay(day);
                int color = !current ? R.color.calendar_muted : col == 0 || holiday != null ? R.color.calendar_holiday
                    : col == 6 ? R.color.calendar_saturday : R.color.text_primary;
                LinearLayout cell = new LinearLayout(context);
                cell.setOrientation(VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setMinimumHeight(dp(48));
                TextView number = label(String.valueOf(day.get(Calendar.DATE)), 14, color);
                number.setMinimumHeight(dp(29));
                if (selected == key) {
                    number.setTextColor(Color.WHITE);
                    number.setBackground(shape(R.color.planner_accent, 16));
                } else if (today == key || (holiday != null && current)) {
                    number.setBackground(shape(today == key ? R.color.lavender : R.color.holiday_soft, 16));
                }
                number.setSingleLine(true);
                if (android.os.Build.VERSION.SDK_INT >= 26) number.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                cell.addView(number, dp(32), dp(32));
                int left = pending.containsKey(key) ? pending.get(key) : 0;
                if (count > 0 && left == 0) {
                    ImageView check = new ImageView(context);
                    check.setImageResource(R.drawable.ic_check_circle_outline);
                    check.setColorFilter(getContext().getColor(R.color.planner_done));
                    cell.addView(check,dp(16),dp(16));
                } else {
                View dot = new View(context);
                dot.setBackground(shape(R.color.planner_accent, 3));
                dot.setVisibility(count > 0 ? VISIBLE : INVISIBLE);
                LayoutParams dotParams = new LayoutParams(dp(5), dp(5));
                dotParams.topMargin = dp(2);
                cell.addView(dot, dotParams);
                }
                cell.setContentDescription((today == key ? "오늘, " : "") + spoken.format(day.getTime())
                    + (holiday == null ? "" : ", " + holiday.shortName) + ", 과제 " + count + "개 중 " + left + "개 남음");
                cell.setSelected(key == selected);
                cell.setFocusable(true);
                long time = day.getTimeInMillis();
                cell.setOnClickListener(v -> navigation.select(time, true));
                row.addView(cell, new LayoutParams(0, -2, 1));
                day.add(Calendar.DATE, 1);
            }
            addView(row);
        }
    }

    static Calendar day(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    static int key(Calendar c) {
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DATE);
    }

    private void move(long selection, int delta, Navigation navigation) {
        Calendar month = day(selection);
        month.set(Calendar.DATE, 1);
        month.add(Calendar.MONTH, delta);
        navigation.select(month.getTimeInMillis(), false);
    }

    private ImageButton arrow(int icon, String name, Runnable action) {
        ImageButton button = new ImageButton(getContext());
        button.setContentDescription(name);
        button.setImageResource(icon);
        button.setColorFilter(getContext().getColor(R.color.text_primary));
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(getContext().getColor(color));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(getContext().getColor(color));
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
