package cs_26_sw_3_10.P3Project.platform.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** Spærring efter for mange forkerte forsøg ved login og 2FA. */
class LoginAttemptServiceTest {

    private static final String IP = "10.0.0.1";

    private final TestClock clock = new TestClock();
    private final LoginAttemptService service = new LoginAttemptService(clock);

    @Test
    void usernameIsLockedAfterFiveFailures() {
        failLogin("tina", 4);
        assertFalse(service.loginBlocked("tina", IP));

        failLogin("tina", 1);
        assertTrue(service.loginBlocked("tina", IP));
        assertFalse(service.loginBlocked("anden", "10.0.0.2"), "andre brugere påvirkes ikke");
    }

    @Test
    void lockEndsAfterFifteenMinutes() {
        failLogin("tina", 5);

        clock.advance(LoginAttemptService.LOCK_TIME.minusSeconds(1));
        assertTrue(service.loginBlocked("tina", IP));

        clock.advance(Duration.ofSeconds(2));
        assertFalse(service.loginBlocked("tina", IP));
    }

    @Test
    void oldFailuresAreForgotten() {
        failLogin("tina", 4);
        clock.advance(LoginAttemptService.LOCK_TIME.plusMinutes(1));

        failLogin("tina", 1);
        assertFalse(service.loginBlocked("tina", IP));
    }

    @Test
    void correctPasswordResetsTheCounter() {
        failLogin("tina", 4);
        service.loginSucceeded("tina");

        failLogin("tina", 4);
        assertFalse(service.loginBlocked("tina", IP));
    }

    @Test
    void ipAddressIsLockedAfterTwentyFailuresAcrossUsernames() {
        for (int i = 0; i < 19; i++) {
            service.loginFailed("bruger" + i, IP);
        }
        assertFalse(service.loginBlocked("ny-bruger", IP));

        service.loginFailed("bruger19", IP);
        assertTrue(service.loginBlocked("ny-bruger", IP));
        assertFalse(service.loginBlocked("ny-bruger", "10.0.0.2"), "andre IP-adresser påvirkes ikke");
    }

    @Test
    void twoFactorIsLockedAfterFiveWrongCodes() {
        for (int i = 0; i < 4; i++) {
            assertFalse(service.twoFactorFailed("tina"));
        }
        assertTrue(service.twoFactorFailed("tina"));
        assertTrue(service.twoFactorBlocked("tina"));
        assertFalse(service.twoFactorBlocked("anden"));
    }

    @Test
    void correctTwoFactorCodeResetsTheCounter() {
        for (int i = 0; i < 4; i++) {
            service.twoFactorFailed("tina");
        }
        service.twoFactorSucceeded("tina");

        assertFalse(service.twoFactorFailed("tina"));
    }

    private void failLogin(String username, int times) {
        for (int i = 0; i < times; i++) {
            service.loginFailed(username, IP);
        }
    }

    /** Et ur, som testen selv kan stille frem. */
    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-05T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
