package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.net.URI;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.auth.AppPrincipal;
import ro.ulbs.p21.invoices.InvoiceDtos.FormData;
import ro.ulbs.p21.invoices.InvoiceDtos.InvoiceRequest;
import ro.ulbs.p21.invoices.InvoiceDtos.Issued;
import ro.ulbs.p21.invoices.InvoiceDtos.Page;
import ro.ulbs.p21.invoices.InvoiceDtos.Preview;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoForm;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoRequest;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.web.ApiException;

/**
 * Emiterea, lista și vizualizarea facturilor (C-002; DS-p21-invoice-form, -list, -view). Fără
 * rute de modificare sau ștergere: factura emisă nu se mai schimbă (CONTEXT.md „Factură emisă”).
 */
@RestController
class InvoiceController {

    private static final String ERR = "#/components/schemas/ApiError";
    private static final String REQUEST_EXAMPLE = """
            {"seriesId":1,"clientId":1,"issueDate":"2026-11-30","dueDate":"2026-11-30","lines":[\
            {"productId":null,"name":"Inchiriere masina 7 zile","unit":"buc","quantity":"1","grossUnitPrice":"360.00",\
            "discountPercent":"0","vatRateCode":"S21"}]}""";

    private final InvoiceService service;
    private final InvoiceRepository repo;

    InvoiceController(InvoiceService service, InvoiceRepository repo) {
        this.service = service;
        this.repo = repo;
    }

    @Operation(summary = "Datele formularului de factură",
            description = "Seriile de facturi cu contor (fără cele EXTERN), cotele de TVA (D-020), data de azi a firmei și U.M. implicită.")
    @ApiResponse(responseCode = "200", description = "Datele formularului.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    {"series":[{"id":1,"name":"Aa"}],"vatRates":[{"code":"S21","label":"21%","percent":21.00}],\
                    "today":"2026-11-30","defaultUnit":"buc"}""")))
    @PreAuthorize(Access.WRITE)
    @GetMapping("/api/invoice-form")
    FormData form() {
        return new FormData(repo.counterInvoiceSeries(), repo.vatRateOptions(), InvoiceService.today(), InvoiceService.DEFAULT_UNIT);
    }

    @Operation(summary = "Previzualizarea totalurilor",
            description = "Calculează liniile, TVA-ul pe cote, totalurile și mențiunile legale (D-052, D-015) fără să emită. Seria, clientul și datele nu se verifică aici. "
                    + "La EUR/USD: cursul BNR anterior datei emiterii (issueDate, implicit azi; D-008, D-061) și echivalentul în RON (D-062).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "S1", value = REQUEST_EXAMPLE)))
    @ApiResponse(responseCode = "200", description = "Totalurile.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Preview.class)))
    @ApiResponse(responseCode = "409", description = "Setările firmei nu permit emiterea.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "ROUNDING_RULE_UNSUPPORTED", value = "{\"error\":\"ROUNDING_RULE_UNSUPPORTED\"}"),
                    @ExampleObject(name = "COMPANY_NOT_VAT_PAYER", value = "{\"error\":\"COMPANY_NOT_VAT_PAYER\"}"),
                    @ExampleObject(name = "EXCHANGE_RATE_MISSING", value = "{\"error\":\"EXCHANGE_RATE_MISSING\"}")}))
    @ApiResponse(responseCode = "422", description = "O linie e greșită sau totalurile nu se pot emite.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"lines[0].quantity\"}"),
                    @ExampleObject(name = "VAT_ROUNDING_TOLERANCE", value = "{\"error\":\"VAT_ROUNDING_TOLERANCE\",\"vatRateCode\":\"S21\"}"),
                    @ExampleObject(name = "TOTAL_NEGATIVE", value = "{\"error\":\"TOTAL_NEGATIVE\"}"),
                    @ExampleObject(name = "VAT_EXEMPT_UNSUPPORTED", value = "{\"error\":\"VAT_EXEMPT_UNSUPPORTED\"}")}))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/invoices/preview")
    Preview preview(@RequestBody InvoiceRequest body) {
        return service.preview(body);
    }

    @Operation(summary = "Emite o factură în RON, EUR sau USD",
            description = "Numărul îl alocă baza de date din seria cu contor (D-048). Termenul de plată lipsă = data emiterii (D-016). "
                    + "Prețul liniei e cu TVA; o linie de reducere are cantitatea negativă și discount 0 (D-049). "
                    + "Refuz dacă TVA-ul pe o cotă se abate cu 1,00 sau mai mult de bază × cotă (BR-CO-17, D-052). "
                    + "currency: RON (implicit), EUR sau USD; la EUR/USD, ultimul curs BNR anterior datei emiterii, cu „curs de rezervă” "
                    + "și mențiune când lipsește cel din ziua bancară precedentă (D-008, D-061), și echivalentul în RON (D-062).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "S1", value = REQUEST_EXAMPLE)))
    @ApiResponse(responseCode = "201", description = "Factura emisă; Location: /api/invoices/{id}.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Issued.class), examples = @ExampleObject(name = "OK", value = "{\"id\":7,\"number\":\"Aa0069\"}")))
    @ApiResponse(responseCode = "409", description = "Setările firmei nu permit emiterea: doar regula GROSS și plătitor de TVA.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "ROUNDING_RULE_UNSUPPORTED", value = "{\"error\":\"ROUNDING_RULE_UNSUPPORTED\"}"),
                    @ExampleObject(name = "COMPANY_NOT_VAT_PAYER", value = "{\"error\":\"COMPANY_NOT_VAT_PAYER\"}"),
                    @ExampleObject(name = "COMPANY_MISSING", value = "{\"error\":\"COMPANY_MISSING\"}"),
                    @ExampleObject(name = "EXCHANGE_RATE_MISSING", value = "{\"error\":\"EXCHANGE_RATE_MISSING\"}")}))
    @ApiResponse(responseCode = "422", description = "Factura nu se emite; nu se consumă niciun număr.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"currency\"}"),
                    @ExampleObject(name = "VAT_ROUNDING_TOLERANCE", value = "{\"error\":\"VAT_ROUNDING_TOLERANCE\",\"vatRateCode\":\"S21\"}"),
                    @ExampleObject(name = "TOTAL_NEGATIVE", value = "{\"error\":\"TOTAL_NEGATIVE\"}"),
                    @ExampleObject(name = "ISSUE_DATE_IN_FUTURE", value = "{\"error\":\"ISSUE_DATE_IN_FUTURE\"}"),
                    @ExampleObject(name = "ISSUE_DATE_BEFORE_LAST", value = "{\"error\":\"ISSUE_DATE_BEFORE_LAST\"}"),
                    @ExampleObject(name = "VAT_EXEMPT_UNSUPPORTED", value = "{\"error\":\"VAT_EXEMPT_UNSUPPORTED\"}")}))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/invoices")
    ResponseEntity<Issued> issue(@RequestBody InvoiceRequest body, @AuthenticationPrincipal AppPrincipal principal) {
        Issued issued = service.issue(body, principal.id());
        return ResponseEntity.created(URI.create("/api/invoices/" + issued.id())).body(issued);
    }

    @Operation(summary = "Lista facturilor",
            description = "Cele mai noi primele (data emiterii, apoi numărul), câte 50 pe pagină. q: denumirea sau CIF-ul clientului (text); from/to: data emiterii (AAAA-LL-ZZ); "
                    + "clientId: doar facturile și storno-urile acelui client (pagina clientului).")
    @ApiResponse(responseCode = "200", description = "O pagină de facturi.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    {"items":[{"id":1,"docType":"FACTURA","number":"Aa0060","issueDate":"2026-11-10","dueDate":"2026-11-10",\
                    "clientName":"CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA","total":360.00,"currency":"RON","status":"PLATITA","remaining":0.00}],\
                    "total":1,"page":0,"pageSize":50}""")))
    @ApiResponse(responseCode = "422", description = "Un filtru e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"from\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices")
    Page list(@RequestParam(required = false) String q, @RequestParam(required = false) LocalDate from,
              @RequestParam(required = false) LocalDate to, @RequestParam(required = false) Long clientId,
              @RequestParam(defaultValue = "0") int page) {
        if (page < 0) {
            throw ApiException.invalid("page");
        }
        String query = q == null || q.isBlank() ? null : q.strip().toLowerCase(Locale.ROOT);
        return new Page(repo.page(query, from, to, clientId, page), repo.count(query, from, to, clientId), page,
                InvoiceRepository.PAGE_SIZE);
    }

    @Operation(summary = "Datele formularului de storno",
            description = "Liniile facturii cu cantitatea stornată deja și cea rămasă, și storno-urile anterioare (D-059).")
    @ApiResponse(responseCode = "200", description = "Formularul.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = StornoForm.class)))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "422", description = "Documentul nu se poate storna: storno, serie EXTERN (D-048) sau altă monedă decât RON.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "STORNO_NOT_ALLOWED", value = "{\"error\":\"STORNO_NOT_ALLOWED\"}")))
    @PreAuthorize(Access.WRITE)
    @GetMapping("/api/invoices/{id}/storno-form")
    StornoForm stornoForm(@PathVariable long id) {
        return service.stornoForm(id);
    }

    @Operation(summary = "Emite un storno total sau parțial",
            description = "Pe fiecare linie, cantitatea de stornat (pozitivă; 0 = linia nu se stornează), cel mult cât a rămas nestornat. "
                    + "Storno-ul ia următorul număr din seria facturii, are cantitățile cu semn opus și e legat de factură (D-059).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "Total S1",
            value = "{\"issueDate\":\"2026-11-30\",\"lines\":[{\"lineId\":1,\"quantity\":\"1\"}]}")))
    @ApiResponse(responseCode = "201", description = "Storno-ul emis; Location: /api/invoices/{id}.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Issued.class), examples = @ExampleObject(name = "OK", value = "{\"id\":8,\"number\":\"Aa0070\"}")))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "422", description = "Storno-ul nu se emite; nu se consumă niciun număr.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"lines[0].quantity\"}"),
                    @ExampleObject(name = "STORNO_EXCEEDS_REMAINING", value = "{\"error\":\"STORNO_EXCEEDS_REMAINING\",\"field\":\"lines[0].quantity\"}"),
                    @ExampleObject(name = "STORNO_TOTAL_POSITIVE", value = "{\"error\":\"STORNO_TOTAL_POSITIVE\"}"),
                    @ExampleObject(name = "STORNO_NOT_ALLOWED", value = "{\"error\":\"STORNO_NOT_ALLOWED\"}"),
                    @ExampleObject(name = "ISSUE_DATE_IN_FUTURE", value = "{\"error\":\"ISSUE_DATE_IN_FUTURE\"}"),
                    @ExampleObject(name = "ISSUE_DATE_BEFORE_LAST", value = "{\"error\":\"ISSUE_DATE_BEFORE_LAST\"}")}))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/invoices/{id}/storno")
    ResponseEntity<Issued> storno(@PathVariable long id, @RequestBody StornoRequest body, @AuthenticationPrincipal AppPrincipal principal) {
        Issued issued = service.storno(id, body, principal.id());
        return ResponseEntity.created(URI.create("/api/invoices/" + issued.id())).body(issued);
    }

    @Operation(summary = "Factura emisă", description = "Datele copiate la emitere (D-027), liniile, TVA-ul pe cote, mențiunile și emitentul (D-030); "
            + "statusul, restul de plată, încasările și storno-urile; pe un storno, factura originală.")
    @ApiResponse(responseCode = "200", description = "Factura.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = View.class)))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices/{id}")
    View view(@PathVariable long id) {
        return repo.view(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }
}
