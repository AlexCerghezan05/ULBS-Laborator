package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.auth.AppPrincipal;
import ro.ulbs.p21.invoices.ReminderService.LogRow;
import ro.ulbs.p21.invoices.ReminderService.Outcome;
import ro.ulbs.p21.invoices.ReminderService.State;
import ro.ulbs.p21.web.ApiException;

/**
 * Reminder-ele de plată ale unei facturi (D-022, D-072, C-002): starea butonului „Trimite reminder”
 * și jurnalul (citire, toate rolurile, D-012), trimiterea manuală (Admin, Operator).
 */
@RestController
class ReminderController {

    private static final String ERR = "#/components/schemas/ApiError";
    private static final String ROW = """
            {"id":7,"sentAt":"2026-12-01T10:42:05.123+02:00","recipient":"contabilitate@exemplu.ro","kind":"MANUAL",\
            "sentBy":"Ion Ionescu","status":"OK","error":null}""";

    private final ReminderService service;

    ReminderController(ReminderService service) {
        this.service = service;
    }

    @Operation(summary = "Reminder-ele unei facturi",
            description = "Dacă se poate trimite acum un reminder și de ce nu (reason: EMAIL_NOT_CONFIGURED, NO_CLIENT_EMAIL, "
                    + "NOT_PAYABLE, ALREADY_SENT_TODAY sau null), destinatarul (emailul curent al clientului) și jurnalul, "
                    + "cele mai vechi primele. kind: MANUAL | AUTO; status: OK | ERROR, cu mesajul erorii.")
    @ApiResponse(responseCode = "200", description = "Starea și jurnalul.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "{\"emailConfigured\":true,\"clientId\":3,\"recipient\":\"contabilitate@exemplu.ro\","
                    + "\"canSend\":false,\"reason\":\"ALREADY_SENT_TODAY\",\"log\":[" + ROW + "]}")))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices/{id}/reminders")
    State state(@PathVariable long id) {
        return service.state(id);
    }

    @Operation(summary = "Trimite un reminder de plată",
            description = "Email către clientul facturii, cu seria și numărul, data, termenul, restul de plată în moneda facturii și "
                    + "PDF-ul atașat. Doar pe o factură cu rest de plată, la un client cu email, cel mult un reminder reușit pe zi. "
                    + "O eroare a serverului de email apare în jurnal ca ERROR (502).")
    @ApiResponse(responseCode = "201", description = "Reminder-ul trimis, rândul din jurnal.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = ROW)))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "409", description = "Reminder-ul nu se trimite.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "EMAIL_NOT_CONFIGURED", value = "{\"error\":\"EMAIL_NOT_CONFIGURED\"}"),
                    @ExampleObject(name = "NO_CLIENT_EMAIL", value = "{\"error\":\"NO_CLIENT_EMAIL\"}"),
                    @ExampleObject(name = "NOT_PAYABLE", value = "{\"error\":\"NOT_PAYABLE\"}"),
                    @ExampleObject(name = "ALREADY_SENT_TODAY", value = "{\"error\":\"ALREADY_SENT_TODAY\"}")}))
    @ApiResponse(responseCode = "502", description = "Serverul de email nu a trimis emailul; încercarea e în jurnal.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "EMAIL_SEND_FAILED", value = "{\"error\":\"EMAIL_SEND_FAILED\"}")))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/invoices/{id}/reminders")
    ResponseEntity<LogRow> send(@PathVariable long id, @AuthenticationPrincipal AppPrincipal principal) {
        Outcome outcome = service.send(id, ReminderService.MANUAL, principal.id());
        if (!outcome.sent()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "EMAIL_SEND_FAILED");
        }
        return ResponseEntity.created(URI.create("/api/invoices/" + id + "/reminders")).body(outcome.row());
    }
}
