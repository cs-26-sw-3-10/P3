package cs_26_sw_3_10.P3Project.platform.twofactorauthentication;


    /* 
    private final String adminUsername;
    private final String adminPassword;

    // placeholder database: username -> password hash, username -> totp secret
    private final Map<String, String> passwordHashes = new ConcurrentHashMap<>();
    private final Map<String, String> totpSecrets = new ConcurrentHashMap<>();

    public UserService(
                       @Value("${ADMIN_USERNAME}") String adminUsername,
                       @Value("${ADMIN_PASSWORD}") String adminPassword) {
   
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    @PostConstruct
    void init() {
        passwordHashes.put(adminUsername, "{noop}" + adminPassword);
    }

    public String getPasswordHash(String name) {
        return passwordHashes.get(name);          // null if user doesn't exist
    }

    public void saveTotpSecret(String name, String secret) {
        totpSecrets.put(name, secret);
    }

    public String getTotpSecret(String name) {
        return totpSecrets.get(name);             // null if 2FA not set up
    }

    public boolean hasTotp(String name) {
        return totpSecrets.containsKey(name);
    }
     */




import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Users;

import java.sql.SQLException;
import java.util.ArrayList;
import cs_26_sw_3_10.P3Project.platform.sql.data.Users;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.UUID;




import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class UserService {

    
    private Users findUser(String name) {
        try {
                    System.out.println("LOGIN LOOKUP: [" + name + "]");
                    for (Users x : SqlHandler.Select(Users.class, "")) {
    System.out.println("USER: [" + x.name + "] length=" + x.name.length()
            + " password=[" + x.password + "] totp=[" + x.totpsecret + "]");
}
            ArrayList<Users> result =
                    SqlHandler.Select(Users.class, "\"name\" = '" + escape(name) + "'");
                    System.out.println("ROWS FOUND: " + result.size());
                    return result.isEmpty() ? null : result.get(0);
        } catch (SQLException e) {
            throw new IllegalStateException("Database error while reading user", e);
        }
    }

    /** Used by SecurityConfig to log in. */
    public String getPasswordHash(String name) {
        Users u = findUser(name);
        return u == null ? null : u.password.trim();        // field name: check Users
    }

    public String getTotpSecret(String name) {
        Users u = findUser(name);
        String secret = (u == null) ? null : u.totpsecret;   // field name: check Users
        return (secret == null || secret.isBlank()) ? null : secret;
    }

    public boolean hasTotp(String name) {
        return getTotpSecret(name) != null;
    }

    public void saveTotpSecret(String name, String secret) {
        try {
            Users update = new Users();      // all fields null except the secret
            update.totpsecret = secret;
            int rows = SqlHandler.Update(update, " \"name\" = '" + escape(name) + "'");
            if (rows == 0) throw new IllegalStateException("Unknown user: " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("Database error while saving secret", e);
        }
    }

    // Stopgap: doubles single quotes so a name can't break out of the SQL string.
    private static String escape(String s) {
        return s.replace("'", "''");
    }
}