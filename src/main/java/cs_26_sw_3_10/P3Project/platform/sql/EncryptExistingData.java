package cs_26_sw_3_10.P3Project.platform.sql;

import java.sql.SQLException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;
import cs_26_sw_3_10.P3Project.platform.sql.data.JournalEntries;
import cs_26_sw_3_10.P3Project.platform.sql.data.JournalVersions;
import cs_26_sw_3_10.P3Project.platform.sql.data.TableData;
import cs_26_sw_3_10.P3Project.platform.sql.data.Users;

/**
 * Krypterer ved opstart de felter markeret med @Encrypted, der stadig står ukrypteret i
 * databasen: data fra før krypteringen blev lavet, fra scripts/demo-data.sql, eller gemt af
 * en ældre version af appen. Er alt krypteret, sker der ingenting.
 *
 * Indtil det er sket, kan appen stadig læse de ukrypterede værdier (se FieldCipher.decrypt).
 */
@Component
public class EncryptExistingData {

    private static final Logger log = LoggerFactory.getLogger(EncryptExistingData.class);

    // Alle tabeller med @Encrypted-felter. Kommer der en ny, skal den med her.
    private static final List<Class<? extends TableData>> TABLES =
        List.of(Users.class, Clients.class, JournalEntries.class, JournalVersions.class);

    // SqlHandler tages ind, så Spring har givet den DataSource og nøgle, før den bruges
    public EncryptExistingData(SqlHandler sqlHandler) {
    }

    @EventListener(ApplicationReadyEvent.class)
    public void encryptPlaintext() throws SQLException {
        for (Class<? extends TableData> table : TABLES) {
            int rows = SqlHandler.EncryptPlaintext(table);
            if (rows > 0) {
                log.info("Krypterede {} rækker i \"{}\"", rows, table.getSimpleName());
            }
        }
    }
}
