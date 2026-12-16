package cs_26_sw_3_10.P3Project.platform.sql;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;

import cs_26_sw_3_10.P3Project.platform.sql.data.Encrypted;
import cs_26_sw_3_10.P3Project.platform.sql.data.TableData;

/**
 * Den eneste vej til databasen. Bruger children af {@link TableData} som skabeloner for
 * tabellerne: klassens navn er tabellens navn, og de offentlige felter er kolonnerne.
 *
 * Klassen er en Spring-komponent, så den får den DataSource, Spring Boot laver ud fra
 * spring.datasource.* i application.yaml (samme forbindelse, som Flyway bruger).
 * Metoderne er stadig statiske. En service, der bruger SqlHandler, bør tage den ind i sin
 * constructor; så er Spring sikker på, at dataSource er sat, før servicen kalder den.
 *
 * Værdier i en condition skrives som ? og gives med som params, fx
 * Select(Clients.class, "id = ?", id);
 * Skriv aldrig værdier direkte ind i condition-teksten (SQL-injection).
 *
 * Felter markeret med {@link Encrypted} krypteres i Insert og Update og dekrypteres i
 * Select med {@link FieldCipher}. Krypterede kolonner må ikke bruges i en condition.
 */
@Component
public class SqlHandler {
    // SQL-kommandoerne logges på DEBUG (uden værdier). Slå til med
    // logging.level.cs_26_sw_3_10.P3Project.platform.sql.SqlHandler=DEBUG
    private static final Logger log = LoggerFactory.getLogger(SqlHandler.class);

    // Sættes af Spring, når komponenten oprettes
    static DataSource dataSource;
    static FieldCipher cipher;

    public SqlHandler(DataSource dataSource, FieldCipher cipher) {
        SqlHandler.dataSource = dataSource;
        SqlHandler.cipher = cipher;
    }

    /**
     * Execute a sql "Insert" command. Uses children of {@link TableData} as sql
     * table templates, and data containers. Felter, der er null, springes over.
     *
     * //Example of {@link Users}
     * import {@link cs_26_sw_3_10.P3Project.platform.sql.data.Users};
     * Insert(new Users("6b895175-e9d...", "Foo", "03ac674216f3e15c7...", "secret"));
     *
     * @return Amount of rows inserted
     * @param data Accepts any class that inherits from {@link TableData}
     *
     */
    public static <T extends TableData> int Insert(T data) throws SQLException {
        Connection connection = null;
        try {
            // Forbindelsen fra en igangværende transaktion, ellers en ny (se connect)
            connection = connect();

            try {
                String table = data.getClass().getSimpleName();
                Map<String, Object> map = DataClassToMap(data);
                if (map.size() <= 0)
                    throw new SQLException("No data has been given!");
                Object[] values = map.values().toArray();
                Set<String> keys = map.keySet();

                String fillInBlanks = "?,".repeat(keys.size());
                fillInBlanks = fillInBlanks.substring(0, fillInBlanks.length() - 1);
                String cmd = String.format("insert into \"%s\" (%s) values (%s)", table, String.join(",", keys),
                        fillInBlanks);
                log.debug("SQL: {}", cmd);
                PreparedStatement prepStatement = connection.prepareStatement(cmd);
                for (int i = 0; i < values.length; i++) {
                    prepStatement.setObject(i + 1, values[i]);
                }
                return prepStatement.executeUpdate();
            } catch (IllegalAccessException e) {
                throw new SQLException("Kunne ikke læse felterne i " + data.getClass().getSimpleName(), e);
            }
        } finally {
            release(connection);
        }
    }

    /**
     * Execute a sql "Select" command.
     *
     * Select(Clients.class, "");                              // alle rækker
     * Select(Clients.class, "id = ?", id);                    // én bestemt
     * Select(JournalEntries.class, "clientId = ? ORDER BY entryDate DESC", clientId);
     *
     * @param condition det, der står efter WHERE, med ? for hver værdi. Tom tekst giver alle rækker.
     * @param params    værdierne til ? i condition, i samme rækkefølge
     */
    public static <T extends TableData> ArrayList<T> Select(Class<T> type, String condition, Object... params)
            throws SQLException {
        Connection connection = null;
        try {
            String table = type.getSimpleName();
            // Forbindelsen fra en igangværende transaktion, ellers en ny (se connect)
            connection = connect();

            String cmd = String.format("SELECT * FROM \"%s\"", table);
            if (condition.length() > 0)
                cmd += " WHERE " + condition;
            log.debug("SQL: {}", cmd);
            PreparedStatement prepStatement = connection.prepareStatement(cmd);
            setParams(prepStatement, 0, params);
            ResultSet resultSet = prepStatement.executeQuery();
            return ResultSetToArrayList(resultSet, type);
        } finally {
            release(connection);
        }
    }

    /**
     * Execute a sql "Update" command. Felter, der er null i data, springes over og
     * bliver derfor ikke ændret. Brug SetNull til at tømme en kolonne.
     *
     * Update(entry, "id = ?", entry.id);
     *
     * @param condition det, der står efter WHERE, med ? for hver værdi. Må ikke være tom.
     * @param params    værdierne til ? i condition, i samme rækkefølge
     */
    public static <T extends TableData> int Update(T data, String condition, Object... params) throws SQLException {
        Connection connection = null;
        if (condition.length() <= 0)
            throw new SQLException("condition cannot be null!");
        try {
            // Forbindelsen fra en igangværende transaktion, ellers en ny (se connect)
            connection = connect();

            String table = data.getClass().getSimpleName();
            try {
                var map = DataClassToMap(data);
                if (map.size() <= 0)
                    throw new SQLException("No data has been given!");
                Object[] values = map.values().toArray();
                Set<String> keys = map.keySet();
                String cmd = String.format("update \"%s\" set %s = ? where %s", table, String.join("= ?, ", keys),
                        condition);
                log.debug("SQL: {}", cmd);
                PreparedStatement prepStatement = connection.prepareStatement(cmd);
                for (int i = 0; i < values.length; i++) {
                    prepStatement.setObject(i + 1, values[i]);
                }
                // Parametrene til condition kommer efter kolonnernes værdier
                setParams(prepStatement, values.length, params);
                return prepStatement.executeUpdate();
            } catch (IllegalAccessException e) {
                throw new SQLException("Kunne ikke læse felterne i " + table, e);
            }
        } finally {
            release(connection);
        }
    }

    /**
     * Tømmer kolonner, dvs. sætter dem til NULL. Update springer felter over, der er null, og
     * kan derfor ikke slette en værdi. Skal begge dele ske sammen, så kald dem i samme transaktion.
     *
     * SetNull(Clients.class, List.of("email", "consentAt"), "id = ?", id);
     *
     * @param columns   navne på felter i type. Andre navne afvises, så de ikke kan bruges til SQL-injection.
     * @param condition det, der står efter WHERE, med ? for hver værdi. Må ikke være tom.
     * @param params    værdierne til ? i condition, i samme rækkefølge
     */
    public static <T extends TableData> int SetNull(Class<T> type, List<String> columns, String condition,
            Object... params) throws SQLException {
        if (condition.length() <= 0)
            throw new SQLException("condition cannot be null!");
        if (columns.isEmpty())
            throw new SQLException("No columns have been given!");
        String table = type.getSimpleName();
        for (String column : columns) {
            try {
                type.getField(column);
            } catch (NoSuchFieldException e) {
                throw new SQLException("Ukendt kolonne i " + table + ": " + column, e);
            }
        }
        Connection connection = null;
        try {
            // Forbindelsen fra en igangværende transaktion, ellers en ny (se connect)
            connection = connect();

            String cmd = String.format("update \"%s\" set %s = null where %s", table,
                    String.join(" = null, ", columns), condition);
            log.debug("SQL: {}", cmd);
            PreparedStatement prepStatement = connection.prepareStatement(cmd);
            setParams(prepStatement, 0, params);
            return prepStatement.executeUpdate();
        } finally {
            release(connection);
        }
    }

    /**
     * Execute a sql "Delete" command.
     *
     * Delete(Clients.class, "id = ?", id);
     *
     * @param condition det, der står efter WHERE, med ? for hver værdi. Må ikke være tom.
     * @param params    værdierne til ? i condition, i samme rækkefølge
     */
    public static <T extends TableData> int Delete(Class<T> type, String condition, Object... params)
            throws SQLException {
        Connection connection = null;

        if (condition.length() <= 0)
            throw new SQLException("condition cannot be null!");
        try {
            // Forbindelsen fra en igangværende transaktion, ellers en ny (se connect)
            connection = connect();

            String table = type.getSimpleName();
            String cmd = String.format("delete from \"%s\" where %s", table, condition);
            log.debug("SQL: {}", cmd);
            PreparedStatement prepStatement = connection.prepareStatement(cmd);
            setParams(prepStatement, 0, params);
            return prepStatement.executeUpdate();
        } finally {
            release(connection);
        }
    }

    /*
     * Transaktioner: Kaldes SqlHandler inde i en metode med @Transactional (fx når et notat
     * signeres og version 1 gemmes), giver connect() den samme forbindelse til alle kaldene,
     * og release() lukker den ikke. Spring gemmer det hele til sidst, eller ruller det hele
     * tilbage, hvis metoden fejler. Uden for en transaktion får hvert kald sin egen
     * forbindelse, som gemmes med det samme og lukkes igen, præcis som før.
     */
    static Connection connect() throws SQLException {
        try {
            return DataSourceUtils.getConnection(dataSource);
        } catch (CannotGetJdbcConnectionException e) {
            throw new SQLException("Kunne ikke forbinde til databasen", e);
        }
    }

    static void release(Connection connection) {
        DataSourceUtils.releaseConnection(connection, dataSource);
    }

    // Sætter params ind på pladserne efter de første offset ?-tegn
    static void setParams(PreparedStatement prepStatement, int offset, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            prepStatement.setObject(offset + i + 1, params[i]);
        }
    }

    /**
     * Krypterer de eksisterende værdier i felter markeret med {@link Encrypted}, som stadig
     * står ukrypteret i tabellen (fx data fra før krypteringen eller fra scripts/demo-data.sql).
     * Kun de krypterede kolonner skrives; resten af rækken røres ikke. Tabellen skal have en id-kolonne.
     *
     * @return antal rækker, der blev krypteret
     */
    public static <T extends TableData> int EncryptPlaintext(Class<T> type) throws SQLException {
        List<Field> encrypted = new ArrayList<Field>();
        for (Field field : type.getFields()) {
            if (isEncrypted(field))
                encrypted.add(field);
        }
        if (encrypted.isEmpty())
            return 0;

        // Rækker, hvor mindst én af de krypterede kolonner ikke starter med "enc:v1:"
        List<String> checks = new ArrayList<String>();
        for (Field field : encrypted) {
            checks.add(field.getName() + " NOT LIKE '" + FieldCipher.PREFIX + "%'");
        }
        int rows = 0;
        try {
            Field idField = type.getField("id");
            for (T row : Select(type, String.join(" OR ", checks))) {
                // Select har allerede givet den læsbare tekst; Update krypterer den
                T changes = type.getDeclaredConstructor().newInstance();
                for (Field field : encrypted) {
                    field.set(changes, field.get(row));
                }
                rows += Update(changes, "id = ?", idField.get(row));
            }
        } catch (ReflectiveOperationException e) {
            throw new SQLException("Kunne ikke kryptere " + type.getSimpleName() + ": " + e.getMessage(), e);
        }
        return rows;
    }

    static boolean isEncrypted(Field field) {
        return field.isAnnotationPresent(Encrypted.class) && field.getType() == String.class;
    }

    // Tabel og kolonne, som FieldCipher binder den krypterede værdi til
    static String context(Class<?> type, Field field) {
        return type.getSimpleName() + "." + field.getName();
    }

    // Værdierne skrives ikke ud i konsollen, da de kan være CPR-numre eller journaltekst
    static <T extends TableData> Map<String, Object> DataClassToMap(T data) throws IllegalAccessException {
        Map<String, Object> map = new HashMap<String, Object>();
        Class<?> dataClass = data.getClass();
        Field[] fields = dataClass.getFields();
        for (int i = 0; i < fields.length; i++) {
            String name = fields[i].getName();
            Object value = fields[i].get(data);
            if (value == null || name == null)
                continue;
            if (isEncrypted(fields[i]))
                value = cipher.encrypt((String) value, context(dataClass, fields[i]));

            map.put(name, value);
        }
        return map;
    }

    // Kræver, at klassen har en tom constructor. Hver kolonne læses som feltets egen type (UUID, LocalDate osv.).
    static <T extends TableData> ArrayList<T> ResultSetToArrayList(ResultSet resultSet, Class<T> type)
            throws SQLException {
        ArrayList<T> resultList = new ArrayList<T>();
        while (resultSet.next()) {
            try {
                T resultContainer = type.getDeclaredConstructor().newInstance();
                Field[] fields = type.getFields();
                for (int i = 0; i < fields.length; i++) {
                    String name = fields[i].getName();
                    Object value = resultSet.getObject(name, fields[i].getType());
                    if (value != null && isEncrypted(fields[i]))
                        value = cipher.decrypt((String) value, context(type, fields[i]));
                    fields[i].set(resultContainer, value);
                }
                resultList.add(resultContainer);
            } catch (ReflectiveOperationException e) {
                // Hellere en fejl end en række, der stille mangler i resultatet
                throw new SQLException("Kunne ikke udfylde " + type.getSimpleName() + ": " + e.getMessage(), e);
            }
        }
        return resultList;
    }

}
