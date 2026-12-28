package com.reportcalendar.app;

import android.content.Context;
import java.util.Arrays;

final class Periods {
    static int index(Context context, String value) {
        return Math.max(0, Arrays.asList(context.getResources().getStringArray(R.array.assignment_periods)).indexOf(value));
    }
    static int order(String period) {
        if ("미정".equals(period)) return 100;
        if ("기타".equals(period)) return 101;
        try { return Integer.parseInt(period.replace("교시","")); }
        catch (RuntimeException ignored) { return 102; }
    }
}
