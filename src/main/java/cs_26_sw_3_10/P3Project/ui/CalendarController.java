package cs_26_sw_3_10.P3Project.ui;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import cs_26_sw_3_10.P3Project.service.AppointmentService;
import cs_26_sw_3_10.P3Project.service.AppointmentService.AppointmentException;
import cs_26_sw_3_10.P3Project.service.AppointmentService.CalendarEvent;
import cs_26_sw_3_10.P3Project.service.PatientRow;
import cs_26_sw_3_10.P3Project.service.PatientService;

/**
 * Kalendersiden og de adresser, kalenderen (FullCalendar) bruger til at hente og gemme aftaler:
 * <ul>
 * <li>GET  /kalender/aftaler?start=...&amp;end=...  aftalerne i det viste tidsrum (JSON)</li>
 * <li>POST /kalender/aftaler                        book en aftale</li>
 * <li>POST /kalender/aftaler/{id}/status            skift status</li>
 * <li>POST /kalender/aftaler/{id}/slet              slet en aftale</li>
 * </ul>
 * POST-kaldene kræver CSRF-tokenet, som siden sender med.
 * Kan en handling ikke lade sig gøre, svares der 400 med {"error": "..."}.
 */
@Controller
public class CalendarController {

    private final AppointmentService appointmentService;
    private final PatientService patientService;

    public CalendarController(AppointmentService appointmentService, PatientService patientService) {
        this.appointmentService = appointmentService;
        this.patientService = patientService;
    }

    // Forsiden sender videre til kalenderen
    @GetMapping("/")
    public String home() {
        return "redirect:/kalender";
    }

    /**
     * Kalendersiden. book=1 åbner bookingvinduet med det samme, og patient vælger patienten
     * på forhånd (bruges af "Book tid" i patientjournalen).
     */
    @GetMapping("/kalender")
    public String calendar(@RequestParam(required = false) UUID patient, Model model) {
        // Kun patienter, der kan bookes (ikke afsluttede)
        List<PatientRow> patients = patientService.patients().stream()
            .filter(p -> !PatientService.CLOSED_STATUS.equalsIgnoreCase(p.status()))
            .toList();
        model.addAttribute("patients", patients);
        model.addAttribute("selectedPatient", patient);
        model.addAttribute("statuses", AppointmentService.STATUSES);
        return "calendar"; // = templates/calendar.html
    }

    @GetMapping("/kalender/aftaler")
    @ResponseBody
    public List<CalendarEvent> appointments(@RequestParam String start, @RequestParam String end) {
        return appointmentService.between(
            AppointmentService.parseCalendarTime(start), AppointmentService.parseCalendarTime(end));
    }

    @PostMapping("/kalender/aftaler")
    @ResponseBody
    public CalendarEvent book(@RequestParam(required = false) UUID patientId,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
                              @RequestParam(defaultValue = "60") int minutes) {
        return appointmentService.book(patientId, date, time, minutes);
    }

    @PostMapping("/kalender/aftaler/{id}/flyt")
    @ResponseBody
    public CalendarEvent move(@PathVariable UUID id,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
                              @RequestParam(defaultValue = "60") int minutes) {
        return appointmentService.move(id, date, time, minutes);
    }

    @PostMapping("/kalender/aftaler/{id}/status")
    public ResponseEntity<Void> setStatus(@PathVariable UUID id, @RequestParam String status) {
        appointmentService.setStatus(id, status);
        return ResponseEntity.noContent().build();
    }

    
/**
 * Tilføj, skift eller fjern patient på en eksisterende aftale.
 * Aftalens dato og tidspunkt ændres ikke.
 */
@PostMapping("/kalender/aftaler/{id}/patient")
public ResponseEntity<Void> setPatient(
        @PathVariable UUID id,
        @RequestParam(required = false) UUID patientId) {

    appointmentService.setPatient(id, patientId);

    return ResponseEntity.noContent().build();
}


    @PostMapping("/kalender/aftaler/{id}/slet")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        appointmentService.delete(id);
        return ResponseEntity.noContent().build();
    }

    // Beskeden vises i kalenderen, fx "Tidspunktet overlapper en anden aftale."
    @ExceptionHandler(AppointmentException.class)
    @ResponseBody
    public ResponseEntity<Map<String, String>> appointmentError(AppointmentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
