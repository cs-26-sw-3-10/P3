package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.Timestamp;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;

/** Telefonnummer og tekst i SMS-påmindelsen (uden database og uden at sende noget). */
class ReminderMessageTest {

    @Test
    void danishNumbersGetCountryCode() {
        assertEquals(4520112233L, AppointmentReminderService.toMsisdn("20112233"));
        assertEquals(4520112233L, AppointmentReminderService.toMsisdn("20 11 22 33"));
        assertEquals(4520112233L, AppointmentReminderService.toMsisdn("+45 20 11 22 33"));
        assertEquals(4520112233L, AppointmentReminderService.toMsisdn("0045 20112233"));
    }

    @Test
    void foreignNumbersNeedCountryCode() {
        assertEquals(46701234567L, AppointmentReminderService.toMsisdn("+46 70 123 45 67"));
    }

    @Test
    void unusableNumbersAreRejected() {
        assertNull(AppointmentReminderService.toMsisdn(null));
        assertNull(AppointmentReminderService.toMsisdn(" "));
        assertNull(AppointmentReminderService.toMsisdn("123456789"));      // 9 cifre uden landekode
        assertNull(AppointmentReminderService.toMsisdn("2011223"));        // for kort
        assertNull(AppointmentReminderService.toMsisdn("+45 123"));        // for kort med landekode
    }

    @Test
    void messageHasFirstNameClinicAndTimeInDanish() {
        AppointmentReminderService service =
            new AppointmentReminderService(null, (msisdn, message, reference) -> { }, "Tinas Klinik", "12 34 56 78");

        String message = service.message(client("Anna Marie Hansen"), appointmentAt("2026-12-07T09:00+01:00[Europe/Copenhagen]"));

        assertEquals("Hej Anna. Husk din tid hos Tinas Klinik mandag den 7. december kl. 09:00. "
            + "Kan du ikke komme, så giv venligst besked på 12 34 56 78.", message);
    }

    @Test
    void moveMessageHasOldAndNewTime() {
        AppointmentReminderService service =
            new AppointmentReminderService(null, (msisdn, message, reference) -> { }, "Tinas Klinik", "12 34 56 78");
        Appointments moved = appointmentAt("2026-12-08T10:30+01:00[Europe/Copenhagen]");
        moved.movedFrom = appointmentAt("2026-12-07T09:00+01:00[Europe/Copenhagen]").startTime;

        assertEquals("Hej Anna. Din tid 7/12 kl. 09:00 hos Tinas Klinik er flyttet til tirsdag den 8. december kl. 10:30. "
            + "Kan du ikke komme, så giv venligst besked på 12 34 56 78.", service.moveMessage(client("Anna Hansen"), moved));
    }

    @Test
    void messageWithoutPhoneOrName() {
        AppointmentReminderService service =
            new AppointmentReminderService(null, (msisdn, message, reference) -> { }, "Tinas Klinik", "");

        String message = service.message(client(" "), appointmentAt("2026-07-01T14:30+02:00[Europe/Copenhagen]"));

        assertEquals("Hej. Husk din tid hos Tinas Klinik onsdag den 1. juli kl. 14:30. "
            + "Kan du ikke komme, så giv venligst besked.", message);
    }

    @Test
    void messageContainsNoHealthInformation() {
        AppointmentReminderService service =
            new AppointmentReminderService(null, (msisdn, message, reference) -> { }, "Tinas Klinik", "");
        Clients client = client("Anna Hansen");
        client.cpr = "1234";

        String message = service.message(client, appointmentAt("2026-12-07T09:00+01:00[Europe/Copenhagen]"));

        assertFalse(message.contains("1234"));
        assertFalse(message.contains("Hansen"));
    }

    private static Clients client(String name) {
        Clients client = new Clients();
        client.name = name;
        return client;
    }

    private static Appointments appointmentAt(String time) {
        Appointments appointment = new Appointments();
        appointment.startTime = Timestamp.from(ZonedDateTime.parse(time).toInstant());
        return appointment;
    }
}
