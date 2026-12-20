package cs_26_sw_3_10.P3Project.platform.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import cs_26_sw_3_10.P3Project.platform.sql.data.Clients;
import cs_26_sw_3_10.P3Project.support.TestDatabase;

/** SqlHandler mod en rigtig database: Insert, Select, Update, Delete og kryptering. */
@EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
class SqlHandlerTest {

    private static TestDatabase db;

    @BeforeAll
    static void setUp() {
        db = TestDatabase.create();
    }

    @AfterAll
    static void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    void insertAndSelectWithEncryptedCpr() throws SQLException {
        Clients client = client("Insert Test");
        client.cpr = "4321";

        assertEquals(1, SqlHandler.Insert(client));

        Clients read = SqlHandler.Select(Clients.class, "id = ?", client.id).get(0);
        assertEquals("Insert Test", read.name);
        assertEquals("4321", read.cpr);
        assertTrue(db.queryString("SELECT cpr FROM \"Clients\" WHERE id = '" + client.id + "'").startsWith("enc:v1:"));
    }

    @Test
    void updateChangesOnlyFieldsThatAreSet() throws SQLException {
        Clients client = client("Update Test");
        client.phone = "20112233";
        SqlHandler.Insert(client);

        Clients changes = new Clients();
        changes.city = "Aalborg";
        assertEquals(1, SqlHandler.Update(changes, "id = ?", client.id));

        Clients read = SqlHandler.Select(Clients.class, "id = ?", client.id).get(0);
        assertEquals("Aalborg", read.city);
        assertEquals("20112233", read.phone, "felter, der er null i changes, bevares");
        assertEquals("Update Test", read.name);
    }

    @Test
    void setNullClearsOnlyTheGivenColumns() throws SQLException {
        Clients client = client("SetNull Test");
        client.phone = "20112233";
        client.email = "a@example.com";
        client.city = "Aalborg";
        SqlHandler.Insert(client);

        assertEquals(1, SqlHandler.SetNull(Clients.class, List.of("email", "city"), "id = ?", client.id));

        Clients read = SqlHandler.Select(Clients.class, "id = ?", client.id).get(0);
        assertNull(read.email);
        assertNull(read.city);
        assertEquals("20112233", read.phone);
    }

    @Test
    void setNullRejectsUnknownColumnsAndEmptyCondition() {
        assertThrows(SQLException.class,
            () -> SqlHandler.SetNull(Clients.class, List.of("email = 'x', city"), "id = ?", UUID.randomUUID()));
        assertThrows(SQLException.class, () -> SqlHandler.SetNull(Clients.class, List.of(), "id = ?", UUID.randomUUID()));
        assertThrows(SQLException.class, () -> SqlHandler.SetNull(Clients.class, List.of("email"), ""));
    }

    @Test
    void valuesAreParametersNotSql() throws SQLException {
        SqlHandler.Insert(client("Injection Test"));

        List<Clients> found = SqlHandler.Select(Clients.class, "name = ?", "x' OR '1'='1");

        assertTrue(found.isEmpty());
    }

    @Test
    void deleteAndUpdateNeedACondition() throws SQLException {
        Clients client = client("Delete Test");
        SqlHandler.Insert(client);

        assertThrows(SQLException.class, () -> SqlHandler.Delete(Clients.class, ""));
        assertThrows(SQLException.class, () -> SqlHandler.Update(new Clients(), ""));
        assertEquals(1, SqlHandler.Delete(Clients.class, "id = ?", client.id));
        assertTrue(SqlHandler.Select(Clients.class, "id = ?", client.id).isEmpty());
    }

    @Test
    void oldPlaintextIsEncryptedOnce() throws SQLException {
        UUID id = UUID.randomUUID();
        db.execute("INSERT INTO \"Clients\" (id, name, cpr) VALUES ('" + id + "', 'Gammel Patient', '9876')");

        int encrypted = SqlHandler.EncryptPlaintext(Clients.class);

        assertTrue(encrypted >= 1);
        assertTrue(db.queryString("SELECT cpr FROM \"Clients\" WHERE id = '" + id + "'").startsWith("enc:v1:"));
        assertEquals("9876", SqlHandler.Select(Clients.class, "id = ?", id).get(0).cpr);
        assertEquals(0, SqlHandler.EncryptPlaintext(Clients.class), "allerede krypteret data røres ikke igen");
    }

    @Test
    void callsInATransactionAreRolledBackTogether() throws SQLException {
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(db.dataSource));
        Clients first = client("Rulles Tilbage");
        Clients duplicate = client("Samme Id");
        duplicate.id = first.id;

        // Andet kald fejler (samme id), så det første må heller ikke være gemt
        assertThrows(RuntimeException.class, () -> transaction.executeWithoutResult(status -> {
            try {
                SqlHandler.Insert(first);
                SqlHandler.Insert(duplicate);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }));
        assertTrue(SqlHandler.Select(Clients.class, "id = ?", first.id).isEmpty());

        // Uden fejl gemmes begge
        Clients a = client("Gemt A");
        Clients b = client("Gemt B");
        transaction.executeWithoutResult(status -> {
            try {
                SqlHandler.Insert(a);
                SqlHandler.Insert(b);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
        assertEquals(1, SqlHandler.Select(Clients.class, "id = ?", a.id).size());
        assertEquals(1, SqlHandler.Select(Clients.class, "id = ?", b.id).size());
    }

    private static Clients client(String name) {
        Clients client = new Clients();
        client.id = UUID.randomUUID();
        client.name = name;
        return client;
    }
}
