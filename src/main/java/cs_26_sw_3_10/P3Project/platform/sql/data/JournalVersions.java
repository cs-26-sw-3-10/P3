package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.sql.Timestamp;
import java.util.UUID;

/**
 * Java container for the "JournalVersions" table in the SQL database.
 * Én version af et signeret journalnotat. Version 1 er teksten, som den så ud, da notatet
 * blev signeret ("Oprindelig"); hver rettelse giver en ny version ("Rettelse").
 * Versioner ændres eller slettes aldrig.
 * Teksterne og reason er krypteret i databasen, se {@link Encrypted}.
 */
public class JournalVersions extends TableData {
    public UUID id;
    public UUID journalEntryId;
    public Integer number;
    /** Oprindelig eller Rettelse */
    public String kind;
    @Encrypted
    public String symptoms;
    @Encrypted
    public String observations;
    @Encrypted
    public String treatment;
    @Encrypted
    public String plan;
    public Timestamp savedAt;
    /** Hvorfor notatet blev rettet. Tom for den oprindelige version. */
    @Encrypted
    public String reason;

    /** Bruges af SqlHandler.Select, som udfylder felterne bagefter */
    public JournalVersions() {
    }

    public JournalVersions(UUID id, UUID journalEntryId, Integer number, String kind, String symptoms,
            String observations, String treatment, String plan, Timestamp savedAt, String reason) {
        this.id = id;
        this.journalEntryId = journalEntryId;
        this.number = number;
        this.kind = kind;
        this.symptoms = symptoms;
        this.observations = observations;
        this.treatment = treatment;
        this.plan = plan;
        this.savedAt = savedAt;
        this.reason = reason;
    }
}
