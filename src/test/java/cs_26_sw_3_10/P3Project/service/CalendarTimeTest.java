package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** Tidspunkterne, som FullCalendar sender til /kalender/aftaler. */
class CalendarTimeTest {

    private static final Instant MONDAY_MIDNIGHT_DK = Instant.parse("2026-12-06T23:00:00Z");

    @Test
    void readsTimeWithZone() {
        assertEquals(MONDAY_MIDNIGHT_DK, AppointmentService.parseCalendarTime("2026-12-07T00:00:00+01:00"));
    }

    @Test
    void timeWithoutZoneIsDanishTime() {
        assertEquals(MONDAY_MIDNIGHT_DK, AppointmentService.parseCalendarTime("2026-12-07T00:00:00"));
        assertEquals(Instant.parse("2026-07-06T22:00:00Z"), AppointmentService.parseCalendarTime("2026-07-07T00:00:00"));
    }

    @Test
    void dateOnlyIsMidnightDanishTime() {
        assertEquals(MONDAY_MIDNIGHT_DK, AppointmentService.parseCalendarTime("2026-12-07"));
    }

    @Test
    void garbageIsRejected() {
        assertThrows(RuntimeException.class, () -> AppointmentService.parseCalendarTime("i morgen"));
    }
}
