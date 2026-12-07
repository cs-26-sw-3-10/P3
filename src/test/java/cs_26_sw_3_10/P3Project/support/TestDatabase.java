package cs_26_sw_3_10.P3Project.support;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Properties;

import org.flywaydb.core.Flyway;
import org.postgresql.ds.PGSimpleDataSource;

import cs_26_sw_3_10.P3Project.platform.sql.FieldCipher;
import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;

/**
 * En midlertidig database til test: et nyt schema (fx p3_test_1a2b3c4d) i den database,
 * der står i .env eller i miljøvariablerne SPRING_DATASOURCE_URL/USERNAME/PASSWORD.
 *
 * Schemaet bygges med de rigtige Flyway-migreringer og slettes igen i {@link #close()},
 * så testene aldrig rører de rigtige tabeller. SqlHandler sættes op til at bruge schemaet
 * med en tilfældig krypteringsnøgle.
 *
 * Er der ingen database sat op, springes testene over (se {@link #available()}).
 *
 * <pre>
 * &#64;EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
 * class MinTest {
 *     static TestDatabase db;
 *     &#64;BeforeAll static void setUp() { db = TestDatabase.create(); }
 *     &#64;AfterAll  static void tearDown() { db.close(); }
 * }
 * </pre>
 */
public final class TestDatabase implements AutoCloseable {

    private static final Properties SETTINGS = loadSettings();

    public final PGSimpleDataSource dataSource;
    public final String schema;

    private TestDatabase(PGSimpleDataSource dataSource, String schema) {
        this.dataSource = dataSource;
        this.schema = schema;
    }

    /** Om der er en database at teste mod. Bruges af &#64;EnabledIf. */
    public static boolean available() {
        return !setting("SPRING_DATASOURCE_URL").isBlank();
    }

    /** Opretter et nyt schema, kører migreringerne og sætter SqlHandler op til det. */
    public static TestDatabase create() {
        String schema = newSchemaName();
        PGSimpleDataSource ds = dataSource(schema);
        Flyway.configure()
            .dataSource(ds)
            .schemas(schema)
            .defaultSchema(schema)
            .createSchemas(true)
            .locations("classpath:db/migration")
            .load()
            .migrate();
        new SqlHandler(ds, new FieldCipher(randomKey()));
        return new TestDatabase(ds, schema);
    }

    /** Et nyt, tilfældigt schemanavn, fx p3_test_1a2b3c4d. */
    public static String newSchemaName() {
        byte[] bytes = new byte[4];
        new SecureRandom().nextBytes(bytes);
        return "p3_test_" + HexFormat.of().formatHex(bytes);
    }

    /** En tilfældig nøgle i samme format som DATA_ENCRYPTION_KEY. */
    public static String randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    /** Databasens adresse fra .env eller miljøet, uden schema. */
    public static String url() {
        return setting("SPRING_DATASOURCE_URL");
    }

    public static String username() {
        return setting("SPRING_DATASOURCE_USERNAME");
    }

    public static String password() {
        return setting("SPRING_DATASOURCE_PASSWORD");
    }

    /** Adressen med currentSchema, til Spring (spring.datasource.url). */
    public static String urlWithSchema(String schema) {
        String url = url();
        return url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema;
    }

    /** Indlæser demodata (scripts/demo-data.sql) i schemaet. */
    public void loadDemoData() throws IOException, SQLException {
        execute(Files.readString(Path.of("scripts/demo-data.sql"), StandardCharsets.UTF_8));
    }

    public void execute(String sql) throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    /** Første kolonne i første række som tekst, fx et count(*). */
    public String queryString(String sql) throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    /** Sletter schemaet og alt i det. */
    @Override
    public void close() {
        dropSchema(schema);
    }

    /** Sletter et schema, fx et som en Spring-test har oprettet. */
    public static void dropSchema(String schema) {
        if (!schema.startsWith("p3_test_")) {
            throw new IllegalArgumentException("Sletter kun test-schemaer");
        }
        try (Connection c = dataSource(null).getConnection(); Statement st = c.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        } catch (SQLException e) {
            throw new IllegalStateException("Kunne ikke slette test-schemaet " + schema, e);
        }
    }

    private static PGSimpleDataSource dataSource(String schema) {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(url());
        ds.setUser(username());
        ds.setPassword(password());
        if (schema != null) {
            ds.setCurrentSchema(schema);
        }
        return ds;
    }

    // Miljøvariablen vinder over .env, så testene også kan køre fx på en build-server
    private static String setting(String name) {
        String fromEnv = System.getenv(name);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        return SETTINGS.getProperty(name, "").trim();
    }

    private static Properties loadSettings() {
        Properties properties = new Properties();
        Path env = Path.of(".env");
        if (Files.exists(env)) {
            try (Reader reader = Files.newBufferedReader(env, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IOException e) {
                throw new IllegalStateException("Kunne ikke læse .env", e);
            }
        }
        return properties;
    }
}
