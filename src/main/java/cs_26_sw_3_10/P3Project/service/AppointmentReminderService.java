package cs_26_sw_3_10.P3Project.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import cs_26_sw_3_10.P3Project.platform.sms.SmsException;
import cs_26_sw_3_10.P3Project.platform.sms.SmsSender;
import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Appointments;
import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;

/**
 * Sender en SMS-påmindelse til patienten ca. 24 timer før en aftale.
 *
 * Hvert 5. minut findes de aftaler, der starter om mellem 1 og 24 timer, og som ikke har fået
 * en påmindelse. Der sendes kun for planlagte aftaler (ikke aflyste eller færdige), og kun hvis
 * både patienten og aftalen har notify = true, og patienten
 * har et telefonnummer. Aftaler, der starter om under en time, får ingen påmindelse.
 *
 * Status i "Appointments".reminderstatus sættes til Sender, før SMS'en sendes, og kun hvis ingen
 * anden har taget den. Så sender to kørende apps mod samme database ikke den samme SMS to gange.
 * Fejler afsendelsen, prøves der igen ved næste kørsel, højst 3 gange i alt.
 *
 * SMS'en indeholder kun fornavn, klinikkens navn og tidspunktet, aldrig helbredsoplysninger.
 * Kører kun, når SMS_REMINDERS_ENABLED=true (se SmsConfig).
 */
@Service
@ConditionalOnProperty(name = "SMS_REMINDERS_ENABLED", havingValue = "true")
public class AppointmentReminderService {

    static final String SENDING = "Sender";
    static final String SENT = "Sendt";
    static final String FAILED = "Fejlet";
    static final int MAX_ATTEMPTS = 3;

    private static final Logger log = LoggerFactory.getLogger(AppointmentReminderService.class);
    private static final DateTimeFormatter WHEN =
        DateTimeFormatter.ofPattern("EEEE 'den' d. MMMM 'kl.' HH:mm", Locale.forLanguageTag("da"));

    private final SmsSender smsSender;
    private final String clinicName;
    private final String clinicPhone;

    // SqlHandler tages ind, så Spring har givet den sin DataSource, før servicen bruger den
    public AppointmentReminderService(SqlHandler sqlHandler, SmsSender smsSender,
            @Value("${clinic.name:Tinas Kranio Sakral Terapi}") String clinicName,
            @Value("${clinic.practitioner.phone:}") String clinicPhone) {
        this.smsSender = smsSender;
        this.clinicName = clinicName;
        this.clinicPhone = clinicPhone;
    }

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "${SMS_REMINDERS_INTERVAL:PT5M}")
    public void scheduledRun() {
        try {
            int sent = sendDueReminders();
            if (sent > 0) {
                log.info("Sendte {} SMS-påmindelser", sent);
            }
        } catch (RuntimeException e) {
            // Prøves igen ved næste kørsel
            log.error("SMS-påmindelserne fejlede: {}", e.getMessage());
        }
    }

    /** Sender de påmindelser, der skal sendes nu. Giver antallet, der blev sendt. */
    public int sendDueReminders() {
        List<Appointments> due = SqlCall.execute(() -> SqlHandler.Select(Appointments.class,
            "notify = true AND status = ?"
                + " AND startTime > now() + interval '1 hour'"
                + " AND startTime <= now() + interval '24 hours'"
                + " AND (reminderStatus IS NULL OR (reminderStatus = ? AND reminderAttempts < ?))"
                + " ORDER BY startTime",
            AppointmentService.PLANNED, FAILED, MAX_ATTEMPTS));
        int sent = 0;
        for (Appointments appointment : due) {
            if (remind(appointment)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean remind(Appointments appointment) {
        Optional<Clients> client = SqlCall.execute(() -> SqlHandler.Select(Clients.class, "id = ?", appointment.clientId))
            .stream().findFirst();
        // Patienten har ikke sagt ja til påmindelser: spring over, uden at ændre aftalen
        if (client.isEmpty() || !Boolean.TRUE.equals(client.get().notify)) {
            return false;
        }

        int attempts = appointment.reminderAttempts == null ? 0 : appointment.reminderAttempts;
        if (!claim(appointment, attempts)) {
            return false; // en anden kørende app har taget den
        }

        Long msisdn = toMsisdn(client.get().phone);
        if (msisdn == null) {
            // Prøves ikke igen; nummeret skal rettes først
            setStatus(appointment, FAILED, MAX_ATTEMPTS, null);
            log.warn("SMS-påmindelse for aftale {} ikke sendt: patienten har intet gyldigt telefonnummer", appointment.id);
            return false;
        }
        try {
            smsSender.send(msisdn, message(client.get(), appointment), appointment.id.toString());
            setStatus(appointment, SENT, attempts + 1, Timestamp.from(Instant.now()));
            log.info("SMS-påmindelse sendt for aftale {} til {}", appointment.id, SmsSender.masked(msisdn));
            return true;
        } catch (SmsException e) {
            setStatus(appointment, FAILED, attempts + 1, null);
            log.warn("SMS-påmindelse for aftale {} fejlede (forsøg {} af {}): {}",
                appointment.id, attempts + 1, MAX_ATTEMPTS, e.getMessage());
            return false;
        }
    }

    // Sætter status til Sender, men kun hvis aftalen stadig står som læst (ikke taget af en anden)
    private boolean claim(Appointments appointment, int attempts) {
        Appointments changes = new Appointments();
        changes.reminderStatus = SENDING;
        changes.reminderAttempts = attempts;
        int rows = SqlCall.execute(() -> SqlHandler.Update(changes,
            "id = ? AND reminderAttempts = ? AND (reminderStatus IS NULL OR reminderStatus = ?)",
            appointment.id, attempts, FAILED));
        return rows == 1;
    }

    private void setStatus(Appointments appointment, String status, int attempts, Timestamp sentAt) {
        Appointments changes = new Appointments();
        changes.reminderStatus = status;
        changes.reminderAttempts = attempts;
        changes.reminderSentAt = sentAt;
        SqlCall.execute(() -> SqlHandler.Update(changes, "id = ?", appointment.id));
    }

    /** Teksten i SMS'en, fx "Hej Anna. Husk din tid hos ... mandag den 7. december kl. 09:00. ..." */
    String message(Clients client, Appointments appointment) {
        String name = client.name == null ? "" : client.name.trim();
        String firstName = name.isEmpty() ? "" : " " + name.split("\\s+")[0];
        String when = appointment.startTime.toInstant().atZone(AppointmentService.ZONE).format(WHEN);
        String contact = clinicPhone.isBlank() ? "" : " på " + clinicPhone.trim();
        return "Hej" + firstName + ". Husk din tid hos " + clinicName + " " + when
            + ". Kan du ikke komme, så giv venligst besked" + contact + ".";
    }

    /**
     * Telefonnummeret som GatewayAPI vil have det: landekode og cifre, fx 4512345678.
     * 8 cifre uden landekode regnes som dansk. Giver null, hvis nummeret ikke kan bruges.
     * Bruges også af patientformularen til at tjekke, at der kan sendes SMS til nummeret.
     */
    public static Long toMsisdn(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String trimmed = phone.trim();
        boolean international = trimmed.startsWith("+") || trimmed.startsWith("00");
        String digits = trimmed.replaceAll("\\D", "");
        if (trimmed.startsWith("00")) {
            digits = digits.substring(2);
        }
        if (!international) {
            if (digits.length() != 8) {
                return null;
            }
            digits = "45" + digits;
        }
        if (digits.length() < 10 || digits.length() > 15) {
            return null;
        }
        return Long.parseLong(digits);
    }
}
