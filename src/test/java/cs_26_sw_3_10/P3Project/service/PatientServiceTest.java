package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import cs_26_sw_3_10.P3Project.support.TestDatabase;

/** Oprettelse af patienter med adresse, samtykke og SMS-påmindelser. */
@EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
class PatientServiceTest {

    private static final Address NO_ADDRESS = new Address(null, null, null, null, null);

    private static TestDatabase db;
    private static PatientService patients;
    private static AppointmentService appointments;

    @BeforeAll
    static void setUp() {
        db = TestDatabase.create();
        patients = new PatientService(null);
        appointments = new AppointmentService(null);
    }

    @AfterAll
    static void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    void newPatientWithAddressConsentAndSms() throws SQLException {
        PatientRow created = patients.addPatient(" Anna Hansen ", LocalDate.of(1985, 3, 12), "1234", "20 11 22 33",
            "anna@example.com", new Address("Prøvegade", "12A", "2. th.", "0800", "Høje Taastrup"), true, true);

        PatientRow patient = patients.patient(created.id()).orElseThrow();
        assertEquals("Anna Hansen", patient.name());
        assertEquals("12-03-1985", patient.birthDate());
        assertEquals("Inaktiv", patient.status());
        assertEquals("Prøvegade 12A, 2. th., 0800 Høje Taastrup", patient.address().oneLine());
        assertEquals(LocalDate.now(ZoneId.of("Europe/Copenhagen")).format(DateTimeFormatter.ofPattern("dd-MM-yyyy")),
            patient.consentAt());
        assertTrue(patients.smsReminders(created.id()));

        // CPR ligger krypteret i databasen, men vises dekrypteret
        assertEquals("1234", patient.cpr());
        assertTrue(db.queryString("SELECT cpr FROM \"Clients\" WHERE id = '" + created.id() + "'").startsWith("enc:v1:"));
    }

    @Test
    void emptyFieldsAreSavedAsNull() throws SQLException {
        PatientRow created = patients.addPatient("Bo", null, " ", "20112233", "", NO_ADDRESS, false, false);

        PatientRow patient = patients.patient(created.id()).orElseThrow();
        assertNull(patient.cpr());
        assertNull(patient.consentAt());
        assertTrue(patient.address().isEmpty());
        assertFalse(patients.smsReminders(created.id()));
        assertEquals("0", db.queryString(
            "SELECT count(*) FROM \"Clients\" WHERE id = '" + created.id() + "' AND (email IS NOT NULL OR street IS NOT NULL)"));
    }

    @Test
    void smsRemindersCanBeTurnedOnAndOff() {
        UUID id = patients.addPatient("Sms Patient", null, null, "20112233", null, NO_ADDRESS, false, false).id();

        patients.setSmsReminders(id, true);
        assertTrue(patients.smsReminders(id));

        patients.setSmsReminders(id, false);
        assertFalse(patients.smsReminders(id));
    }

    @Test
    void patientsAreSortedByDanishAlphabet() {
        patients.addPatient("Åse Sortering", null, null, "20112233", null, NO_ADDRESS, false, false);
        patients.addPatient("Ærø Sortering", null, null, "20112233", null, NO_ADDRESS, false, false);
        patients.addPatient("Bo Sortering", null, null, "20112233", null, NO_ADDRESS, false, false);
        patients.addPatient("Ølby Sortering", null, null, "20112233", null, NO_ADDRESS, false, false);

        List<String> names = patients.patients().stream()
            .map(PatientRow::name)
            .filter(n -> n.endsWith("Sortering"))
            .toList();

        assertEquals(List.of("Bo Sortering", "Ærø Sortering", "Ølby Sortering", "Åse Sortering"), names);
    }

    @Test
    void nextAppointmentSkipsCancelledAppointments() {
        UUID id = patients.addPatient("Næste Aftale", null, null, "20112233", null, NO_ADDRESS, false, false).id();
        var cancelled = appointments.book(id, LocalDate.of(2032, 6, 1), LocalTime.of(9, 0), 60);
        appointments.book(id, LocalDate.of(2032, 6, 2), LocalTime.of(10, 0), 60);
        appointments.setStatus(cancelled.id(), "Aflyst");

        assertEquals("Ons. 2. jun. · 10:00", patients.patient(id).orElseThrow().nextAppointment());
    }

    @Test
    void noNextAppointmentWhenAllAreCancelled() {
        UUID id = patients.addPatient("Kun Aflyst", null, null, "20112233", null, NO_ADDRESS, false, false).id();
        var cancelled = appointments.book(id, LocalDate.of(2032, 6, 3), LocalTime.of(9, 0), 60);
        appointments.setStatus(cancelled.id(), "Aflyst");

        assertNull(patients.patient(id).orElseThrow().nextAppointment());
    }
}
