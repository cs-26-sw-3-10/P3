package cs_26_sw_3_10.P3Project.platform.sql;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Krypterer og dekrypterer de felter, der er markeret med
 * {@link cs_26_sw_3_10.P3Project.platform.sql.data.Encrypted}. Bruges af SqlHandler.
 *
 * AES-256-GCM med nøglen DATA_ENCRYPTION_KEY fra .env (32 tilfældige bytes som base64).
 * GCM tjekker også, at værdien ikke er ændret: er den rettet i databasen, eller er nøglen
 * forkert, fejler dekrypteringen i stedet for at give forkert tekst.
 *
 * En værdi gemmes som "enc:v1:" + base64(IV + krypteret tekst). Hver kryptering får en ny
 * tilfældig IV, så den samme tekst ser forskellig ud hver gang. Tabel og kolonne bruges som
 * ekstra data (AAD), så en krypteret værdi ikke kan flyttes til en anden kolonne og virke dér.
 * "v1" gør det muligt at skifte nøgle senere.
 *
 * Mistes nøglen, kan de krypterede felter ikke læses igen. Den skal være den samme for alle,
 * der bruger den samme database.
 */
@Component
public class FieldCipher {

    static final String PREFIX = "enc:v1:";
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public FieldCipher(@Value("${DATA_ENCRYPTION_KEY:}") String base64Key) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("DATA_ENCRYPTION_KEY i .env er ikke gyldig base64");
        }
        if (raw.length != KEY_BYTES) {
            throw new IllegalStateException(
                "DATA_ENCRYPTION_KEY i .env mangler eller har forkert længde (skal være 32 bytes som base64, se .env.example)");
        }
        key = new SecretKeySpec(raw, "AES");
    }

    /** Krypterer en værdi. context er "Tabel.kolonne", fx "Clients.cpr". */
    public String encrypt(String plaintext, String context) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Kunne ikke kryptere " + context, e);
        }
    }

    /**
     * Dekrypterer en værdi. En værdi uden "enc:v1:" er gammel, ukrypteret data og gives
     * tilbage, som den er; den krypteres, næste gang appen starter (se EncryptExistingData).
     */
    public String decrypt(String stored, String context) {
        if (!isEncrypted(stored)) {
            return stored;
        }
        try {
            byte[] in = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(in, IV_BYTES, in.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Teksten og nøglen skrives ikke ud
            throw new IllegalStateException(
                "Kunne ikke dekryptere " + context + ". Er DATA_ENCRYPTION_KEY den samme som resten af gruppens?");
        }
    }

    public static boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }
}
