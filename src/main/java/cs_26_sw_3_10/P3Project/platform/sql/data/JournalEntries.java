package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Java container for the "JournalEntries" table (journalnotaterne) in the SQL database.
 * Teksten her er altid den nyeste version. Et signeret notat ændres kun med en rettelse,
 * og hver version gemmes i {@link JournalVersions}.
 * Teksterne (symptoms, observations, treatment, plan) er krypteret i databasen, se {@link Encrypted}.
 */
public class JournalEntries extends TableData {
    public UUID id;
    public UUID clientId;
    /** Den dag, behandlingen fandt sted */
    public LocalDate entryDate;
    /** Den aftale, notatet hører til, som tekst. Tom, hvis notatet ikke hører til en aftale. */
    public String appointment;
    /** Åbent eller Signeret */
    public String status;
    @Encrypted
    public String symptoms;
    @Encrypted
    public String observations;
    @Encrypted
    public String treatment;
    @Encrypted
    public String plan;
    public Timestamp created;
    public Timestamp modified;
    /** Tom, indtil notatet er signeret */
    public Timestamp signedAt;
    /** Tom, hvis notatet aldrig er rettet */
    public Timestamp correctedAt;

    /** Bruges af SqlHandler.Select, som udfylder felterne bagefter */
    public JournalEntries() {
    }

    public JournalEntries(UUID id, UUID clientId, LocalDate entryDate, String appointment, String status,
            String symptoms, String observations, String treatment, String plan,
            Timestamp created, Timestamp modified, Timestamp signedAt, Timestamp correctedAt) {
        this.id = id;
        this.clientId = clientId;
        this.entryDate = entryDate;
        this.appointment = appointment;
        this.status = status;
        this.symptoms = symptoms;
        this.observations = observations;
        this.treatment = treatment;
        this.plan = plan;
        this.created = created;
        this.modified = modified;
        this.signedAt = signedAt;
        this.correctedAt = correctedAt;
    }
}
