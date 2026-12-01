package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.invoices.InvoiceDtos.ClientBalance;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentCreated;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentListItem;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentRequest;

/**
 * Încasările și soldul per client (C-002; DS-p21-payments, DS-p21-client-balance). Scrierea pentru
 * Admin și Operator, citirea pentru toate rolurile (D-012). Fără rute de modificare sau ștergere.
 */
@RestController
class PaymentController {

    private static final String ERR = "#/components/schemas/ApiError";

    private final PaymentService service;

    PaymentController(PaymentService service) {
        this.service = service;
    }

    private static String query(String q) {
        return q == null || q.isBlank() ? null : q.strip().toLowerCase(Locale.ROOT);
    }

    @Operation(summary = "Înregistrează o încasare pe o factură",
            description = "Numerar sau transfer, în moneda facturii (D-028), cel mult restul de plată (D-058); data nu e în viitor și nici "
                    + "înaintea emiterii. La numerar se emite chitanța din seria de chitanțe (D-033). Încasarea nu se mai modifică din aplicație.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "Numerar",
            value = "{\"paidOn\":\"2026-11-30\",\"amount\":\"100.00\",\"method\":\"NUMERAR\"}")))
    @ApiResponse(responseCode = "201", description = "Încasarea; receiptNumber doar la numerar.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = PaymentCreated.class),
            examples = @ExampleObject(name = "OK", value = "{\"id\":5,\"receiptNumber\":\"Aa 0022\"}")))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "409", description = "Nu există o serie de chitanțe.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "RECEIPT_SERIES_MISSING", value = "{\"error\":\"RECEIPT_SERIES_MISSING\"}")))
    @ApiResponse(responseCode = "422", description = "Încasarea nu se înregistrează.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"amount\"}"),
                    @ExampleObject(name = "PAYMENT_EXCEEDS_BALANCE", value = "{\"error\":\"PAYMENT_EXCEEDS_BALANCE\"}"),
                    @ExampleObject(name = "NOT_PAYABLE", value = "{\"error\":\"NOT_PAYABLE\"}")}))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/invoices/{id}/payments")
    ResponseEntity<PaymentCreated> pay(@PathVariable long id, @RequestBody PaymentRequest body) {
        PaymentCreated created = service.pay(id, body);
        return ResponseEntity.created(URI.create("/api/invoices/" + id + "/payments/" + created.id())).body(created);
    }

    @Operation(summary = "Lista încasărilor",
            description = "Cele mai noi primele. q: denumirea sau CIF-ul clientului (text); from/to: data încasării (AAAA-LL-ZZ).")
    @ApiResponse(responseCode = "200", description = "Încasările.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    [{"id":1,"paidOn":"2026-11-10","invoiceId":1,"invoiceNumber":"Aa0060",\
                    "clientName":"CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA","method":"NUMERAR","receiptNumber":"Aa 0021",\
                    "amount":360.00,"currency":"RON"}]""")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/payments")
    List<PaymentListItem> list(@RequestParam(required = false) String q, @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to) {
        return service.list(query(q), from, to);
    }

    @Operation(summary = "Soldul per client",
            description = "Pe client și monedă: facturat, storno (negativ), încasat, sold = facturat + storno − încasat, și restul facturilor "
                    + "restante. Un sold negativ e suma de restituit. q: denumirea sau CIF-ul clientului; clientId: doar acel client.")
    @ApiResponse(responseCode = "200", description = "Soldurile, cel mai mare primul.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    [{"clientId":3,"name":"CLIENT EXEMPLU PATRU PERSOANA FIZICA AUTORIZATA","cif":"45678900","currency":"RON",\
                    "invoiced":600.00,"storno":0.00,"paid":0.00,"balance":600.00,"overdue":600.00}]""")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/clients/balances")
    List<ClientBalance> balances(@RequestParam(required = false) String q, @RequestParam(required = false) Long clientId) {
        return service.balances(query(q), clientId);
    }
}
