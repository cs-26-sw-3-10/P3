package cs_26_sw_3_10.P3Project.service;

import java.util.UUID;

/**
 * Én patient, som siderne viser den. Datoer og tidspunkter er allerede formateret som tekst.
 *
 * @param birthDate       fx "12-03-1985", eller null
 * @param cpr             kun de sidste 4 cifre, eller null
 * @param nextAppointment fx "Man. 2. nov. · 09:00", eller null hvis der ingen aftale er
 * @param status          Aktiv (har en næste aftale), Inaktiv (har ingen) eller Afsluttet
 * @param address         adressen; delene er null, hvis de ikke er udfyldt
 * @param consentAt       hvornår samtykket blev givet, fx "05-12-2026", eller null
 */
public record PatientRow(UUID id, String name, String birthDate, String cpr, String phone,
                         String nextAppointment, String status, Address address, String consentAt) {}
