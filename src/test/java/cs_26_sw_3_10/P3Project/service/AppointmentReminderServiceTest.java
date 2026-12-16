package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import cs_26_sw_3_10.P3Project.platform.sms.SmsException;
import cs_26_sw_3_10.P3Project.platform.sms.SmsSender;
import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;
import cs_26_sw_3_10.P3Project.support.TestDatabase;

/**
 * Hvilke aftaler der får en SMS-påmindelse, og at den kun sendes én gang. Der sendes ingen
 * rigtige SMS'er: en falsk SmsSender husker blot, hvad der ville være sendt.
 * Hver test får sit eget schema, da påmindelserne findes ud fra tidspunktet lige nu.
 */
@EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
class AppointmentReminderServiceTest {

    private TestDatabase db;
    private final List<Long> sentTo = new CopyOnWriteArrayList<>();
    private static final AppointmentService appointments = new AppointmentService(null);
    private boolean failSending;
    private AppointmentReminderService reminders;

    @BeforeEach
    void setUp() {
        db = TestDatabase.create();
        SmsSender fakeSender = (msisdn, message, reference) -> {
            if (failSending) {
                throw new SmsException("GatewayAPI svarede HTTP 500");
            }
            sentTo.add(msisdn);
        };
        reminders = new AppointmentReminderService(null, fakeSender, "Tinas Klinik", "");
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void onlyDueAppointmentsGetAReminderAndOnlyOnce() throws SQLException {
        UUID anna = patient("Anna", "20112233", true);
        UUID due = appointment(anna, Duration.ofHours(20), "Planlagt", true);
        appointment(anna, Duration.ofHours(30), "Planlagt", true);           // mere end 24 timer til
        appointment(anna, Duration.ofMinutes(30), "Planlagt", true);         // under en time til
        appointment(anna, Duration.ofHours(10), "Aflyst", true);             // aflyst
        appointment(anna, Duration.ofHours(11), "Planlagt", false);          // ingen påmindelse for aftalen
        UUID noConsent = patient("Bo", "30445566", false);
        appointment(noConsent, Duration.ofHours(12), "Planlagt", true);      // patienten har sagt nej

        assertEquals(1, reminders.sendDueReminders());
        assertEquals(List.of(4520112233L), sentTo);
        assertEquals("Sendt", status(due));
        assertTrue(db.queryString("SELECT remindersentat IS NOT NULL FROM \"Appointments\" WHERE id = '" + due + "'")
            .equals("t"));

        assertEquals(0, reminders.sendDueReminders(), "en sendt påmindelse sendes ikke igen");
        assertEquals(1, sentTo.size());
    }

    @Test
    void failedReminderIsRetriedThreeTimesInTotal() throws SQLException {
        UUID anna = patient("Anna", "20112233", true);
        UUID due = appointment(anna, Duration.ofHours(20), "Planlagt", true);
        failSending = true;

        reminders.sendDueReminders();
        assertEquals("Fejlet", status(due));
        assertEquals("1", attempts(due));

        reminders.sendDueReminders();
        reminders.sendDueReminders();
        assertEquals("3", attempts(due));

        failSending = false;
        assertEquals(0, reminders.sendDueReminders(), "efter 3 forsøg prøves der ikke igen");
        assertTrue(sentTo.isEmpty());
    }

    @Test
    void failedReminderIsSentOnTheNextRun() throws SQLException {
        UUID anna = patient("Anna", "20112233", true);
        UUID due = appointment(anna, Duration.ofHours(20), "Planlagt", true);

        failSending = true;
        reminders.sendDueReminders();
        failSending = false;

        assertEquals(1, reminders.sendDueReminders());
        assertEquals("Sendt", status(due));
        assertEquals("2", attempts(due));
    }

    @Test
    void invalidPhoneNumberIsNotRetried() throws SQLException {
        UUID patient = patient("Ingen Mobil", "123456789", true);
        UUID due = appointment(patient, Duration.ofHours(20), "Planlagt", true);

        assertEquals(0, reminders.sendDueReminders());
        assertEquals("Fejlet", status(due));
        assertEquals("3", attempts(due));
        assertTrue(sentTo.isEmpty());
    }

    // ---------------------------------------------------------------- flyttede aftaler

    @Test
    void severalMovesGiveOneSmsAndHoldBackTheReminder() throws SQLException {
        UUID anna = patient("Anna", "20112233", true);
        UUID id = appointment(anna, Duration.ofDays(10), "Planlagt", true);
        String firstTime = movedColumn(id, "starttime");

        move(id, 12);
        move(id, 14);
        assertEquals(firstTime, movedColumn(id, "movedfrom"), "patienten kender stadig kun den første tid");

        // Det er blevet tid til at sende, og aftalen er rykket så tæt på, at påmindelsen også kunne sendes
        noticeIsDue(id);
        startsIn(id, "3 hours");
        assertEquals(0, reminders.sendDueReminders(), "påmindelsen venter på SMS'en om flytningen");
        assertEquals(1, reminders.sendMoveNotices());
        assertEquals(1, sentTo.size());

        assertNull(movedColumn(id, "movenoticeat"));
        assertEquals("Sendt", status(id), "SMS'en om flytningen gælder også som påmindelse");
        assertEquals(0, reminders.sendMoveNotices());
        assertEquals(0, reminders.sendDueReminders());
    }

    @Test
    void moveFarAheadStillGetsAReminderLater() throws SQLException {
        UUID id = appointment(patient("Anna", "20112233", true), Duration.ofDays(10), "Planlagt", true);
        move(id, 12);
        noticeIsDue(id);

        assertEquals(1, reminders.sendMoveNotices());
        assertNull(status(id));

        startsIn(id, "20 hours");
        assertEquals(1, reminders.sendDueReminders());
    }

    @Test
    void noSmsWhenMovedBackCancelledOrWithoutConsent() throws SQLException {
        UUID anna = patient("Anna", "20112233", true);
        UUID movedBack = appointments.book(anna, day(20), LocalTime.of(10, 0), 60).id();
        appointments.move(movedBack, day(23), LocalTime.of(10, 0), 60);
        assertNotNull(movedColumn(movedBack, "movenoticeat"));
        appointments.move(movedBack, day(20), LocalTime.of(10, 0), 60);
        assertNull(movedColumn(movedBack, "movenoticeat"));

        UUID cancelled = appointment(anna, Duration.ofDays(30), "Planlagt", true);
        move(cancelled, 32);
        noticeIsDue(cancelled);
        appointments.setStatus(cancelled, "Aflyst");

        UUID noSms = appointment(patient("Bo", "30445566", false), Duration.ofDays(40), "Planlagt", true);
        move(noSms, 42);
        assertNull(movedColumn(noSms, "movenoticeat"));

        // Fravælger SMS, efter aftalen er flyttet
        UUID clara = patient("Clara", "40445566", true);
        UUID optedOut = appointment(clara, Duration.ofDays(50), "Planlagt", true);
        move(optedOut, 52);
        noticeIsDue(optedOut);
        new PatientService(null).setSmsReminders(clara, false);

        assertEquals(0, reminders.sendMoveNotices());
        assertTrue(sentTo.isEmpty());
    }

    @Test
    void failedMoveNoticeIsTriedThreeTimesAndThenLetsTheReminderThrough() throws SQLException {
        UUID id = appointment(patient("Anna", "20112233", true), Duration.ofDays(10), "Planlagt", true);
        move(id, 12);
        noticeIsDue(id);
        startsIn(id, "3 hours");
        failSending = true;

        reminders.sendMoveNotices();
        assertEquals("1", movedColumn(id, "movenoticeattempts"));
        assertNotNull(movedColumn(id, "movedfrom"));
        reminders.sendMoveNotices();
        reminders.sendMoveNotices();
        assertEquals("3", movedColumn(id, "movenoticeattempts"));
        assertNull(movedColumn(id, "movenoticeat"));

        failSending = false;
        assertEquals(0, reminders.sendMoveNotices());
        assertEquals(1, reminders.sendDueReminders());
    }

    @Test
    void outdatedMoveNoticeIsNotSent() throws SQLException {
        UUID id = appointment(patient("Anna", "20112233", true), Duration.ofDays(10), "Planlagt", true);
        move(id, 12);
        db.execute("UPDATE \"Appointments\" SET movenoticeat = now() - interval '2 days' WHERE id = '" + id + "'");
        startsIn(id, "3 hours");

        assertEquals(0, reminders.sendMoveNotices());
        assertEquals(1, reminders.sendDueReminders(), "en forældet besked holder ikke påmindelsen tilbage");
    }

    // ---------------------------------------------------------------- hjælpemetoder

    private static void move(UUID appointment, int daysAhead) {
        appointments.move(appointment, day(daysAhead), LocalTime.of(10, 0), 60);
    }

    // En dag om så mange dage; er det en søndag, dagen efter
    private static LocalDate day(int daysAhead) {
        LocalDate day = LocalDate.now(AppointmentService.ZONE).plusDays(daysAhead);
        return day.getDayOfWeek() == DayOfWeek.SUNDAY ? day.plusDays(1) : day;
    }

    private void noticeIsDue(UUID appointment) throws SQLException {
        db.execute("UPDATE \"Appointments\" SET movenoticeat = now() - interval '1 minute' WHERE id = '" + appointment + "'");
    }

    private void startsIn(UUID appointment, String interval) throws SQLException {
        db.execute("UPDATE \"Appointments\" SET starttime = now() + interval '" + interval + "', endtime = now() + interval '"
            + interval + "' + interval '1 hour' WHERE id = '" + appointment + "'");
    }

    private String movedColumn(UUID appointment, String column) throws SQLException {
        return db.queryString("SELECT " + column + "::text FROM \"Appointments\" WHERE id = '" + appointment + "'");
    }

    private static UUID patient(String name, String phone, boolean notify) throws SQLException {
        Clients client = new Clients();
        client.id = UUID.randomUUID();
        client.name = name;
        client.phone = phone;
        client.notify = notify;
        SqlHandler.Insert(client);
        return client.id;
    }

    // En aftale på en time, der starter om fromNow
    private static UUID appointment(UUID patient, Duration fromNow, String status, boolean notify) throws SQLException {
        Instant start = Instant.now().plus(fromNow);
        Appointments appointment = new Appointments(UUID.randomUUID(), patient,
            Timestamp.from(start), Timestamp.from(start.plus(Duration.ofHours(1))), notify);
        appointment.status = status;
        SqlHandler.Insert(appointment);
        return appointment.id;
    }

    private String status(UUID appointment) throws SQLException {
        return db.queryString("SELECT reminderstatus FROM \"Appointments\" WHERE id = '" + appointment + "'");
    }

    private String attempts(UUID appointment) throws SQLException {
        return db.queryString("SELECT reminderattempts FROM \"Appointments\" WHERE id = '" + appointment + "'");
    }
}
