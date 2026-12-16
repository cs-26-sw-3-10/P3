package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.sql.Timestamp;
import java.util.UUID;

/**
 * Java container for the "Appointments" table in the SQL database.
 * Felterne hedder startTime og endTime (kolonnerne starttime og endtime), fordi "end" er
 * et reserveret ord i Postgres, og SqlHandler sætter ikke anførselstegn om kolonnenavne.
 */
public class Appointments extends TableData {
    public UUID id;
    public UUID clientId;
    public Timestamp startTime;
    public Timestamp endTime;
    public Boolean notify;
    /** Planlagt, Færdig eller Aflyst. Se AppointmentService. */
    public String status;
    /** SMS-påmindelsen: tom (ikke sendt endnu), Sender, Sendt eller Fejlet. Se AppointmentReminderService. */
    public String reminderStatus;
    public Timestamp reminderSentAt;
    public Integer reminderAttempts;
    /** SMS om en flytning: tidspunktet, patienten sidst har fået at vide. Tom, hvis der ikke mangler en besked. */
    public Timestamp movedFrom;
    /** Hvornår SMS'en om flytningen tidligst sendes. Tom, hvis der ikke mangler en besked. */
    public Timestamp moveNoticeAt;
    public Integer moveNoticeAttempts;

    /** Bruges af SqlHandler.Select, som udfylder felterne bagefter */
    public Appointments() {
    }

    public Appointments(UUID id, UUID clientId, Timestamp startTime, Timestamp endTime, Boolean notify) {
        this.id = id;
        this.clientId = clientId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.notify = notify;
    }
    public Appointments(String id, String clientId, Timestamp startTime, Timestamp endTime, Boolean notify) {
        this(UUID.fromString(id), UUID.fromString(clientId), startTime, endTime, notify);
    }
    public Appointments(String id, UUID clientId, Timestamp startTime, Timestamp endTime, Boolean notify) {
        this(UUID.fromString(id), clientId, startTime, endTime, notify);
    }
    public Appointments(UUID id, String clientId, Timestamp startTime, Timestamp endTime, Boolean notify) {
        this(id, UUID.fromString(clientId), startTime, endTime, notify);
    }

}
