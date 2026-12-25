package com.reportcalendar.app;

import java.util.GregorianCalendar;
import org.junit.Test;
import static org.junit.Assert.*;

public class HolidayInfoTest {
    private String label(int year, int month, int day) {
        HolidayInfo holiday = HolidayInfo.forDay(new GregorianCalendar(year, month - 1, day));
        return holiday == null ? null : holiday.shortName;
    }
    @Test public void fixedHolidaysStartIn2026() {
        assertNull(label(2025,5,1));
        assertNull(label(2025,7,17));
        for (int year = 2026; year <= 2028; year++) {
            assertEquals("노동절",label(year,5,1));
            assertEquals("제헌절",label(year,7,17));
        }
    }
    @Test public void substitutesMatch2027Calendar() {
        assertEquals("대체",label(2027,5,3));
        assertEquals("대체",label(2027,7,19));
        assertEquals("현충일",label(2027,6,6));
        assertNull(label(2027,6,7));
    }
    @Test public void electionIsNotAnnual() {
        assertEquals("총선",label(2028,4,12));
        assertNull(label(2027,4,12));
    }
}
