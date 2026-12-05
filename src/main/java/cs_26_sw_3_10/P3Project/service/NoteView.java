package cs_26_sw_3_10.P3Project.service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Ét journalnotat, som journalsiden viser det. Teksten er altid den nyeste version.
 *
 * @param dateLabel   fx "Tor. 29. okt. 2026"
 * @param status      Åbent eller Signeret
 * @param signedAt    fx "22. okt. 2026, 14:12", eller null hvis notatet ikke er signeret
 * @param appointment den aftale, notatet hører til, eller null
 * @param correctedAt tidspunktet for den seneste rettelse, eller null hvis notatet aldrig er rettet
 */
public record NoteView(UUID id, UUID patientId, LocalDate date, String dateLabel, String status,
                       String symptoms, String observations, String treatment, String plan,
                       String signedAt, String appointment, String correctedAt) {

    public static final String OPEN = "Åbent";
    public static final String SIGNED = "Signeret";

    public boolean signed() {
        return SIGNED.equals(status);
    }

    public boolean corrected() {
        return correctedAt != null;
    }
}
