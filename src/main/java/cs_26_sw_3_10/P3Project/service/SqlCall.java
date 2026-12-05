package cs_26_sw_3_10.P3Project.service;

import java.sql.SQLException;

/**
 * Et kald til SqlHandler. SqlHandler kaster SQLException, som controllerne ikke skal
 * håndtere, så execute laver den om til en IllegalStateException. Spring viser den
 * som en fejlside (500).
 *
 * <pre>
 * List&lt;Clients&gt; rows = SqlCall.execute(() -&gt; SqlHandler.Select(Clients.class, "id = ?", id));
 * </pre>
 */
@FunctionalInterface
interface SqlCall<T> {

    T run() throws SQLException;

    static <T> T execute(SqlCall<T> call) {
        try {
            return call.run();
        } catch (SQLException e) {
            throw new IllegalStateException("Databasefejl: " + e.getMessage(), e);
        }
    }
}
