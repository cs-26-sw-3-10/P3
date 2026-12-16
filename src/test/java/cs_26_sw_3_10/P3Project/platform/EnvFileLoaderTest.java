package cs_26_sw_3_10.P3Project.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ByteArrayResource;

/** .env læses som UTF-8, så danske bogstaver bevares. */
class EnvFileLoaderTest {

    @Test
    void danishLettersAndEqualSignsAreKept() throws IOException {
        PropertySource<?> env = load("""
            # en kommentar
            CLINIC_PRACTITIONER_ADDRESS=Æblevej 1, 9000 Ålborg Ø
            DATA_ENCRYPTION_KEY=abc+/123=
            SMS_SENDER=
            """).get(0);

        assertEquals("Æblevej 1, 9000 Ålborg Ø", env.getProperty("CLINIC_PRACTITIONER_ADDRESS"));
        assertEquals("abc+/123=", env.getProperty("DATA_ENCRYPTION_KEY"));
        assertEquals("", env.getProperty("SMS_SENDER"));
    }

    @Test
    void emptyFileGivesNoSettings() throws IOException {
        assertTrue(load("# kun en kommentar\n").isEmpty());
    }

    private static List<PropertySource<?>> load(String text) throws IOException {
        return new EnvFileLoader().load(".env", new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8)));
    }
}
