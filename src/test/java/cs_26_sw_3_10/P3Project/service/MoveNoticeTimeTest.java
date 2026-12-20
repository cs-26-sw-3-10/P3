package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

/** Hvornår patienten får SMS om en flyttet aftale. */
class MoveNoticeTimeTest {

    private static final Instant NOON = at("2026-12-16T12:00");

    @Test
    void waitsUntilAfterClosingTime() {
        assertEquals(at("2026-12-16T18:00"), notice(NOON, "2026-12-18T10:00", "2026-12-21T10:00"));
    }

    @Test
    void isSentAtOnceWhenTheOldOrNewTimeIsToday() {
        assertEquals(NOON, notice(NOON, "2026-12-16T15:00", "2026-12-21T10:00"));
        assertEquals(NOON, notice(NOON, "2026-12-18T10:00", "2026-12-16T15:00"));
    }

    @Test
    void isSentAtOnceAfterClosingTime() {
        Instant evening = at("2026-12-16T19:30");
        assertEquals(evening, notice(evening, "2026-12-18T10:00", "2026-12-21T10:00"));
    }

    @Test
    void isNotSentWhenMovedBackOrToThePast() {
        assertNull(notice(NOON, "2026-12-18T10:00", "2026-12-18T10:00"));
        assertNull(notice(NOON, "2026-12-18T10:00", "2026-12-15T10:00"));
    }

    // Kl. 18 er dansk tid, også når der er sommertid
    @Test
    void usesDanishTimeInSummer() {
        assertEquals(Instant.parse("2026-07-01T16:00:00Z"),
            notice(at("2026-07-01T12:00"), "2026-07-03T10:00", "2026-07-06T10:00"));
    }

    private static Instant notice(Instant now, String known, String newStart) {
        return AppointmentService.moveNoticeTime(now, at(known), at(newStart));
    }

    private static Instant at(String danishTime) {
        return LocalDateTime.parse(danishTime).atZone(AppointmentService.ZONE).toInstant();
    }
}
