package cs_26_sw_3_10.P3Project.service;

import java.sql.Timestamp;
import java.text.Collator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    /** Patienten har en næste aftale. Udregnes i toRow og gemmes ikke i databasen. */
    public static final String ACTIVE_STATUS = "Aktiv";
    /** Patienten har ingen næste aftale. Gemmes også for alle, der ikke er afsluttet. */
    public static final String INACTIVE_STATUS = "Inaktiv";
    /** En afsluttet patient kan ikke bookes, men journalen bevares */
    public static final String CLOSED_STATUS = "Afsluttet";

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
        return client(id).map(this::toRow);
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
        client.status = INACTIVE_STATUS;
        client.notify = smsReminders;

        SqlCall.execute(() -> SqlHandler.Insert(client));
        return toRow(client);
    }

    /** Patientens oplysninger, som de skal stå i formularen "Rediger patient". */
    public Optional<PatientDetails> details(UUID id) {
        return client(id).map(c -> new PatientDetails(c.name, c.birthDate, c.cpr, c.phone, c.email,
            new Address(c.street, c.houseNum, c.roomNum, c.postalCode, c.city),
            c.consentAt != null, Boolean.TRUE.equals(c.notify)));
    }

    /**
     * Retter patientens oplysninger. Felter, der er tomme i details, tømmes også i databasen.
     *
     * Datoen for samtykket bevares, når samtykket ikke ændres. Trækkes det tilbage, slettes datoen.
     * Får patienten et nyt telefonnummer, prøves fejlede SMS-påmindelser for kommende aftaler igen.
     */
    @Transactional
    public void updatePatient(UUID id, PatientDetails details) {
        Clients current = client(id)
            .orElseThrow(() -> new IllegalArgumentException("Patienten findes ikke: " + id));

        Clients changes = new Clients();
        changes.name = details.name().trim();
        changes.birthDate = details.birthDate();
        changes.cpr = blankToNull(details.cpr());
        changes.phone = blankToNull(details.phone());
        changes.email = blankToNull(details.email());
        changes.street = details.address().street();
        changes.houseNum = details.address().houseNumber();
        changes.roomNum = details.address().floorDoor();
        changes.postalCode = details.address().postalCode();
        changes.city = details.address().city();
        changes.notify = details.smsReminders();
        if (details.consent()) {
            changes.consentAt = current.consentAt != null ? current.consentAt : Timestamp.from(Instant.now());
        }
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", id));

        // Update springer null over, så de tomme felter tømmes for sig
        List<String> empty = new ArrayList<>();
        if (changes.birthDate == null) empty.add("birthDate");
        if (changes.cpr == null) empty.add("cpr");
        if (changes.phone == null) empty.add("phone");
        if (changes.email == null) empty.add("email");
        if (changes.street == null) empty.add("street");
        if (changes.houseNum == null) empty.add("houseNum");
        if (changes.roomNum == null) empty.add("roomNum");
        if (changes.postalCode == null) empty.add("postalCode");
        if (changes.city == null) empty.add("city");
        if (changes.consentAt == null) empty.add("consentAt");
        if (!empty.isEmpty()) {
            SqlCall.execute(() -> SqlHandler.SetNull(Clients.class, empty, "id = ?", id));
        }

        if (changes.phone != null && !changes.phone.equals(current.phone)) {
            Appointments retry = new Appointments();
            retry.reminderAttempts = 0;
            SqlCall.execute(() -> SqlHandler.Update(retry, "clientId = ? AND reminderStatus = ? AND startTime > ?",
                id, AppointmentReminderService.FAILED, Timestamp.from(Instant.now())));
        }
    }

    /**
     * Afslutter patienten, så der ikke kan bookes flere aftaler. Journalen bevares.
     *
     * @return false, hvis patienten har kommende planlagte aftaler; så ændres intet
     */
    @Transactional
    public boolean closePatient(UUID id) {
        boolean hasUpcoming = !SqlCall.execute(() -> SqlHandler.Select(Appointments.class,
            "clientId = ? AND status = ? AND endTime > ?",
            id, AppointmentService.PLANNED, Timestamp.from(Instant.now()))).isEmpty();
        if (hasUpcoming) {
            return false;
        }
        Clients changes = new Clients();
        changes.status = CLOSED_STATUS;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", id));
        return true;
    }

    /** Genoptager en afsluttet patient, som så er Aktiv eller Inaktiv ud fra sin næste aftale, ligesom alle andre. */
    public void reopenPatient(UUID id) {
        Clients changes = new Clients();
        changes.status = INACTIVE_STATUS;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ? AND status = ?", id, CLOSED_STATUS));
    }

    /** Om patienten har sagt ja til SMS-påmindelser. */
    public boolean smsReminders(UUID id) {
        return client(id).map(c -> Boolean.TRUE.equals(c.notify)).orElse(false);
    }

    /** Slår SMS-påmindelser til eller fra for patienten. */
    public void setSmsReminders(UUID id, boolean on) {
        Clients changes = new Clients();
        changes.notify = on;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", id));
    }

    // ---------------------------------------------------------------- hjælpemetoder

    private Optional<Clients> client(UUID id) {
        return SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", id)).stream().findFirst();
    }

    // Oversætter en række fra "Clients" til det, siderne viser
    private PatientRow toRow(Clients client) {
        String next = nextAppointment(client.id);
        return new PatientRow(client.id, client.name,
            client.birthDate == null ? null : client.birthDate.format(BIRTH_DATE),
            client.cpr, client.phone, next, status(client, next),
            new Address(client.street, client.houseNum, client.roomNum, client.postalCode, client.city),
            client.consentAt == null ? null
                : client.consentAt.toInstant().atZone(AppointmentService.ZONE).format(BIRTH_DATE));
    }

    // Kun Afsluttet læses fra databasen. Aktiv og Inaktiv følger af den næste aftale, så status
    // også passer, når en aftale er overstået, aflyses, flyttes eller slettes.
    private static String status(Clients client, String nextAppointment) {
        if (CLOSED_STATUS.equalsIgnoreCase(client.status)) {
            return CLOSED_STATUS;
        }
        return nextAppointment == null ? INACTIVE_STATUS : ACTIVE_STATUS;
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
