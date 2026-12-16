package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;

/** Teksten om SMS-påmindelsen, som kalenderens sidepanel viser for en aftale. */
class ReminderTextTest {

    @Test
    void sentReminderShowsDanishTime() {
        Appointments a = appointment(true);
        a.reminderStatus = "Sendt";
        a.reminderSentAt = Timestamp.from(Instant.parse("2026-11-30T08:15:00Z"));

        assertEquals("Påmindelse sendt 30. nov. kl. 09:15", text(a, patient(true), "Planlagt"));
    }

    @Test
    void failedReminderIsShown() {
        Appointments a = appointment(true);
        a.reminderStatus = "Fejlet";

        assertEquals("Påmindelsen kunne ikke sendes", text(a, patient(true), "Planlagt"));
    }

    @Test
    void noReminderWhenPatientOrAppointmentHasSaidNo() {
        assertEquals("Ingen SMS-påmindelse", text(appointment(true), patient(false), "Planlagt"));
        assertEquals("Ingen SMS-påmindelse", text(appointment(false), patient(true), "Planlagt"));
    }

    @Test
    void nothingIsShownForCancelledOrNotYetSent() {
        Appointments sent = appointment(true);
        sent.reminderStatus = "Sendt";

        assertNull(text(sent, patient(true), "Aflyst"));
        assertNull(text(appointment(true), patient(true), "Planlagt"));
    }

    @Test
    void waitingAndFailedMoveNoticeIsShown() {
        Appointments a = appointment(true);
        a.startTime = Timestamp.from(Instant.now().plusSeconds(7 * 24 * 3600));
        a.moveNoticeAt = Timestamp.from(Instant.now().minusSeconds(60));
        assertEquals("SMS om flytningen venter på at blive sendt", text(a, patient(true), "Planlagt"));
        assertEquals("Ingen SMS-påmindelse", text(a, patient(false), "Planlagt"));

        a.moveNoticeAt = null;
        a.moveNoticeAttempts = 3;
        assertEquals("SMS om flytningen kunne ikke sendes", text(a, patient(true), "Planlagt"));
    }

    private static String text(Appointments a, Clients c, String status) {
        return AppointmentService.reminderText(a, c, status);
    }

    private static Appointments appointment(boolean notify) {
        Appointments a = new Appointments();
        a.notify = notify;
        return a;
    }

    private static Clients patient(boolean notify) {
        Clients c = new Clients();
        c.notify = notify;
        return c;
    }
}
