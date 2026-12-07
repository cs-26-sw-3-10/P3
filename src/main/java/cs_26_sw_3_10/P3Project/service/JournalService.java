package cs_26_sw_3_10.P3Project.service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.JournalEntries;
import cs_26_sw_3_10.P3Project.platform.sql.data.JournalVersions;

/**
 * Journalnotater i databasen. Henter og gemmer med SqlHandler
 * (tabellerne "JournalEntries" og "JournalVersions").
 *
 * Reglerne er de samme som før:
 * - En kladde (Åbent) kan ændres frit.
 * - Et signeret notat er låst. Det kan kun rettes, og hver rettelse gemmes som en ny version.
 * - Version 1 er teksten, som den så ud, da notatet blev signeret.
 *
 * At signere og rette er to skrivninger (notatet og en version). Metoderne kører derfor i
 * én transaktion ({@code @Transactional}): fejler den ene, rulles begge tilbage, så et notat
 * aldrig bliver låst uden sin version 1, og en rettelse aldrig står i historikken uden at
 * stå i notatet.
 */
@Service
public class JournalService {

    private static final Locale DANISH = Locale.forLanguageTag("da");
    private static final DateTimeFormatter NOTE_DATE = DateTimeFormatter.ofPattern("EEE d. MMM yyyy", DANISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d. MMM yyyy, HH:mm", DANISH);

    // SqlHandler tages ind, så Spring har givet den sin DataSource, før servicen bruger den
    public JournalService(SqlHandler sqlHandler) {
    }

    // ---------------------------------------------------------------- læs

    /** Patientens notater, nyeste først. Notater fra samme dag står med det senest oprettede øverst. */
    public List<NoteView> notesFor(UUID patientId) {
        return SqlCall.execute(() -> SqlHandler.Select(JournalEntries.class,
                "clientId = ? ORDER BY entryDate DESC, created DESC", patientId))
            .stream()
            .map(JournalService::toView)
            .toList();
    }

    /** Finder et notat, men kun hvis det hører til den angivne patient. */
    public Optional<NoteView> findNote(UUID patientId, UUID noteId) {
        return SqlCall.execute(() -> SqlHandler.Select(JournalEntries.class,
                "id = ? AND clientId = ?", noteId, patientId))
            .stream()
            .findFirst()
            .map(JournalService::toView);
    }

    /** Notatets versioner, nyeste først. Den første i listen er den, journalen viser. */
    public List<NoteVersion> versionsFor(UUID noteId) {
        return SqlCall.execute(() -> SqlHandler.Select(JournalVersions.class,
                "journalEntryId = ? ORDER BY number DESC", noteId))
            .stream()
            .map(JournalService::toVersion)
            .toList();
    }

    // ---------------------------------------------------------------- skriv

    /** Tilføjer et nyt notat. Et signeret notat får tidspunktet for signeringen og sin første version. */
    @Transactional
    public NoteView addNote(UUID patientId, LocalDate date, String appointment, boolean sign,
                            String symptoms, String observations, String treatment, String plan) {
        Timestamp now = now();

        JournalEntries entry = new JournalEntries();
        entry.id = UUID.randomUUID();
        entry.clientId = patientId;
        entry.entryDate = date;
        entry.appointment = blankToNull(appointment);
        entry.status = sign ? NoteView.SIGNED : NoteView.OPEN;
        entry.symptoms = symptoms;
        entry.observations = observations;
        entry.treatment = treatment;
        entry.plan = plan;
        entry.created = now;
        entry.modified = now;
        entry.signedAt = sign ? now : null;

        SqlCall.execute(() -> SqlHandler.Insert(entry));

        if (sign) {
            insertVersion(entry.id, 1, NoteVersion.ORIGINAL, symptoms, observations, treatment, plan, now, null);
        }
        return toView(entry);
    }

    /**
     * Gemmer ændringer i en kladde. Et signeret notat er låst og kan ikke ændres,
     * så det giver en fejl, hvis man forsøger.
     */
    @Transactional
    public NoteView updateDraft(UUID noteId, LocalDate date, String appointment, boolean sign,
                                String symptoms, String observations, String treatment, String plan) {
        Timestamp now = now();

        // SqlHandler.Update springer felter over, der er null. Tom tekst gemmes derfor som "",
        // så et felt, brugeren har tømt, også bliver tomt i databasen.
        JournalEntries changes = new JournalEntries();
        changes.entryDate = date;
        changes.appointment = emptyIfNull(appointment);
        changes.status = sign ? NoteView.SIGNED : NoteView.OPEN;
        changes.symptoms = emptyIfNull(symptoms);
        changes.observations = emptyIfNull(observations);
        changes.treatment = emptyIfNull(treatment);
        changes.plan = emptyIfNull(plan);
        changes.modified = now;
        changes.signedAt = sign ? now : null;

        // "status = Åbent" i betingelsen sikrer, at et signeret notat aldrig overskrives
        int rows = SqlCall.execute(() -> SqlHandler.Update(changes, "id = ? AND status = ?", noteId, NoteView.OPEN));
        if (rows == 0) {
            throw new IllegalStateException("Notatet findes ikke, eller det er signeret og kan ikke ændres");
        }

        if (sign) {
            insertVersion(noteId, 1, NoteVersion.ORIGINAL, symptoms, observations, treatment, plan, now, null);
        }
        return entry(noteId).map(JournalService::toView).orElseThrow();
    }

    /**
     * Retter et signeret notat. Den gamle tekst bevares som en tidligere version,
     * og rettelsen bliver den nye version, som journalen viser.
     */
    @Transactional
    public NoteView addCorrection(UUID noteId, String symptoms, String observations, String treatment,
                                  String plan, String reason) {
        JournalEntries existing = entry(noteId)
            .orElseThrow(() -> new IllegalArgumentException("Notatet findes ikke: " + noteId));
        if (!NoteView.SIGNED.equals(existing.status)) {
            throw new IllegalStateException("Kun signerede notater rettes; en kladde ændres direkte");
        }

        Timestamp now = now();

        // Næste nummer efter den nyeste version. Tabellen tillader ikke to versioner med samme nummer.
        List<NoteVersion> versions = versionsFor(noteId);
        int number = versions.isEmpty() ? 1 : versions.get(0).number() + 1;
        insertVersion(noteId, number, NoteVersion.CORRECTION, symptoms, observations, treatment, plan, now,
            blankToNull(reason));

        // Notatet viser altid den nyeste tekst
        JournalEntries changes = new JournalEntries();
        changes.symptoms = emptyIfNull(symptoms);
        changes.observations = emptyIfNull(observations);
        changes.treatment = emptyIfNull(treatment);
        changes.plan = emptyIfNull(plan);
        changes.modified = now;
        changes.correctedAt = now;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", noteId));

        return entry(noteId).map(JournalService::toView).orElseThrow();
    }

    /** Sand, hvis teksten er den samme som notatets nuværende tekst. */
    public static boolean sameText(NoteView note, String symptoms, String observations, String treatment,
                                   String plan) {
        return same(note.symptoms(), symptoms) && same(note.observations(), observations)
            && same(note.treatment(), treatment) && same(note.plan(), plan);
    }

    // ---------------------------------------------------------------- hjælpemetoder

    private Optional<JournalEntries> entry(UUID noteId) {
        return SqlCall.execute(() -> SqlHandler.Select(JournalEntries.class, "id = ?", noteId))
            .stream()
            .findFirst();
    }

    private void insertVersion(UUID noteId, int number, String kind, String symptoms, String observations,
                               String treatment, String plan, Timestamp savedAt, String reason) {
        JournalVersions version = new JournalVersions(UUID.randomUUID(), noteId, number, kind,
            symptoms, observations, treatment, plan, savedAt, reason);
        SqlCall.execute(() -> SqlHandler.Insert(version));
    }

    // Oversætter en række fra "JournalEntries" til det, journalsiden viser
    private static NoteView toView(JournalEntries e) {
        return new NoteView(e.id, e.clientId, e.entryDate, label(e.entryDate), e.status,
            e.symptoms, e.observations, e.treatment, e.plan,
            format(e.signedAt), blankToNull(e.appointment), format(e.correctedAt));
    }

    // Oversætter en række fra "JournalVersions" til det, versionssiden og eksporten viser
    private static NoteVersion toVersion(JournalVersions v) {
        return new NoteVersion(v.journalEntryId, v.number, v.kind, v.symptoms, v.observations,
            v.treatment, v.plan, format(v.savedAt), v.reason);
    }

    private static Timestamp now() {
        return Timestamp.valueOf(LocalDateTime.now());
    }

    // Timestamp -> "24. okt. 2026, 09:30"
    private static String format(Timestamp time) {
        return time == null ? null : time.toLocalDateTime().format(TIME);
    }

    // "tor. 29. okt. 2026" -> "Tor. 29. okt. 2026"
    private static String label(LocalDate date) {
        String text = date.format(NOTE_DATE);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    // Tom tekst og null regnes for det samme, og mellemrum i enderne ignoreres
    private static boolean same(String a, String b) {
        return Objects.equals(blankToNull(a == null ? null : a.strip()), blankToNull(b == null ? null : b.strip()));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    private static String emptyIfNull(String text) {
        return text == null ? "" : text;
    }
}
