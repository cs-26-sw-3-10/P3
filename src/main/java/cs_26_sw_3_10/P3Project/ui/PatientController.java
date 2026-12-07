package cs_26_sw_3_10.P3Project.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import cs_26_sw_3_10.P3Project.platform.export.JournalExportService;
import cs_26_sw_3_10.P3Project.service.Address;
import cs_26_sw_3_10.P3Project.service.AppointmentReminderService;
import cs_26_sw_3_10.P3Project.service.JournalService;
import cs_26_sw_3_10.P3Project.service.NoteVersion;
import cs_26_sw_3_10.P3Project.service.NoteView;
import cs_26_sw_3_10.P3Project.service.PatientRow;
import cs_26_sw_3_10.P3Project.service.PatientService;
import cs_26_sw_3_10.P3Project.ui.form.PatientForm;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/patienter")
public class PatientController {

    private static final String SMS_PHONE_ERROR =
        "SMS-påmindelser kræver et mobilnummer med 8 cifre (eller +landekode).";

    // Patienter og journalnotater i databasen (via SqlHandler)
    private final PatientService patientService;
    private final JournalService journalService;

    // Laver journalen som Word-fil
    private final JournalExportService exportService;

    // Spring giver os services automatisk (constructor injection)
    public PatientController(PatientService patientService, JournalService journalService,
                             JournalExportService exportService) {
        this.patientService = patientService;
        this.journalService = journalService;
        this.exportService = exportService;
    }

    // Viser patientlisten. q er søgeteksten, og status er filteret:
    // aktuelle (standard: aktive og inaktive), afsluttet eller alle.
    @GetMapping
    public String list(@RequestParam(defaultValue = "") String q,
                       @RequestParam(defaultValue = "aktuelle") String status,
                       Model model) {
        String search = q.trim().toLowerCase();

        List<PatientRow> result = patientService.patients().stream()
            .filter(p -> switch (status) {
                case "alle" -> true;
                case "aktuelle" -> !"Afsluttet".equalsIgnoreCase(p.status());
                default -> status.equalsIgnoreCase(p.status());
            })
            .filter(p -> search.isEmpty()
                || p.name().toLowerCase().contains(search)
                || (p.phone() != null && p.phone().replace(" ", "").contains(search.replace(" ", ""))))
            .toList();

        model.addAttribute("patients", result);
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        return "patients";
    }

    // Viser en tom formular til en ny patient
    @GetMapping("/ny")
    public String newPatient(Model model) {
        model.addAttribute("patientForm", new PatientForm());
        return "patient-form";
    }

    // Modtager formularen. Ved fejl vises den igen med fejlbeskeder; ellers gemmes patienten.
    @PostMapping
    public String create(@Valid @ModelAttribute PatientForm patientForm,
                         BindingResult result,
                         RedirectAttributes redirect) {
        // SMS-påmindelser kræver et nummer, der kan sendes SMS til
        if (patientForm.isSmsReminders() && !result.hasFieldErrors("phone")
                && AppointmentReminderService.toMsisdn(patientForm.getPhone()) == null) {
            result.rejectValue("smsReminders", "phone", SMS_PHONE_ERROR);
        }
        if (result.hasErrors()) {
            return "patient-form";
        }

        // Fødselsdato, CPR og e-mail er valgfri og gemmes som tomme, hvis de ikke er udfyldt
        patientService.addPatient(
            patientForm.getName(),
            patientForm.getBirthDate(),
            patientForm.getCpr(),
            patientForm.getPhone(),
            patientForm.getEmail(),
            new Address(patientForm.getStreet(), patientForm.getHouseNumber(), patientForm.getFloorDoor(),
                patientForm.getPostalCode(), patientForm.getCity()),
            patientForm.isConsent(),
            patientForm.isSmsReminders());

        // Beskeden vises én gang på listen efter omdirigeringen
        redirect.addFlashAttribute("message", "Patienten " + patientForm.getName().trim() + " er oprettet.");
        return "redirect:/patienter";
    }

    // Viser patientens journal. notat er id på det valgte notat; uden det vises det nyeste.
    @GetMapping("/{id}")
    public String journal(@PathVariable UUID id,
                          @RequestParam(required = false) UUID notat,
                          Model model) {
        PatientRow patient = findPatient(id);

        List<NoteView> notes = journalService.notesFor(id);
        NoteView selected = notes.stream()
            .filter(n -> notat != null && n.id().equals(notat))
            .findFirst()
            .orElse(notes.isEmpty() ? null : notes.get(0));

        model.addAttribute("patient", patient);
        model.addAttribute("notes", notes);
        model.addAttribute("selected", selected);
        model.addAttribute("smsReminders", patientService.smsReminders(id));
        return "patient-journal";
    }

    // Slår SMS-påmindelser til eller fra fra patientens side (on=true/false)
    @PostMapping("/{id}/sms")
    public String setSmsReminders(@PathVariable UUID id,
                                  @RequestParam boolean on,
                                  RedirectAttributes redirect) {
        PatientRow patient = findPatient(id);

        if (on && AppointmentReminderService.toMsisdn(patient.phone()) == null) {
            redirect.addFlashAttribute("message", SMS_PHONE_ERROR);
        } else {
            patientService.setSmsReminders(id, on);
            redirect.addFlashAttribute("message",
                on ? "SMS-påmindelser er slået til." : "SMS-påmindelser er slået fra.");
        }
        return "redirect:/patienter/" + id;
    }

    // Henter patientens journal som Word-fil. Kun signerede notater kommer med; kladder er ikke færdige.
    @GetMapping("/{id}/eksport")
    public ResponseEntity<byte[]> export(@PathVariable UUID id) throws IOException {
        PatientRow patient = findPatient(id);

        List<NoteView> signedNotes = journalService.notesFor(id).stream()
            .filter(NoteView::signed)
            .toList();

        // Alle versioner af hvert notat, så både rettelser og den oprindelige tekst kommer med
        Map<UUID, List<NoteVersion>> versions = signedNotes.stream()
            .collect(Collectors.toMap(NoteView::id, n -> journalService.versionsFor(n.id())));

        byte[] docx = exportService.journalAsDocx(patient, signedNotes, versions);

        // Id i stedet for navn, så patientens navn ikke ender i filnavnet
        String filename = "journal-" + patient.id() + "-" + LocalDate.now() + ".docx";

        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
            .cacheControl(CacheControl.noStore()) // journaldata må ikke ligge i browserens cache
            .body(docx);
    }

    private PatientRow findPatient(UUID id) {
        return patientService.patient(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patienten findes ikke"));
    }
}
