package cs_26_sw_3_10.P3Project.service;

import java.time.LocalDate;

/**
 * De oplysninger om en patient, der kan rettes på siden "Rediger patient".
 * PatientRow er det, siderne viser (formateret tekst); her er værdierne, som de skal redigeres.
 *
 * @param cpr          kun de sidste 4 cifre
 * @param consent      om der er samtykke til, at klinikken behandler oplysningerne
 * @param smsReminders om patienten vil have SMS-påmindelser før sine aftaler
 */
public record PatientDetails(String name, LocalDate birthDate, String cpr, String phone, String email,
                             Address address, boolean consent, boolean smsReminders) {}
