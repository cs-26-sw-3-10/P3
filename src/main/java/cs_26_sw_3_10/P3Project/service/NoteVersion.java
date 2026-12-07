package cs_26_sw_3_10.P3Project.service;

import java.util.UUID;

/**
 * Én version af et signeret notat. Version 1 er teksten, som den så ud, da notatet blev
 * signeret; hver rettelse giver en ny version. Versioner ændres eller slettes aldrig.
 *
 * @param kind    Oprindelig eller Rettelse
 * @param savedAt fx "24. okt. 2026, 09:30"
 * @param reason  hvorfor notatet blev rettet, eller null
 */
public record NoteVersion(UUID noteId, int number, String kind, String symptoms, String observations,
                          String treatment, String plan, String savedAt, String reason) {

    public static final String ORIGINAL = "Oprindelig";
    public static final String CORRECTION = "Rettelse";
}
