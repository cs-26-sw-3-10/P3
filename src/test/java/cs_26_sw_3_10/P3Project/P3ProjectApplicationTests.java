package cs_26_sw_3_10.P3Project;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;
import cs_26_sw_3_10.P3Project.platform.sql.data.JournalVersions;
import cs_26_sw_3_10.P3Project.service.Address;
import cs_26_sw_3_10.P3Project.service.JournalService;
import cs_26_sw_3_10.P3Project.service.NoteVersion;
import cs_26_sw_3_10.P3Project.service.NoteView;
import cs_26_sw_3_10.P3Project.service.PatientDetails;
import cs_26_sw_3_10.P3Project.service.PatientService;
import cs_26_sw_3_10.P3Project.support.TestDatabase;
import jakarta.servlet.RequestDispatcher;

/**
 * Starter hele appen mod sit eget midlertidige schema og tjekker login, 2FA-kravet, CSRF
 * og kalenderens adresser gennem Spring Security, som en browser ville møde dem.
 */
@SpringBootTest
@EnabledIf("cs_26_sw_3_10.P3Project.support.TestDatabase#available")
class P3ProjectApplicationTests {

    private static final String SCHEMA = TestDatabase.newSchemaName();
    private static final String ADMIN = "test_admin";
    private static final String ADMIN_PASSWORD = TestDatabase.randomKey();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> TestDatabase.urlWithSchema(SCHEMA));
        registry.add("spring.datasource.username", TestDatabase::username);
        registry.add("spring.datasource.password", TestDatabase::password);
        registry.add("spring.flyway.schemas", () -> SCHEMA);
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("DATA_ENCRYPTION_KEY", TestDatabase::randomKey);
        registry.add("ADMIN_USERNAME", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        registry.add("SMS_REMINDERS_ENABLED", () -> "false");
        registry.add("CLINIC_PRACTITIONER_NAME", () -> "Test Behandler");
        registry.add("CLINIC_PRACTITIONER_CVR", () -> "12345678");
        registry.add("CLINIC_PRACTITIONER_PHONE", () -> "11 22 33 44");
        registry.add("CLINIC_PRACTITIONER_ADDRESS", () -> "Prøvevej 1, 9000 Aalborg");
    }

    @AfterAll
    static void dropSchema() {
        TestDatabase.dropSchema(SCHEMA);
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private PatientService patients;

    @Autowired
    private JournalService journal;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mvc;

    @BeforeEach
    void setUpMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void loginPageIsOpen() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
    }

    @Test
    void pagesRequireLogin() throws Exception {
        mvc.perform(get("/kalender"))
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/login"));
    }

    @Test
    void correctPasswordLeadsToTwoFactorSetup() throws Exception {
        mvc.perform(post("/login").param("username", ADMIN).param("password", ADMIN_PASSWORD).with(csrf()))
            .andExpect(redirectedUrl("/2fa/setup"));
    }

    @Test
    void pagesRequireTwoFactorAfterPassword() throws Exception {
        mvc.perform(get("/patienter").with(user(ADMIN)))
            .andExpect(redirectedUrl("/2fa/setup"));
    }

    @Test
    void wrongPasswordFiveTimesLocksTheUsername() throws Exception {
        for (int i = 0; i < 4; i++) {
            mvc.perform(post("/login").param("username", "gaet-mig").param("password", "forkert").with(csrf()))
                .andExpect(redirectedUrl("/login?error"));
        }
        mvc.perform(post("/login").param("username", "gaet-mig").param("password", "forkert").with(csrf()))
            .andExpect(redirectedUrl("/login?locked"));
        mvc.perform(post("/login").param("username", "gaet-mig").param("password", "forkert").with(csrf()))
            .andExpect(redirectedUrl("/login?locked"));
    }

    @Test
    void calendarFeedReturnsJson() throws Exception {
        mvc.perform(get("/kalender/aftaler").param("start", "2026-12-07").param("end", "2026-12-14")
                .with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    // Uden CSRF-token når kaldet aldrig controlleren, og der svares 403
    @Test
    void bookingWithoutCsrfTokenIsRejected() throws Exception {
        mvc.perform(post("/kalender/aftaler").param("date", "2031-03-03").param("time", "10:00")
                .with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isForbidden());
    }

    // Kalenderens fetch-kald beder om JSON og får en dansk fejltekst at vise
    @Test
    void bookingWithoutCsrfTokenGivesDanishErrorAsJson() throws Exception {
        mvc.perform(post("/kalender/aftaler").param("date", "2031-03-03").param("time", "10:00")
                .header("Accept", "application/json")
                .with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("Siden er udløbet. Genindlæs siden og prøv igen."));
    }

    // MockMvc sender ikke selv fejl videre til /error, som Tomcat gør. Derfor kaldes /error
    // direkte med den fejlkode, Tomcat ville have sat på forespørgslen.
    @Test
    void forbiddenShowsDanishErrorPage() throws Exception {
        mvc.perform(get("/error").accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(containsString("Handlingen blev afvist.")))
            .andExpect(content().string(containsString("Fejlkode: 403")));
    }

    @Test
    void notFoundShowsDanishErrorPage() throws Exception {
        mvc.perform(get("/error").accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404))
            .andExpect(status().isNotFound())
            .andExpect(content().string(containsString("Siden findes ikke.")));
    }

    @Test
    void otherErrorsShowGeneralErrorPage() throws Exception {
        mvc.perform(get("/error").accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500))
            .andExpect(status().isInternalServerError())
            .andExpect(content().string(containsString("Der skete en fejl.")))
            .andExpect(content().string(containsString("Fejlkode: 500")));
    }

    // Signering er to skrivninger: notatet låses, og version 1 gemmes. Her fejler version 1
    // (nummeret er allerede brugt), og transaktionen skal så også rulle låsningen tilbage.
    // Uden transaktion ville notatet stå som Signeret uden sin oprindelige version.
    @Test
    void failedSigningLeavesTheNoteAsDraft() throws Exception {
        UUID patient = patients.addPatient("Transaktion Test", null, null, "20112233", null,
            new Address(null, null, null, null, null), false, false).id();
        NoteView draft = journal.addNote(patient, LocalDate.of(2026, 12, 1), null, false,
            "Hovedpine", "", "", "");
        SqlHandler.Insert(new JournalVersions(UUID.randomUUID(), draft.id(), 1, NoteVersion.ORIGINAL,
            "", "", "", "", Timestamp.from(Instant.now()), null));

        assertThrows(RuntimeException.class, () -> journal.updateDraft(draft.id(), LocalDate.of(2026, 12, 1), null,
            true, "Hovedpine", "", "", ""));

        assertEquals(NoteView.OPEN, journal.findNote(patient, draft.id()).orElseThrow().status());
    }

    @Test
    void exportedJournalShowsThePractitionersDetails() throws Exception {
        UUID id = newPatient("Eksport Test");

        byte[] docx = mvc.perform(get("/patienter/" + id + "/eksport")
                .with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsByteArray();

        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(docx));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            String text = extractor.getText();
            for (String expected : List.of("Test Behandler", "CVR: 12345678", "Telefon: 11 22 33 44",
                    "Adresse: Prøvevej 1, 9000 Aalborg")) {
                assertTrue(text.contains(expected), "mangler i Word-filen: " + expected);
            }
        }
    }

    @Test
    void patientCanBeEditedThroughTheForm() throws Exception {
        UUID id = newPatient("Rediger Mig");

        mvc.perform(get("/patienter/" + id + "/rediger").with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Rediger patient")))
            .andExpect(content().string(containsString("value=\"1985-03-12\"")))
            .andExpect(content().string(containsString("action=\"/patienter/" + id + "\"")));

        mvc.perform(post("/patienter/" + id).param("name", "Rettet Navn").param("phone", "30112233")
                .with(user(ADMIN)).sessionAttr("2faVerified", true).with(csrf()))
            .andExpect(redirectedUrl("/patienter/" + id));

        assertEquals("Rettet Navn", patients.details(id).orElseThrow().name());
        assertNull(patients.details(id).orElseThrow().birthDate());
    }

    @Test
    void invalidEditShowsTheFormAgainAndSavesNothing() throws Exception {
        UUID id = newPatient("Uændret");

        mvc.perform(post("/patienter/" + id).param("name", "").param("phone", "123456789").param("smsReminders", "true")
                .with(user(ADMIN)).sessionAttr("2faVerified", true).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Navn skal udfyldes")))
            .andExpect(content().string(containsString("SMS-påmindelser kræver et mobilnummer")))
            .andExpect(content().string(containsString("Gem ændringer")));

        assertEquals("Uændret", patients.details(id).orElseThrow().name());
    }

    @Test
    void newPatientFormStillWorks() throws Exception {
        mvc.perform(get("/patienter/ny").with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Opret patient")))
            .andExpect(content().string(containsString("action=\"/patienter\"")));
    }

    @Test
    void editingAnUnknownPatientGivesNotFound() throws Exception {
        mvc.perform(get("/patienter/" + UUID.randomUUID() + "/rediger")
                .with(user(ADMIN)).sessionAttr("2faVerified", true))
            .andExpect(status().isNotFound());
    }

    // Opdateringen er to skrivninger: felterne med værdi og de tømte felter. Fejler den sidste
    // (her pga. en midlertidig regel i databasen), skal den første også rulles tilbage.
    @Test
    void failedUpdateChangesNothing() throws Exception {
        UUID id = newPatient("Før Fejl");
        jdbc.execute("ALTER TABLE \"Clients\" ADD CONSTRAINT test_email CHECK (id <> '" + id + "' OR email IS NOT NULL)");
        try {
            assertThrows(RuntimeException.class, () -> patients.updatePatient(id, new PatientDetails("Efter Fejl",
                null, null, "20112233", null, new Address(null, null, null, null, null), false, false)));
        } finally {
            jdbc.execute("ALTER TABLE \"Clients\" DROP CONSTRAINT test_email");
        }
        assertEquals("Før Fejl", patients.details(id).orElseThrow().name());
    }

    private UUID newPatient(String name) {
        return patients.addPatient(name, LocalDate.of(1985, 3, 12), null, "20112233", "test@example.com",
            new Address(null, null, null, null, null), false, false).id();
    }

    @Test
    void moveWithoutAValidTimeGivesDanishErrorAsJson() throws Exception {
        mvc.perform(post("/kalender/aftaler/" + UUID.randomUUID() + "/flyt").param("date", "2031-03-03")
                .with(user(ADMIN)).sessionAttr("2faVerified", true).with(csrf()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Vælg dato og tidspunkt."));
    }

    @Test
    void timeCanBeReservedWithoutAPatient() throws Exception {
        mvc.perform(post("/kalender/aftaler").param("date", "2031-03-04").param("time", "10:00")
                .with(user(ADMIN)).sessionAttr("2faVerified", true).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Reserveret tid"));
    }

    @Test
    void invalidBookingGivesDanishErrorAsJson() throws Exception {
        mvc.perform(post("/kalender/aftaler").param("date", "2031-03-03")
                .with(user(ADMIN)).sessionAttr("2faVerified", true).with(csrf()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Vælg dato og tidspunkt."));
    }
}
