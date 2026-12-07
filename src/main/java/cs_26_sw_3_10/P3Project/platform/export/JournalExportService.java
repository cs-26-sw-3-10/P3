package cs_26_sw_3_10.P3Project.platform.export;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.apache.poi.util.Units;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.Borders;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTable.XWPFBorderType;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableCell.XWPFVertAlign;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTFonts;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSimpleField;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import cs_26_sw_3_10.P3Project.service.NoteVersion;
import cs_26_sw_3_10.P3Project.service.NoteView;
import cs_26_sw_3_10.P3Project.service.PatientRow;

/**
 * Laver en Word-fil (.docx) med en patients journal.
 *
 * Opbygning: logo og titel, behandlerens og patientens oplysninger, et overblik og
 * derefter hvert journalnotat med alle dets versioner, nyeste først (rettelser før den
 * oprindelige tekst). Sidetal står nederst til højre.
 *
 * Servicen henter ikke selv data, men får patienten, notaterne og versionerne ind som
 * parametre (typerne fra pakken service), som controlleren henter med PatientService og
 * JournalService.
 */
@Service
public class JournalExportService {

    private static final String FONT = "Times New Roman";
    private static final String LOGO = "static/images/tinas-logo.png";

    // Datoer i dokumentet skrives som 29/10/2026
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // Sådan står tidspunkter i NoteVersion.savedAt, fx "24. okt. 2026, 09:30"
    private static final DateTimeFormatter SAVED_AT =
        DateTimeFormatter.ofPattern("d. MMM yyyy, HH:mm", Locale.forLanguageTag("da"));

    // Indrykning i twips (1 cm = 567)
    private static final int INDENT_LABEL = 284;
    private static final int INDENT_TEXT = 567;

    // Behandlerens oplysninger. Kan sættes i application.yaml under clinic.*; ellers bruges standardværdierne.
    private final String clinicName;
    private final String practitionerName;
    private final String practitionerCvr;
    private final String practitionerPhone;
    private final String practitionerAddress;

    public JournalExportService(
            @Value("${clinic.name:Tinas Kranio Sakral Terapi}") String clinicName,
            @Value("${clinic.practitioner.name:Tina}") String practitionerName,
            @Value("${clinic.practitioner.cvr:}") String practitionerCvr,
            @Value("${clinic.practitioner.phone:}") String practitionerPhone,
            @Value("${clinic.practitioner.address:}") String practitionerAddress) {
        this.clinicName = clinicName;
        this.practitionerName = practitionerName;
        this.practitionerCvr = practitionerCvr;
        this.practitionerPhone = practitionerPhone;
        this.practitionerAddress = practitionerAddress;
    }

    /**
     * Bygger dokumentet og returnerer det som bytes, klar til at sende til browseren.
     *
     * @param notes    de notater, der skal med (controlleren sender kun de signerede)
     * @param versions notatets versioner pr. notat-id, nyeste først
     */
    public byte[] journalAsDocx(PatientRow patient, List<NoteView> notes,
                                Map<UUID, List<NoteVersion>> versions) throws IOException {
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            setDefaultFont(doc);
            addPageNumbers(doc);

            titleBlock(doc);
            rule(doc);
            infoBlock(doc, patient);
            rule(doc);

            // Ældste notat først, så nummereringen følger behandlingsforløbet.
            // notes kommer nyeste først; vendes listen, står notater fra samme dag i den rækkefølge, de blev skrevet.
            List<NoteView> chronological = new ArrayList<>(notes);
            Collections.reverse(chronological);
            chronological.sort(Comparator.comparing(NoteView::date));

            int noteCount = chronological.stream()
                .mapToInt(n -> Math.max(1, versionsOf(n, versions).size()))
                .sum();
            overview(doc, chronological.size(), noteCount);
            rule(doc);

            if (chronological.isEmpty()) {
                text(doc, "Patienten har ingen signerede journalnotater.", INDENT_LABEL, 11, false, false, 120);
            }

            for (int i = 0; i < chronological.size(); i++) {
                NoteView note = chronological.get(i);
                List<NoteVersion> noteVersions = versionsOf(note, versions);

                for (int v = 0; v < noteVersions.size(); v++) {
                    // Hvert nyt journalnotat starter på en ny side; versionerne af samme notat følger efter hinanden
                    boolean newPage = i > 0 && v == 0;
                    version(doc, i + 1, note, noteVersions.get(v), newPage);
                }
            }

            doc.write(out);
            return out.toByteArray();
        }
    }

    // ---------------------------------------------------------------- dokumentets dele

    // Logo til venstre, klinikkens navn og "Patientjournal" i midten
    private void titleBlock(XWPFDocument doc) throws IOException {
        XWPFTable table = doc.createTable(1, 3);
        table.setWidth("100%");
        noBorders(table);

        XWPFTableCell logoCell = table.getRow(0).getCell(0);
        XWPFTableCell titleCell = table.getRow(0).getCell(1);
        table.getRow(0).getCell(2).setWidth("20%");
        logoCell.setWidth("20%");
        titleCell.setWidth("60%");
        titleCell.setVerticalAlignment(XWPFVertAlign.CENTER);

        ClassPathResource logo = new ClassPathResource(LOGO);
        if (logo.exists()) {
            try (InputStream in = logo.getInputStream()) {
                // Logoet er 1536 x 1024 px, så forholdet 3:2 bevares
                logoCell.getParagraphs().get(0).createRun()
                    .addPicture(in, Document.PICTURE_TYPE_PNG, "logo.png", Units.toEMU(90), Units.toEMU(60));
            } catch (Exception e) {
                // Uden logo er dokumentet stadig brugbart
            }
        }

        XWPFParagraph title = titleCell.getParagraphs().get(0);
        title.setAlignment(ParagraphAlignment.CENTER);
        title.setSpacingAfter(120);
        run(title, clinicName, 20, true, false);

        XWPFParagraph subtitle = titleCell.addParagraph();
        subtitle.setAlignment(ParagraphAlignment.CENTER);
        run(subtitle, "Patientjournal", 16, false, true);
    }

    // To kolonner: behandleren til venstre og patienten til højre, med en grå streg imellem
    private void infoBlock(XWPFDocument doc, PatientRow patient) {
        XWPFTable table = doc.createTable(1, 2);
        table.setWidth("100%");
        noBorders(table);
        table.setInsideVBorder(XWPFBorderType.SINGLE, 12, 0, "999999");

        XWPFTableCell practitioner = table.getRow(0).getCell(0);
        XWPFTableCell patientCell = table.getRow(0).getCell(1);
        practitioner.setWidth("50%");
        patientCell.setWidth("50%");

        String cpr = isBlank(patient.cpr()) ? null : "CPR: …-" + patient.cpr();

        cellLines(practitioner, List.of(
            "Behandler:",
            practitionerName,
            "CVR: " + orDash(practitionerCvr),
            "Telefon: " + orDash(practitionerPhone),
            "Adresse: " + orDash(practitionerAddress),
            "Udskrevet: " + LocalDate.now().format(DATE)));

        cellLines(patientCell, java.util.stream.Stream.of(
                "Patient:",
                patient.name(),
                "Født: " + orDash(patient.birthDate()),
                cpr,
                "Telefon: " + orDash(patient.phone()),
                patient.address() == null || patient.address().isEmpty() ? null
                    : "Adresse: " + patient.address().oneLine())
            .filter(s -> s != null)
            .toList());
    }

    private void overview(XWPFDocument doc, int treatments, int notes) {
        text(doc, "Overblik:", INDENT_LABEL, 16, false, false, 200);
        text(doc, treatments + " behandling(er)", INDENT_TEXT, 12, false, false, 80);
        text(doc, notes + " notat(er)", INDENT_TEXT, 12, false, false, 240);
    }

    // Én version af et journalnotat
    private void version(XWPFDocument doc, int number, NoteView note, NoteVersion version, boolean newPage) {
        boolean correction = "Rettelse".equals(version.kind());

        XWPFParagraph heading = doc.createParagraph();
        heading.setPageBreak(newPage);
        heading.setSpacingBefore(newPage ? 0 : 360);
        heading.setSpacingAfter(120);
        heading.setKeepNext(true);
        run(heading, number + ". Journalnotat ", 16, false, false);
        run(heading, "*" + (correction ? "Rettelse" : "Oprindelig") + "*", 16, true, false);

        if (correction) {
            text(doc, "Dato for rettelse: " + toDate(version.savedAt()), INDENT_TEXT, 11, false, false, 60);
        }
        text(doc, "Dato for oprindelse: " + note.date().format(DATE), INDENT_TEXT, 11, false, false, 60);

        // Begrundelsen for rettelsen vises i kursiv, så den skiller sig ud fra journalteksten
        if (correction && !isBlank(version.reason())) {
            text(doc, "*" + version.reason() + "*", INDENT_TEXT, 11, false, true, 60);
        }

        section(doc, "Symptom(er):", version.symptoms());
        section(doc, "Observation(er):", version.observations());
        section(doc, "Udført behandling:", version.treatment());
        section(doc, "Plan:", version.plan());
    }

    private void section(XWPFDocument doc, String label, String body) {
        XWPFParagraph title = doc.createParagraph();
        title.setIndentationLeft(INDENT_LABEL);
        title.setSpacingBefore(200);
        title.setSpacingAfter(80);
        title.setKeepNext(true);
        run(title, label, 13, false, false);

        // Word forstår ikke \n i en tekst, så hver linje får sit eget linjeskift
        XWPFParagraph content = doc.createParagraph();
        content.setIndentationLeft(INDENT_TEXT);
        XWPFRun run = run(content, null, 11, false, false);
        String[] lines = orDash(body).split("\\R");
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                run.addBreak();
            }
            run.setText(lines[i]);
        }
    }

    // ---------------------------------------------------------------- hjælpemetoder

    /** Notatets versioner. Har et signeret notat ingen versioner, bruges dets nuværende tekst som den oprindelige. */
    private static List<NoteVersion> versionsOf(NoteView note, Map<UUID, List<NoteVersion>> versions) {
        List<NoteVersion> list = versions.getOrDefault(note.id(), List.of());
        if (!list.isEmpty()) {
            return list;
        }
        return List.of(new NoteVersion(note.id(), 1, "Oprindelig", note.symptoms(), note.observations(),
            note.treatment(), note.plan(), note.signedAt(), null));
    }

    // Times New Roman i hele dokumentet, også i sidetallet
    private static void setDefaultFont(XWPFDocument doc) {
        CTFonts fonts = CTFonts.Factory.newInstance();
        fonts.setAscii(FONT);
        fonts.setHAnsi(FONT);
        fonts.setCs(FONT);
        fonts.setEastAsia(FONT);
        doc.createStyles().setDefaultFonts(fonts);
    }

    // Sidetal nederst til højre. Word udfylder feltet PAGE, når dokumentet åbnes.
    private static void addPageNumbers(XWPFDocument doc) {
        XWPFFooter footer = doc.createFooter(HeaderFooterType.DEFAULT);
        XWPFParagraph paragraph = footer.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.RIGHT);
        CTSimpleField field = paragraph.getCTP().addNewFldSimple();
        field.setInstr("PAGE");
        field.addNewR().addNewT().setStringValue("1");
    }

    // En tyk vandret streg hen over siden
    private static void rule(XWPFDocument doc) {
        XWPFParagraph p = doc.createParagraph();
        p.setBorderBottom(Borders.THICK);
        p.setSpacingAfter(200);
    }

    private static void cellLines(XWPFTableCell cell, List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            XWPFParagraph p = i == 0 ? cell.getParagraphs().get(0) : cell.addParagraph();
            p.setAlignment(ParagraphAlignment.CENTER);
            p.setSpacingAfter(0);
            run(p, lines.get(i), 11, false, false);
        }
    }

    private static void text(XWPFDocument doc, String text, int indent, int size,
                             boolean bold, boolean italic, int spacingAfter) {
        XWPFParagraph p = doc.createParagraph();
        p.setIndentationLeft(indent);
        p.setSpacingAfter(spacingAfter);
        run(p, text, size, bold, italic);
    }

    private static XWPFRun run(XWPFParagraph p, String text, int size, boolean bold, boolean italic) {
        XWPFRun run = p.createRun();
        run.setFontSize(size);
        run.setBold(bold);
        run.setItalic(italic);
        if (text != null) {
            run.setText(text);
        }
        return run;
    }

    private static void noBorders(XWPFTable table) {
        table.setTopBorder(XWPFBorderType.NONE, 0, 0, "auto");
        table.setBottomBorder(XWPFBorderType.NONE, 0, 0, "auto");
        table.setLeftBorder(XWPFBorderType.NONE, 0, 0, "auto");
        table.setRightBorder(XWPFBorderType.NONE, 0, 0, "auto");
        table.setInsideHBorder(XWPFBorderType.NONE, 0, 0, "auto");
        table.setInsideVBorder(XWPFBorderType.NONE, 0, 0, "auto");
    }

    // "24. okt. 2026, 09:30" -> "24/10/2026". Kan teksten ikke læses, vises den som den er.
    private static String toDate(String savedAt) {
        if (isBlank(savedAt)) {
            return "–";
        }
        try {
            return LocalDateTime.parse(savedAt, SAVED_AT).format(DATE);
        } catch (DateTimeParseException e) {
            return savedAt;
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static String orDash(String text) {
        return isBlank(text) ? "–" : text;
    }
}
