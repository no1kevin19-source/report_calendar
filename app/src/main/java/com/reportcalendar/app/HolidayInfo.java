package com.reportcalendar.app;

import java.util.Calendar;
import java.util.Locale;

/** The personal and group calendars use the same holiday labels. */
final class HolidayInfo {
    final String shortName;

    private HolidayInfo(String shortName) { this.shortName = shortName; }

    static HolidayInfo forDay(Calendar day) {
        int year = day.get(Calendar.YEAR);
        int month = day.get(Calendar.MONTH) + 1;
        int date = day.get(Calendar.DAY_OF_MONTH);

        if (month == 1 && date == 1) return new HolidayInfo("신정");
        if (month == 3 && date == 1) return new HolidayInfo("삼일절");
        if (year >= 2026 && month == 5 && date == 1) return new HolidayInfo("노동절");
        if (month == 5 && date == 5) return new HolidayInfo("어린이날");
        if (month == 6 && date == 6) return new HolidayInfo("현충일");
        if (year >= 2026 && month == 7 && date == 17) return new HolidayInfo("제헌절");
        if (month == 8 && date == 15) return new HolidayInfo("광복절");
        if (month == 10 && date == 3) return new HolidayInfo("개천절");
        if (month == 10 && date == 9) return new HolidayInfo("한글날");
        if (month == 12 && date == 25) return new HolidayInfo("성탄절");

        String fixedKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, date);
        switch (fixedKey) {
            case "2025-01-28": return new HolidayInfo("설연휴");
            case "2025-01-29": return new HolidayInfo("설날");
            case "2025-01-30": return new HolidayInfo("설연휴");
            case "2025-03-03": return new HolidayInfo("대체");
            case "2025-05-06": return new HolidayInfo("대체");
            case "2025-10-05": return new HolidayInfo("추석연휴");
            case "2025-10-06": return new HolidayInfo("추석");
            case "2025-10-07": return new HolidayInfo("추석연휴");
            case "2025-10-08": return new HolidayInfo("대체");

            case "2026-02-16": return new HolidayInfo("설연휴");
            case "2026-02-17": return new HolidayInfo("설날");
            case "2026-02-18": return new HolidayInfo("설연휴");
            case "2026-03-02": return new HolidayInfo("대체");
            case "2026-05-24": return new HolidayInfo("부처님");
            case "2026-05-25": return new HolidayInfo("대체");
            case "2026-06-03": return new HolidayInfo("지방선거");
            case "2026-08-17": return new HolidayInfo("대체");
            case "2026-09-24": return new HolidayInfo("추석연휴");
            case "2026-09-25": return new HolidayInfo("추석");
            case "2026-09-26": return new HolidayInfo("추석연휴");
            case "2026-10-05": return new HolidayInfo("대체");

            case "2027-02-06": return new HolidayInfo("설연휴");
            case "2027-02-07": return new HolidayInfo("설날");
            case "2027-02-08": return new HolidayInfo("설연휴");
            case "2027-02-09": return new HolidayInfo("대체");
            case "2027-05-03": return new HolidayInfo("대체");
            case "2027-05-13": return new HolidayInfo("부처님");
            case "2027-07-19": return new HolidayInfo("대체");
            case "2027-08-16": return new HolidayInfo("대체");
            case "2027-09-14": return new HolidayInfo("추석연휴");
            case "2027-09-15": return new HolidayInfo("추석");
            case "2027-09-16": return new HolidayInfo("추석연휴");
            case "2027-10-04": return new HolidayInfo("대체");
            case "2027-10-11": return new HolidayInfo("대체");
            case "2027-12-27": return new HolidayInfo("대체");

            // 2028년 날짜는 정부 월력요항이 발표되면 선거일과 대체공휴일을 포함해 다시 대조할 것.
            case "2028-01-25": return new HolidayInfo("설연휴");
            case "2028-01-26": return new HolidayInfo("설날");
            case "2028-01-27": return new HolidayInfo("설연휴");
            case "2028-04-12": return new HolidayInfo("총선");
            case "2028-05-02": return new HolidayInfo("부처님");
            case "2028-10-02": return new HolidayInfo("추석연휴");
            case "2028-10-03": return new HolidayInfo("추석");
            case "2028-10-04": return new HolidayInfo("추석연휴");
            case "2028-10-05": return new HolidayInfo("대체");
            default: return null;
        }
    }
}
