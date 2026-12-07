package cs_26_sw_3_10.P3Project.platform.security;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.Users;

/**
 * Brugerne, der kan logge ind, og deres 2FA-hemmeligheder. Alt ligger i tabellen "Users"
 * og hentes og gemmes med SqlHandler.
 *
 * Spring Security bruger loadUserByUsername ved login og sammenligner kodeordet med
 * PasswordEncoder fra SecurityConfig. Kodeord gemmes som bcrypt ({bcrypt}...); kodeord i
 * andre formater kan ikke bruges til at logge ind.
 *
 * 2FA-hemmeligheden gemmes i "Users".totpsecret, så den overlever en genstart. Før lå den
 * kun i hukommelsen, og efter en genstart kunne den, der kendte kodeordet, registrere sin
 * egen authenticator-app. Den er krypteret i databasen (@Encrypted i Users), og SqlHandler
 * krypterer og dekrypterer den, så denne klasse ser den som almindelig tekst.
 */
@Service
public class UserService implements UserDetailsService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private static final String BCRYPT_PREFIX = "{bcrypt}";

    private final PasswordEncoder passwordEncoder;
    private final String adminUsername;
    private final String adminPassword;

    // SqlHandler tages ind, så Spring har givet den sin DataSource, før servicen bruger den
    public UserService(SqlHandler sqlHandler,
                       PasswordEncoder passwordEncoder,
                       @Value("${ADMIN_USERNAME:}") String adminUsername,
                       @Value("${ADMIN_PASSWORD:}") String adminPassword) {
        this.passwordEncoder = passwordEncoder;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    /**
     * Sørger for, at brugeren fra ADMIN_USERNAME og ADMIN_PASSWORD i .env kan logge ind.
     * Findes brugeren ikke, oprettes den. Findes den med et kodeord, der ikke er bcrypt
     * (og derfor ikke kan bruges), får den ADMIN_PASSWORD som bcrypt. Et bcrypt-kodeord
     * overskrives aldrig, så et kodeord, der er skiftet i databasen, bevares.
     *
     * Kører, når appen er helt startet, så Flyway har gjort tabellen klar først.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void ensureAdminUser() {
        if (isBlank(adminUsername) || isBlank(adminPassword)) {
            return;
        }
        Optional<Users> existing = find(adminUsername);
        if (existing.isEmpty()) {
            createUser(adminUsername, adminPassword);
            log.info("Oprettede brugeren fra ADMIN_USERNAME i databasen");
        } else if (!isBcrypt(existing.get().password)) {
            setPassword(adminUsername, adminPassword);
            log.info("Brugeren fra ADMIN_USERNAME havde et kodeord, der ikke kunne bruges; det er nu sat fra ADMIN_PASSWORD");
        }
    }

    // ---------------------------------------------------------------- login

    /** Bruges af Spring Security ved login. */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Users user = find(username).orElseThrow(() -> new UsernameNotFoundException("Ukendt bruger"));
        return User.withUsername(user.name)
            .password(user.password == null ? "" : user.password)
            .roles("USER")
            .build();
    }

    /** Opretter en bruger. Kodeordet gemmes som bcrypt. */
    public void createUser(String name, String rawPassword) {
        Users user = new Users(UUID.randomUUID(), name, passwordEncoder.encode(rawPassword), null);
        sql(() -> SqlHandler.Insert(user));
    }

    /** Skifter en brugers kodeord. Kodeordet gemmes som bcrypt. */
    public void setPassword(String name, String rawPassword) {
        Users changes = new Users();
        changes.password = passwordEncoder.encode(rawPassword);
        updateExisting(name, changes);
    }

    // ---------------------------------------------------------------- 2FA

    public void saveTotpSecret(String name, String secret) {
        Users changes = new Users();
        changes.totpsecret = secret;
        updateExisting(name, changes);
    }

    /** Brugerens 2FA-hemmelighed, eller null hvis 2FA ikke er sat op. */
    public String getTotpSecret(String name) {
        return find(name)
            .map(u -> u.totpsecret)
            .filter(secret -> !isBlank(secret))
            .orElse(null);
    }

    public boolean hasTotp(String name) {
        return getTotpSecret(name) != null;
    }

    // ---------------------------------------------------------------- hjælpemetoder

    private Optional<Users> find(String name) {
        return sql(() -> SqlHandler.Select(Users.class, "name = ?", name)).stream().findFirst();
    }

    // SqlHandler.Update springer null-felter over, så kun de felter, der er sat i changes, ændres
    private void updateExisting(String name, Users changes) {
        int rows = sql(() -> SqlHandler.Update(changes, "name = ?", name));
        if (rows == 0) {
            throw new IllegalStateException("Brugeren findes ikke");
        }
    }

    private static boolean isBcrypt(String password) {
        return password != null && password.startsWith(BCRYPT_PREFIX);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private interface SqlCall<T> {
        T run() throws SQLException;
    }

    // SqlHandler kaster SQLException; Spring Security viser en databasefejl ved login som en fejl ved login
    private static <T> T sql(SqlCall<T> call) {
        try {
            return call.run();
        } catch (SQLException e) {
            throw new IllegalStateException("Databasefejl: " + e.getMessage(), e);
        }
    }
}
