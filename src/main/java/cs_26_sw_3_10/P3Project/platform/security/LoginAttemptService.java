package cs_26_sw_3_10.P3Project.platform.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Tæller mislykkede forsøg ved login og 2FA og spærrer i en periode, når der er for mange.
 * Det gør det umuligt at gætte et kodeord eller en 6-cifret 2FA-kode ved at prøve mange gange.
 *
 * Der tælles pr. nøgle:
 * <ul>
 * <li>brugernavn ved login: 5 forkerte på 15 minutter spærrer brugernavnet i 15 minutter</li>
 * <li>IP-adresse ved login: 20 forkerte på 15 minutter spærrer adressen i 15 minutter, så
 *     én computer ikke kan prøve mange brugernavne</li>
 * <li>bruger ved 2FA: 5 forkerte koder på 15 minutter spærrer 2FA i 15 minutter. Tælleren
 *     følger brugeren, ikke sessionen, så man ikke får nye forsøg ved at logge ind igen.</li>
 * </ul>
 * Ukendte brugernavne tælles på samme måde som rigtige, så man ikke kan se, hvilke der findes.
 *
 * Tællerne ligger i hukommelsen og nulstilles, når appen genstarter. Det er nok, så længe
 * appen kører på én server.
 */
@Service
public class LoginAttemptService {

    /** Hvor længe en spærring varer, og hvor langt tilbage forsøg tælles. */
    public static final Duration LOCK_TIME = Duration.ofMinutes(15);

    static final int MAX_USER_FAILURES = 5;
    static final int MAX_IP_FAILURES = 20;
    static final int MAX_2FA_FAILURES = 5;

    // Ryd udløbne tællere op, når der er så mange, så hukommelsen ikke vokser uden grænse
    private static final int CLEANUP_SIZE = 10_000;

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginAttemptService() {
        this(Clock.systemUTC());
    }

    /** Til test, så tiden kan styres. */
    LoginAttemptService(Clock clock) {
        this.clock = clock;
    }

    // ---------------------------------------------------------------- login

    /** Er login spærret for dette brugernavn eller denne IP-adresse? */
    public boolean loginBlocked(String username, String ip) {
        return isBlocked(userKey(username)) || isBlocked(ipKey(ip));
    }

    /** Et forkert kodeord eller et ukendt brugernavn. */
    public void loginFailed(String username, String ip) {
        failed(userKey(username), MAX_USER_FAILURES);
        failed(ipKey(ip), MAX_IP_FAILURES);
    }

    /** Rigtigt kodeord. Nulstiller brugernavnet, men ikke IP-adressen. */
    public void loginSucceeded(String username) {
        attempts.remove(userKey(username));
    }

    // ---------------------------------------------------------------- 2FA

    public boolean twoFactorBlocked(String username) {
        return isBlocked(twoFactorKey(username));
    }

    /** En forkert 2FA-kode. Giver true, hvis brugeren nu er spærret. */
    public boolean twoFactorFailed(String username) {
        failed(twoFactorKey(username), MAX_2FA_FAILURES);
        return twoFactorBlocked(username);
    }

    public void twoFactorSucceeded(String username) {
        attempts.remove(twoFactorKey(username));
    }

    // ---------------------------------------------------------------- tællerne

    private boolean isBlocked(String key) {
        Attempts a = attempts.get(key);
        return a != null && a.lockedUntil != null && clock.instant().isBefore(a.lockedUntil);
    }

    private void failed(String key, int max) {
        Instant now = clock.instant();
        attempts.compute(key, (k, a) -> {
            // Ny tæller, hvis der ikke er nogen, eller hvis de gamle forsøg er udløbet
            if (a == null || now.isAfter(a.windowStart.plus(LOCK_TIME)) && !isLocked(a, now)) {
                a = new Attempts(now);
            }
            a.failures++;
            if (a.failures >= max && !isLocked(a, now)) {
                a.lockedUntil = now.plus(LOCK_TIME);
            }
            return a;
        });
        if (attempts.size() > CLEANUP_SIZE) {
            attempts.values().removeIf(a -> !isLocked(a, now) && now.isAfter(a.windowStart.plus(LOCK_TIME)));
        }
    }

    private static boolean isLocked(Attempts a, Instant now) {
        return a.lockedUntil != null && now.isBefore(a.lockedUntil);
    }

    private static String userKey(String username) {
        return "user:" + (username == null ? "" : username);
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private static String twoFactorKey(String username) {
        return "2fa:" + username;
    }

    private static final class Attempts {
        final Instant windowStart;
        int failures;
        Instant lockedUntil;

        Attempts(Instant windowStart) {
            this.windowStart = windowStart;
        }
    }
}
