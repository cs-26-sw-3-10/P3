package cs_26_sw_3_10.P3Project.platform.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import cs_26_sw_3_10.P3Project.support.TestDatabase;

/** Kryptering af felter med AES-256-GCM (CPR, journaltekst og 2FA-hemmelighed). */
class FieldCipherTest {

    private final FieldCipher cipher = new FieldCipher(TestDatabase.randomKey());

    @Test
    void encryptsAndDecryptsAgain() {
        String stored = cipher.encrypt("Hovedpine og ondt i nakken. Æøå", "JournalEntries.symptoms");

        assertTrue(stored.startsWith(FieldCipher.PREFIX));
        assertFalse(stored.contains("Hovedpine"));
        assertEquals("Hovedpine og ondt i nakken. Æøå", cipher.decrypt(stored, "JournalEntries.symptoms"));
    }

    @Test
    void sameTextGivesDifferentCiphertextEachTime() {
        assertNotEquals(cipher.encrypt("1234", "Clients.cpr"), cipher.encrypt("1234", "Clients.cpr"));
    }

    @Test
    void valueCannotBeMovedToAnotherColumn() {
        String cpr = cipher.encrypt("1234", "Clients.cpr");

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(cpr, "Users.totpsecret"));
    }

    @Test
    void otherKeyCannotDecrypt() {
        String stored = cipher.encrypt("1234", "Clients.cpr");
        FieldCipher otherKey = new FieldCipher(TestDatabase.randomKey());

        assertThrows(IllegalStateException.class, () -> otherKey.decrypt(stored, "Clients.cpr"));
    }

    @Test
    void changedCiphertextIsRejected() {
        String stored = cipher.encrypt("1234", "Clients.cpr");
        char last = stored.charAt(stored.length() - 3);
        String tampered = stored.substring(0, stored.length() - 3) + (last == 'A' ? 'B' : 'A')
            + stored.substring(stored.length() - 2);

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered, "Clients.cpr"));
    }

    @Test
    void oldPlaintextIsReturnedAsItIs() {
        assertEquals("1234", cipher.decrypt("1234", "Clients.cpr"));
        assertFalse(FieldCipher.isEncrypted("1234"));
        assertFalse(FieldCipher.isEncrypted(null));
    }

    @Test
    void missingOrInvalidKeyStopsTheApp() {
        assertThrows(IllegalStateException.class, () -> new FieldCipher(""));
        assertThrows(IllegalStateException.class, () -> new FieldCipher("ikke-base64!"));
        assertThrows(IllegalStateException.class, () -> new FieldCipher("c2hvcnQ="));   // for kort
    }
}
