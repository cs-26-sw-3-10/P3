package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.function.Executable;

import cs_26_sw_3_10.P3Project.service.AppointmentService.AppointmentException;
import cs_26_sw_3_10.P3Project.service.AppointmentService.CalendarEvent;
import cs_26_sw_3_10.P3Project.support.TestDatabase;

/**
 * Booking, status og dobbeltbookinger mod en rigtig database (et midlertidigt schema med demodata).
 * Hver test bruger sin egen dag i 2031, så testene ikke forstyrrer hinanden.
 */
@EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
class AppointmentServiceTest {

    // Patienterne i scripts/demo-data.sql
    private static final UUID PATIENT_A = new UUID(0, 1);
    private static final UUID PATIENT_E = new UUID(0, 5);
    private static final UUID PATIENT_F_CLOSED = new UUID(0, 6);

    private static TestDatabase db;
    private static AppointmentService appointments;
    private static PatientService patients;

    @BeforeAll
    static void setUp() throws Exception {
        db = TestDatabase.create();
        db.loadDemoData();
        appointments = new AppointmentService(null);
        patients = new PatientService(null);
    }

    @AfterAll
    static void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    // ---------------------------------------------------------------- kalenderen

    @Test
    void weekShowsTheDemoAppointmentsInDanishTime() {
        List<CalendarEvent> week = appointments.between(
            AppointmentService.parseCalendarTime("2026-12-07"), AppointmentService.parseCalendarTime("2026-12-13"));

        assertEquals(4, week.size());
        CalendarEvent first = week.get(0);
        assertEquals("Patient A", first.title());
        assertEquals("Planlagt", first.status());
        assertEquals("2026-12-07T09:00+01:00", first.start());
        assertEquals("2026-12-07T10:00+01:00", first.end());
    }

    // ---------------------------------------------------------------- regler for booking

    @Test
    void invalidBookingsAreRejected() {
        LocalDate monday = LocalDate.of(2031, 3, 3);

        assertRejected("Der kan ikke bookes tider om søndagen.",
            () -> appointments.book(PATIENT_A, LocalDate.of(2031, 3, 2), LocalTime.of(10, 0), 60));
        assertRejected("Patienten er afsluttet og kan ikke bookes.",
            () -> appointments.book(PATIENT_F_CLOSED, monday, LocalTime.of(10, 0), 60));
        assertRejected("Patienten findes ikke.",
            () -> appointments.book(UUID.randomUUID(), monday, LocalTime.of(10, 0), 60));
        assertRejected("Aftalen skal ligge mellem kl. 06:00 og 22:00.",
            () -> appointments.book(PATIENT_A, monday, LocalTime.of(5, 30), 60));
        assertRejected("Aftalen skal ligge mellem kl. 06:00 og 22:00.",
            () -> appointments.book(PATIENT_A, monday, LocalTime.of(21, 30), 60));
        assertRejected("Varigheden skal være mellem 15 minutter og 8 timer.",
            () -> appointments.book(PATIENT_A, monday, LocalTime.of(10, 0), 5));
        assertRejected("Vælg patient, dato og tidspunkt.",
            () -> appointments.book(PATIENT_A, null, LocalTime.of(10, 0), 60));
    }

    @Test
    void bookingIsPlannedWithReminderAndActivatesAnInactivePatient() throws SQLException {
        PatientRow newPatient = patients.addPatient("Ny Patient", null, null, "20112233", null,
            new Address(null, null, null, null, null), false, false);
        assertEquals("Inaktiv", newPatient.status());

        CalendarEvent event = appointments.book(newPatient.id(), LocalDate.of(2031, 3, 4), LocalTime.of(18, 0), 90);

        assertEquals("2031-03-04T18:00+01:00", event.start());
        assertEquals("2031-03-04T19:30+01:00", event.end());
        assertEquals("Planlagt", event.status());
        assertEquals("true", db.queryString("SELECT notify::text FROM \"Appointments\" WHERE id = '" + event.id() + "'"));
        assertEquals("Aktiv", patients.patient(newPatient.id()).orElseThrow().status());
    }

    // ---------------------------------------------------------------- dobbeltbookinger

    @Test
    void overlappingBookingIsRejectedButAdjacentIsFine() {
        LocalDate day = LocalDate.of(2031, 3, 5);
        appointments.book(PATIENT_A, day, LocalTime.of(10, 0), 60);

        assertRejected("Tidspunktet overlapper en anden aftale.",
            () -> appointments.book(PATIENT_E, day, LocalTime.of(10, 30), 60));
        assertRejected("Tidspunktet overlapper en anden aftale.",
            () -> appointments.book(PATIENT_E, day, LocalTime.of(9, 30), 60));
        assertDoesNotThrow(() -> appointments.book(PATIENT_E, day, LocalTime.of(11, 0), 30));
        assertDoesNotThrow(() -> appointments.book(PATIENT_E, day, LocalTime.of(9, 0), 60));
    }

    @Test
    void cancelledTimeCanBeBookedAgain() {
        LocalDate day = LocalDate.of(2031, 3, 6);
        CalendarEvent first = appointments.book(PATIENT_E, day, LocalTime.of(10, 0), 60);

        appointments.setStatus(first.id(), "Aflyst");

        assertDoesNotThrow(() -> appointments.book(PATIENT_A, day, LocalTime.of(10, 0), 60));
    }

    @Test
    void cancelledAppointmentCanOnlyBeReopenedIfTheTimeIsFree() {
        LocalDate day = LocalDate.of(2031, 3, 7);
        CalendarEvent taken = appointments.book(PATIENT_E, day, LocalTime.of(14, 0), 60);
        appointments.setStatus(taken.id(), "Aflyst");
        appointments.book(PATIENT_A, day, LocalTime.of(14, 30), 60);

        assertRejected("Aftalen kan ikke genoptages: tiden er booket til en anden.",
            () -> appointments.setStatus(taken.id(), "Planlagt"));
        assertRejected("Aftalen kan ikke genoptages: tiden er booket til en anden.",
            () -> appointments.setStatus(taken.id(), "Færdig"));

        CalendarEvent free = appointments.book(PATIENT_E, day, LocalTime.of(17, 0), 60);
        appointments.setStatus(free.id(), "Aflyst");
        assertDoesNotThrow(() -> appointments.setStatus(free.id(), "Planlagt"));
        assertDoesNotThrow(() -> appointments.setStatus(free.id(), "Færdig"), "en aftale overlapper ikke sig selv");
    }

    @Test
    void databaseRejectsOverlapEvenWithoutTheApp() throws SQLException {
        String insert = "INSERT INTO \"Appointments\" (id, clientid, starttime, endtime, status) VALUES (gen_random_uuid(), '"
            + PATIENT_A + "', ";
        db.execute(insert + "'2031-03-08 08:00+01', '2031-03-08 09:00+01', 'Planlagt')");

        assertEquals("23P01", sqlState(insert + "'2031-03-08 08:30+01', '2031-03-08 09:30+01', 'Planlagt')"));
        assertEquals("23P01", sqlState(insert + "'2031-03-08 08:15+01', '2031-03-08 08:45+01', 'Færdig')"));
        assertEquals(null, sqlState(insert + "'2031-03-08 08:00+01', '2031-03-08 09:00+01', 'Aflyst')"));
        assertEquals("23514", sqlState(insert + "'2031-03-08 12:00+01', '2031-03-08 11:00+01', 'Planlagt')"));
    }

    @Test
    void onlyOneOfTenSimultaneousBookingsOfTheSameTimeSucceeds() throws Exception {
        int threads = 10;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        ConcurrentLinkedQueue<String> results = new ConcurrentLinkedQueue<>();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    appointments.book(PATIENT_A, LocalDate.of(2031, 3, 10), LocalTime.of(10, 0), 60);
                    results.add("ok");
                } catch (AppointmentException e) {
                    results.add(e.getMessage());
                } catch (Throwable e) {
                    results.add("anden fejl: " + e);
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS));

        assertEquals(1, results.stream().filter("ok"::equals).count(), results.toString());
        assertEquals(threads - 1, results.stream().filter("Tidspunktet overlapper en anden aftale."::equals).count(),
            results.toString());
        assertEquals("1", db.queryString(
            "SELECT count(*) FROM \"Appointments\" WHERE starttime = '2031-03-10 10:00+01'"));
    }

    // ---------------------------------------------------------------- status og sletning

    @Test
    void unknownStatusOrAppointmentIsRejected() {
        CalendarEvent event = appointments.book(PATIENT_A, LocalDate.of(2031, 3, 11), LocalTime.of(10, 0), 60);

        assertRejected("Ukendt status.", () -> appointments.setStatus(event.id(), "Tina"));
        assertRejected("Aftalen findes ikke.", () -> appointments.setStatus(UUID.randomUUID(), "Færdig"));
    }

    @Test
    void deletedAppointmentIsGone() throws SQLException {
        CalendarEvent event = appointments.book(PATIENT_A, LocalDate.of(2031, 3, 12), LocalTime.of(10, 0), 60);

        appointments.delete(event.id());

        assertEquals("0", db.queryString("SELECT count(*) FROM \"Appointments\" WHERE id = '" + event.id() + "'"));
        assertRejected("Aftalen findes ikke.", () -> appointments.delete(event.id()));
    }

    // ---------------------------------------------------------------- flyt aftale

    @Test
    void movedAppointmentKeepsItsIdAndGetsANewReminder() throws SQLException {
        CalendarEvent event = appointments.book(PATIENT_A, LocalDate.of(2031, 4, 1), LocalTime.of(10, 0), 60);
        String where = " FROM \"Appointments\" WHERE id = '" + event.id() + "'";
        db.execute("UPDATE \"Appointments\" SET reminderstatus = 'Sendt', remindersentat = now(), "
            + "reminderattempts = 1, notify = false WHERE id = '" + event.id() + "'");

        CalendarEvent moved = appointments.move(event.id(), LocalDate.of(2031, 4, 2), LocalTime.of(14, 0), 90);

        assertEquals(event.id(), moved.id());
        assertEquals("1", db.queryString("SELECT count(*)" + where));
        assertEquals("2031-04-02 14:00-15:30", db.queryString(
            "SELECT to_char(starttime AT TIME ZONE 'Europe/Copenhagen', 'YYYY-MM-DD HH24:MI') || '-' || "
            + "to_char(endtime AT TIME ZONE 'Europe/Copenhagen', 'HH24:MI')" + where));
        // Påmindelsen er nulstillet, men aftalens eget valg om SMS er bevaret
        assertEquals("true|0|false", db.queryString(
            "SELECT (reminderstatus IS NULL AND remindersentat IS NULL) || '|' || reminderattempts || '|' || notify"
            + where));
    }

    @Test
    void moveCannotOverlapAnotherAppointmentButMayOverlapItself() throws SQLException {
        LocalDate day = LocalDate.of(2031, 4, 3);
        CalendarEvent event = appointments.book(PATIENT_A, day, LocalTime.of(10, 0), 60);
        appointments.book(PATIENT_E, day, LocalTime.of(12, 0), 60);

        assertRejected("Tidspunktet overlapper en anden aftale.",
            () -> appointments.move(event.id(), day, LocalTime.of(11, 30), 60));
        assertEquals("10:00", db.queryString("SELECT to_char(starttime AT TIME ZONE 'Europe/Copenhagen', 'HH24:MI') "
            + "FROM \"Appointments\" WHERE id = '" + event.id() + "'"), "aftalen er ikke rørt");

        // En halv time senere overlapper den kun sig selv, og det er fint
        assertDoesNotThrow(() -> appointments.move(event.id(), day, LocalTime.of(10, 30), 60));
    }

    @Test
    void onlyPlannedAppointmentsCanBeMovedAndTheBookingRulesApply() {
        LocalDate day = LocalDate.of(2031, 4, 4);
        CalendarEvent done = appointments.book(PATIENT_A, day, LocalTime.of(9, 0), 60);
        appointments.setStatus(done.id(), "Færdig");
        CalendarEvent planned = appointments.book(PATIENT_A, day, LocalTime.of(13, 0), 60);

        assertRejected("Kun planlagte aftaler kan flyttes.",
            () -> appointments.move(done.id(), day, LocalTime.of(15, 0), 60));
        assertRejected("Der kan ikke bookes tider om søndagen.",
            () -> appointments.move(planned.id(), LocalDate.of(2031, 4, 6), LocalTime.of(10, 0), 60));
        assertRejected("Aftalen skal ligge mellem kl. 06:00 og 22:00.",
            () -> appointments.move(planned.id(), day, LocalTime.of(21, 30), 60));
        assertRejected("Aftalen findes ikke.",
            () -> appointments.move(UUID.randomUUID(), day, LocalTime.of(15, 0), 60));
    }

    // ---------------------------------------------------------------- hjælpemetoder

    private static void assertRejected(String message, Executable action) {
        AppointmentException e = assertThrows(AppointmentException.class, action);
        assertEquals(message, e.getMessage());
    }

    // SQL-fejlkoden, når sql køres direkte i databasen, eller null hvis den lykkes
    private static String sqlState(String sql) {
        try {
            db.execute(sql);
            return null;
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }
}
