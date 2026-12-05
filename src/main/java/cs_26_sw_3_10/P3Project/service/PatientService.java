package cs_26_sw_3_10.P3Project.service;

import java.sql.Timestamp;
import java.text.Collator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;

/**
 * Patienter i databasen. Henter og gemmer med SqlHandler (tabellerne "Clients" og "Appointments").
 */
@Service
public class PatientService {

    private static final Locale DANISH = Locale.forLanguageTag("da");
    // Datoformat for fødselsdato og samtykke, fx 12-03-1985
    private static final DateTimeFormatter BIRTH_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter NEXT_APPOINTMENT = DateTimeFormatter.ofPattern("EEE d. MMM · HH:mm", DANISH);

    /** En ny patient er inaktiv, indtil der bookes en aftale (jf. tilstandsdiagrammet) */
    public static final String NEW_PATIENT_STATUS = "Inaktiv";

    // Sorterer navne efter dansk alfabet, så Æ, Ø og Å kommer til sidst
    private final Comparator<Clients> byName =
        Comparator.comparing(c -> c.name, Collator.getInstance(DANISH));

    // SqlHandler tages ind, så Spring har givet den sin DataSource, før servicen bruger den
    public PatientService(SqlHandler sqlHandler) {
    }

    /** Alle patienter, sorteret efter navn. */
    public List<PatientRow> patients() {
        return SqlCall.execute(() -> SqlHandler.Select(Clients.class, "")).stream()
            .sorted(byName)
            .map(this::toRow)
            .toList();
    }

    public Optional<PatientRow> patient(UUID id) {
        return SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", id)).stream()
            .findFirst()
            .map(this::toRow);
    }

    /**
     * Opretter en ny patient. Tomme felter gemmes som null.
     *
     * @param consent      patienten har givet samtykke til, at klinikken behandler oplysningerne;
     *                     tidspunktet gemmes i consentat
     * @param smsReminders patientens samtykke til SMS-påmindelser før aftaler (kolonnen notify)
     */
    public PatientRow addPatient(String name, LocalDate birthDate, String cpr, String phone, String email,
                                 Address address, boolean consent, boolean smsReminders) {
        Clients client = new Clients();
        client.id = UUID.randomUUID();
        client.name = name.trim();
        client.birthDate = birthDate;
        client.cpr = blankToNull(cpr);
        client.phone = blankToNull(phone);
        client.email = blankToNull(email);
        client.street = address.street();
        client.houseNum = address.houseNumber();
        client.roomNum = address.floorDoor();
        client.postalCode = address.postalCode();
        client.city = address.city();
        client.consentAt = consent ? Timestamp.from(Instant.now()) : null;
        client.status = NEW_PATIENT_STATUS;
        client.notify = smsReminders;

        SqlCall.execute(() -> SqlHandler.Insert(client));
        return toRow(client);
    }

    /** Om patienten har sagt ja til SMS-påmindelser. */
    public boolean smsReminders(UUID id) {
        return SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", id)).stream()
            .findFirst()
            .map(c -> Boolean.TRUE.equals(c.notify))
            .orElse(false);
    }

    /** Slår SMS-påmindelser til eller fra for patienten. */
    public void setSmsReminders(UUID id, boolean on) {
        Clients changes = new Clients();
        changes.notify = on;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", id));
    }

    // ---------------------------------------------------------------- hjælpemetoder

    // Oversætter en række fra "Clients" til det, siderne viser
    private PatientRow toRow(Clients client) {
        return new PatientRow(client.id, client.name,
            client.birthDate == null ? null : client.birthDate.format(BIRTH_DATE),
            client.cpr, client.phone, nextAppointment(client.id), client.status,
            new Address(client.street, client.houseNum, client.roomNum, client.postalCode, client.city),
            client.consentAt == null ? null
                : client.consentAt.toInstant().atZone(AppointmentService.ZONE).format(BIRTH_DATE));
    }

    // Patientens næste aftale fra nu af, fx "Man. 2. nov. · 09:00", eller null. Aflyste tæller ikke.
    private String nextAppointment(UUID clientId) {
        return SqlCall.execute(() -> SqlHandler.Select(Appointments.class,
                "clientId = ? AND status <> ? AND startTime > LOCALTIMESTAMP ORDER BY startTime LIMIT 1",
                clientId, AppointmentService.CANCELLED))
            .stream()
            .findFirst()
            .map(a -> capitalize(a.startTime.toLocalDateTime().format(NEXT_APPOINTMENT)))
            .orElse(null);
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
