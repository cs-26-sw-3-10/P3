package cs_26_sw_3_10.P3Project.service;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;

/**
 * Aftalerne i kalenderen. Henter og gemmer i tabellen "Appointments" med SqlHandler.
 *
 * En aftale er Planlagt, Færdig eller Aflyst. En aflyst aftale bliver stående med status
 * Aflyst, så man kan se aflysningerne bagefter; "Slet" er kun til aftaler, der er oprettet
 * ved en fejl.
 *
 * Alle tider er dansk tid (Europe/Copenhagen) og gemmes som timestamptz.
 */
@Service
public class AppointmentService {

    public static final String PLANNED = "Planlagt";
    public static final String DONE = "Færdig";
    public static final String CANCELLED = "Aflyst";
    public static final List<String> STATUSES = List.of(PLANNED, DONE, CANCELLED);

    static final ZoneId ZONE = ZoneId.of("Europe/Copenhagen");

    // Grænser for en booking. Kalenderen viser 08-17, men udvider sig, hvis der er aftaler udenfor.
    static final LocalTime EARLIEST = LocalTime.of(6, 0);
    static final LocalTime LATEST = LocalTime.of(22, 0);
    static final int MIN_MINUTES = 15;
    static final int MAX_MINUTES = 8 * 60;

    /** Efter lukketid: her sendes SMS'er om aftaler, der er flyttet i dagens løb */
    static final LocalTime MOVE_NOTICE_TIME = LocalTime.of(18, 0);

    static final String OVERLAP = "Tidspunktet overlapper en anden aftale.";
    // Postgres' fejlkode, når en EXCLUDE-regel brydes (her: to aftaler overlapper)
    private static final String EXCLUSION_VIOLATION = "23P01";

    /**
     * En aftale, som kalenderen (FullCalendar) skal bruge den. Tiderne er ISO med tidszone.
     * reminder er en kort tekst om SMS-påmindelsen til kalenderens sidepanel, eller null.
     */
    public record CalendarEvent(UUID id, String title, String start, String end, String status, UUID patientId,
                                String reminder) {}

    private static final DateTimeFormatter REMINDER_TIME =
        DateTimeFormatter.ofPattern("d. MMM 'kl.' HH:mm", Locale.forLanguageTag("da"));

    /** En booking eller ændring, der ikke kan lade sig gøre. Beskeden vises for brugeren. */
    public static class AppointmentException extends RuntimeException {
        public AppointmentException(String message) {
            super(message);
        }
    }

    // SqlHandler tages ind, så Spring har givet den sin DataSource, før servicen bruger den
    public AppointmentService(SqlHandler sqlHandler) {
    }

    // ---------------------------------------------------------------- læs

    /** Aftaler, der ligger helt eller delvist mellem from og to, sorteret efter starttid. */
    public List<CalendarEvent> between(Instant from, Instant to) {
        List<Appointments> appointments = SqlCall.execute(() -> SqlHandler.Select(Appointments.class,
            "startTime < ? AND endTime > ? ORDER BY startTime", Timestamp.from(to), Timestamp.from(from)));
        if (appointments.isEmpty()) {
            return List.of();
        }
        Map<UUID, Clients> clients = SqlCall.execute(() -> SqlHandler.Select(Clients.class, "")).stream()
            .collect(Collectors.toMap(c -> c.id, Function.identity()));
        return appointments.stream()
            .map(a -> toEvent(a, clients.get(a.clientId)))
            .toList();
    }

    // ---------------------------------------------------------------- skriv

    /**
     * Opretter en aftale med status Planlagt. En inaktiv patient bliver aktiv, fordi der nu er
     * en næste aftale (se PatientService).
     *
     * @param patientId patienten, eller null for en reserveret tid uden patient (og uden SMS-påmindelse)
     */
    public CalendarEvent book(UUID patientId, LocalDate date, LocalTime time, int minutes) {
        if (date == null || time == null) {
            throw new AppointmentException("Vælg dato og tidspunkt.");
        }
        Clients client = null;
        if (patientId != null) {
            client = SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", patientId))
                .stream().findFirst()
                .orElseThrow(() -> new AppointmentException("Patienten findes ikke."));
            if (PatientService.CLOSED_STATUS.equalsIgnoreCase(client.status)) {
                throw new AppointmentException("Patienten er afsluttet og kan ikke bookes.");
            }
        }
        TimeSlot slot = freeSlot(date, time, minutes, null);

        Appointments appointment = new Appointments(UUID.randomUUID(), patientId, slot.start(), slot.end(),
            patientId != null);
        appointment.status = PLANNED;
        // Databasen afviser også overlap (EX_Appointments_no_overlap), hvis en anden booking
        // nåede at komme først
        writeChecked(() -> SqlHandler.Insert(appointment));

        return toEvent(appointment, client);
    }

    /**
     * Flytter en planlagt aftale til en ny dato og et nyt tidspunkt, evt. med en ny varighed.
     * Reglerne er de samme som ved booking. SMS-påmindelsen nulstilles, så patienten får en
     * påmindelse om det nye tidspunkt. Får patienten SMS'er, sendes der også en besked om
     * flytningen (se moveNoticeTime og AppointmentReminderService).
     *
     * SqlHandler.Update kan ikke sætte et felt til null (null betyder "uændret"), og
     * påmindelsens felter skal netop tømmes. Den gamle række slettes derfor og indsættes igen
     * med samme id og de nye tider. Det sker i én transaktion, så aftalen ikke forsvinder,
     * hvis indsættelsen fejler, fx fordi en anden har booket tiden i mellemtiden.
     */
    @Transactional
    public CalendarEvent move(UUID appointmentId, LocalDate date, LocalTime time, int minutes) {
        if (date == null || time == null) {
            throw new AppointmentException("Vælg dato og tidspunkt.");
        }
        Appointments current = SqlCall.execute(() -> SqlHandler.Select(Appointments.class, "id = ?", appointmentId))
            .stream().findFirst()
            .orElseThrow(() -> new AppointmentException("Aftalen findes ikke."));
        if (current.status != null && !PLANNED.equals(current.status)) {
            throw new AppointmentException("Kun planlagte aftaler kan flyttes.");
        }
        TimeSlot slot = freeSlot(date, time, minutes, appointmentId);

        Appointments moved = new Appointments(current.id, current.clientId, slot.start(), slot.end(), current.notify);
        moved.status = PLANNED;

        Clients client = SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", current.clientId))
            .stream().findFirst().orElse(null);
        if (client != null && Boolean.TRUE.equals(client.notify) && !Boolean.FALSE.equals(current.notify)) {
            // Flyttes aftalen flere gange, før SMS'en er sendt, kender patienten stadig kun den første tid
            Timestamp known = current.movedFrom != null ? current.movedFrom : current.startTime;
            Instant noticeAt = moveNoticeTime(Instant.now(), known.toInstant(), slot.start().toInstant());
            if (noticeAt != null) {
                moved.movedFrom = known;
                moved.moveNoticeAt = Timestamp.from(noticeAt);
            }
        }
        SqlCall.execute(() -> SqlHandler.Delete(Appointments.class, "id = ?", appointmentId));
        writeChecked(() -> SqlHandler.Insert(moved));

        return toEvent(moved, client);
    }

    /**
     * Skifter status: Planlagt, Færdig eller Aflyst. En aflyst aftale kan kun genoptages,
     * hvis tiden ikke er blevet booket til en anden i mellemtiden.
     */
    public void setStatus(UUID appointmentId, String status) {
        if (!STATUSES.contains(status)) {
            throw new AppointmentException("Ukendt status.");
        }
        Appointments current = SqlCall.execute(() -> SqlHandler.Select(Appointments.class, "id = ?", appointmentId))
            .stream().findFirst()
            .orElseThrow(() -> new AppointmentException("Aftalen findes ikke."));
        if (!CANCELLED.equals(status) && CANCELLED.equals(current.status)
                && overlaps(current.startTime, current.endTime, appointmentId)) {
            throw new AppointmentException("Aftalen kan ikke genoptages: tiden er booket til en anden.");
        }

        Appointments changes = new Appointments();
        changes.status = status;
        int rows = writeChecked(() -> SqlHandler.Update(changes, "id = ?", appointmentId));
        if (rows == 0) {
            throw new AppointmentException("Aftalen findes ikke.");
        }
    }


/**
 * Tilføjer, skifter eller fjerner patient på en aftale.
 * Dato, tidspunkt og aftale-ID bevares.
 */
@Transactional
public void setPatient(UUID appointmentId, UUID patientId) {

    // Find den eksisterende aftale
    Appointments current = SqlCall.execute(() ->
        SqlHandler.Select(
            Appointments.class,
            "id = ?",
            appointmentId
        )
    ).stream().findFirst()
     .orElseThrow(() ->
         new AppointmentException("Aftalen findes ikke.")
     );

    // Kun planlagte aftaler kan få ændret patient
    if (!PLANNED.equals(current.status)) {
        throw new AppointmentException(
            "Kun planlagte aftaler kan få ændret patient."
        );
    }

    // Hvis patienten ikke er ændret, gør vi ingenting
    if (java.util.Objects.equals(current.clientId, patientId)) {
        return;
    }

    // Kontrollér at patienten findes og ikke er afsluttet
    if (patientId != null) {

        Clients client = SqlCall.execute(() ->
            SqlHandler.Select(Clients.class, "id = ?", patientId)
        ).stream().findFirst()
         .orElseThrow(() ->
             new AppointmentException("Patienten findes ikke.")
         );

        if ("Afsluttet".equalsIgnoreCase(client.status)) {
            throw new AppointmentException(
                "Patienten er afsluttet og kan ikke tilknyttes."
            );
        }
    }

    // Opret opdateret aftale med samme ID og tidspunkter
    Appointments updated = new Appointments(
        current.id,
        patientId,
        current.startTime,
        current.endTime,
        patientId != null
    );

    updated.status = current.status;

    // Erstat den gamle række med den opdaterede
    SqlCall.execute(() ->
        SqlHandler.Delete(
            Appointments.class,
            "id = ?",
            appointmentId
        )
    );

    writeChecked(() -> SqlHandler.Insert(updated));

    // Aktivér patienten, hvis vedkommende er inaktiv
    if (patientId != null) {

        Clients changes = new Clients();
        changes.status = "Aktiv";

        SqlCall.execute(() ->
            SqlHandler.Update(
                changes,
                "id = ? AND status = ?",
                patientId,
                "Inaktiv"
            )
        );
    }
}


    /** Sletter en aftale, der er oprettet ved en fejl. En aflysning skal i stedet have status Aflyst. */
    public void delete(UUID appointmentId) {
        int rows = SqlCall.execute(() -> SqlHandler.Delete(Appointments.class, "id = ?", appointmentId));
        if (rows == 0) {
            throw new AppointmentException("Aftalen findes ikke.");
        }
    }
    
    //Opdater hver planlagt appointment til status done, hvis de er i datiden, checken sker kl 19 hver dag
   @Scheduled(cron = "0 00 19 * * *", zone = "Europe/Copenhagen") //tallet kan tvækkes til at den kører hvornår man vil
    public void markPastAppointmentsAsDone() {
    Appointments changes = new Appointments();
    changes.status = DONE;
    writeChecked(() ->
        SqlHandler.Update(changes, "endtime < ? AND status = ?", LocalDateTime.now(), PLANNED));
 }

    // ---------------------------------------------------------------- hjælpemetoder

    private record TimeSlot(Timestamp start, Timestamp end) {}

    /**
     * Hvornår patienten skal have SMS om en flytning, eller null, hvis der ikke skal sendes en:
     * når tiden er flyttet tilbage til den, patienten kender, eller ligger i fortiden.
     *
     * Beskeden venter til efter lukketid, så flere flytninger samme dag kun giver én SMS. Den
     * sendes med det samme, hvis klokken er over 18, eller hvis den gamle eller nye tid er i dag.
     */
    static Instant moveNoticeTime(Instant now, Instant known, Instant newStart) {
        if (newStart.equals(known) || !newStart.isAfter(now)) {
            return null;
        }
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        Instant evening = today.atTime(MOVE_NOTICE_TIME).atZone(ZONE).toInstant();
        boolean urgent = LocalDate.ofInstant(known, ZONE).equals(today) || LocalDate.ofInstant(newStart, ZONE).equals(today);
        return urgent || now.isAfter(evening) ? now : evening;
    }

    // Tjekker reglerne for et tidspunkt (ikke søndag, 06-22, varighed) og at det er ledigt.
    // exceptId er aftalen selv, når den flyttes, så den ikke overlapper sig selv.
    private TimeSlot freeSlot(LocalDate date, LocalTime time, int minutes, UUID exceptId) {
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            throw new AppointmentException("Der kan ikke bookes tider om søndagen.");
        }
        if (minutes < MIN_MINUTES || minutes > MAX_MINUTES) {
            throw new AppointmentException("Varigheden skal være mellem 15 minutter og 8 timer.");
        }
        LocalDateTime start = LocalDateTime.of(date, time);
        LocalDateTime end = start.plusMinutes(minutes);
        if (time.isBefore(EARLIEST) || end.toLocalTime().isAfter(LATEST) || !end.toLocalDate().equals(date)) {
            throw new AppointmentException("Aftalen skal ligge mellem kl. 06:00 og 22:00.");
        }
        TimeSlot slot = new TimeSlot(toTimestamp(start), toTimestamp(end));
        if (overlaps(slot.start(), slot.end(), exceptId)) {
            throw new AppointmentException(OVERLAP);
        }
        return slot;
    }

    // Om en anden aftale (ikke aflyst, ikke exceptId) ligger i tidsrummet. Slut er ikke med.
    private boolean overlaps(Timestamp start, Timestamp end, UUID exceptId) {
        return SqlCall.execute(() -> SqlHandler.Select(Appointments.class,
                "status <> ? AND startTime < ? AND endTime > ?", CANCELLED, end, start)).stream()
            .anyMatch(a -> !a.id.equals(exceptId));
    }

    /**
     * Gemmer i databasen. Afviser databasen ændringen, fordi den giver en dobbeltbooking
     * (reglen EX_Appointments_no_overlap, fejlkode 23P01), vises den almindelige besked.
     */
    private static int writeChecked(SqlCall<Integer> call) {
        try {
            return SqlCall.execute(call);
        } catch (IllegalStateException e) {
            if (e.getCause() instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
                throw new AppointmentException(OVERLAP);
            }
            throw e;
        }
    }

    /**
     * Læser et tidspunkt, som FullCalendar sender det: med tidszone ("2026-11-30T00:00:00+01:00"),
     * uden ("2026-11-30T00:00:00") eller kun en dato. Uden tidszone regnes det som dansk tid.
     */
    public static Instant parseCalendarTime(String text) {
        List<Function<String, Instant>> parsers = List.of(
            t -> OffsetDateTime.parse(t).toInstant(),
            t -> LocalDateTime.parse(t).atZone(ZONE).toInstant(),
            t -> LocalDate.parse(t).atStartOfDay(ZONE).toInstant());
        for (Function<String, Instant> parser : parsers) {
            try {
                return parser.apply(text);
            } catch (DateTimeParseException e) {
                // prøv næste format
            }
        }
        throw new AppointmentException("Ugyldigt tidspunkt.");
    }

    private static Timestamp toTimestamp(LocalDateTime local) {
        return Timestamp.from(local.atZone(ZONE).toInstant());
    }

    private static String iso(Timestamp timestamp) {
        return Optional.ofNullable(timestamp)
            .map(t -> ZonedDateTime.ofInstant(t.toInstant(), ZONE).toOffsetDateTime().toString())
            .orElse(null);
    }

    private static CalendarEvent toEvent(Appointments a, Clients client) {
        String status = a.status == null ? PLANNED : a.status;
        String name = a.clientId == null ? "Reserveret tid"
            : client == null ? "Ukendt patient"
            : client.name == null ? "" : client.name;
        return new CalendarEvent(a.id, name, iso(a.startTime), iso(a.endTime), status, a.clientId,
            reminderText(a, client, status));
    }

    // Hvad der er sket med SMS'erne. Kun det, der er sikkert, vises: om en besked om flytning
    // venter, om påmindelsen er sendt eller fejlet, eller om patienten eller aftalen ikke skal have en.
    static String reminderText(Appointments a, Clients client, String status) {
        if (CANCELLED.equals(status)) {
            return null;
        }
        boolean wantsSms = client != null && Boolean.TRUE.equals(client.notify);
        if (wantsSms && AppointmentReminderService.moveNoticeIsWaiting(a, Instant.now())) {
            return a.moveNoticeAt.toInstant().isAfter(Instant.now())
                ? "SMS om flytningen sendes tidligst " + a.moveNoticeAt.toInstant().atZone(ZONE).format(REMINDER_TIME)
                : "SMS om flytningen venter på at blive sendt";
        }
        if ("Sendt".equals(a.reminderStatus)) {
            return a.reminderSentAt == null ? "Påmindelse sendt"
                : "Påmindelse sendt " + a.reminderSentAt.toInstant().atZone(ZONE).format(REMINDER_TIME);
        }
        if (a.moveNoticeAttempts != null && a.moveNoticeAttempts >= AppointmentReminderService.MAX_ATTEMPTS) {
            return "SMS om flytningen kunne ikke sendes";
        }
        if ("Fejlet".equals(a.reminderStatus)) {
            return "Påmindelsen kunne ikke sendes";
        }
        if ("Sender".equals(a.reminderStatus)) {
            return "Påmindelsen sendes nu";
        }
        if (Boolean.FALSE.equals(a.notify) || (client != null && Boolean.FALSE.equals(client.notify))) {
            return "Ingen SMS-påmindelse";
        }
        return null;
    }
}
