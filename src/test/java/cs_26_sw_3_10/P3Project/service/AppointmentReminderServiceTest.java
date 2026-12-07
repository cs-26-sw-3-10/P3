package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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

    // ---------------------------------------------------------------- hjælpemetoder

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
