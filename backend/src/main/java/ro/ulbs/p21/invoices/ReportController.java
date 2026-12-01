package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.invoices.ReportRepository.JournalRow;
import ro.ulbs.p21.invoices.ReportRepository.JournalVat;
import ro.ulbs.p21.invoices.ReportRepository.PaymentRow;
import ro.ulbs.p21.invoices.ReportRepository.RateColumn;
import ro.ulbs.p21.web.ApiException;

/**
 * Rapoartele (C-002): jurnalul de vânzări (Q-020) și încasările (Q-014) pe o perioadă, ca atașament
 * (PATTERN-010): câte un CSV (D-064) sau amândouă într-un XLSX (D-073), din aceleași tabele.
 * Doar Admin și Contabil (D-012).
 */
@RestController
class ReportController {

    private static final String ERR = "#/components/schemas/ApiError";
    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");
    private static final String XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final MediaType XLSX = MediaType.parseMediaType(XLSX_TYPE);
    private static final Map<String, String> STATUS = Map.of("PLATITA", "Plătită", "PARTIAL", "Parțial plătită",
            "RESTANTA", "Restantă", "STORNATA", "Stornată", "NEINCASATA", "Neîncasată", "STORNO", "Storno");

    private final ReportRepository repo;

    ReportController(ReportRepository repo) {
        this.repo = repo;
    }

    @Operation(summary = "Jurnalul de vânzări (CSV)",
            description = "Facturile și storno-urile emise între from și to (data emiterii, AAAA-LL-ZZ, obligatorii), din toate seriile, "
                    + "inclusiv Bolt: serie, număr, data, client, CUI/CNP, baza și TVA-ul pe fiecare cotă, total, moneda, totalul în Lei, "
                    + "status; la final, totalurile pe monedă și totalul general în Lei. UTF-8 cu BOM, „;” (D-064).")
    @ApiResponse(responseCode = "200", description = "Fișierul jurnal_vanzari_<from>_<to>.csv.", content = @Content(mediaType = "text/csv"))
    @ApiResponse(responseCode = "422", description = "Perioada lipsește sau from e după to; field e from sau to.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"from\"}")))
    @PreAuthorize(Access.REPORTS)
    @GetMapping("/api/reports/sales-journal")
    ResponseEntity<byte[]> salesJournal(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        period(from, to);
        return csv(journalTable(from, to), "jurnal_vanzari_" + from + "_" + to + ".csv");
    }

    @Operation(summary = "Încasările (CSV)",
            description = "Încasările între from și to (data încasării, AAAA-LL-ZZ, obligatorii): data, chitanța (doar la numerar), "
                    + "factura, clientul, suma și moneda; la final, totalul pe monedă. UTF-8 cu BOM, „;” (D-064).")
    @ApiResponse(responseCode = "200", description = "Fișierul incasari_<from>_<to>.csv.", content = @Content(mediaType = "text/csv"))
    @ApiResponse(responseCode = "422", description = "Perioada lipsește sau from e după to; field e from sau to.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"to\"}")))
    @PreAuthorize(Access.REPORTS)
    @GetMapping("/api/reports/payments")
    ResponseEntity<byte[]> payments(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        period(from, to);
        return csv(paymentsTable(from, to), "incasari_" + from + "_" + to + ".csv");
    }

    @Operation(summary = "Rapoartele într-un fișier Excel (XLSX)",
            description = "Un fișier cu două foi, „Jurnal de vânzări” și „Încasări”, cu aceleași date și coloane ca CSV-urile, pe "
                    + "perioada from–to (AAAA-LL-ZZ, obligatorii). Antet îngroșat și înghețat, date ZZ.LL.AAAA, sume ca numere cu "
                    + "2 zecimale; totalurile sunt formule (SUMIF pe monedă, SUM pentru totalul general în Lei) (D-073).")
    @ApiResponse(responseCode = "200", description = "Fișierul rapoarte_<from>_<to>.xlsx.", content = @Content(mediaType = XLSX_TYPE))
    @ApiResponse(responseCode = "422", description = "Perioada lipsește sau from e după to; field e from sau to.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"from\"}")))
    @PreAuthorize(Access.REPORTS)
    @GetMapping("/api/reports/xlsx")
    ResponseEntity<byte[]> xlsx(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        period(from, to);
        Map<String, ReportTable> sheets = new LinkedHashMap<>();
        sheets.put("Jurnal de vânzări", journalTable(from, to));
        sheets.put("Încasări", paymentsTable(from, to));
        return attachment(Xlsx.write(sheets), XLSX, "rapoarte_" + from + "_" + to + ".xlsx");
    }

    /** Serie, număr, data, client, CUI/CNP, (bază, TVA) pe fiecare cotă din perioadă, total, moneda, total în Lei, status. */
    private ReportTable journalTable(LocalDate from, LocalDate to) {
        List<RateColumn> rates = repo.journalRates(from, to);
        Map<Long, Map<String, JournalVat>> vat = new HashMap<>();
        for (JournalVat v : repo.journalVat(from, to)) {
            vat.computeIfAbsent(v.invoiceId(), k -> new HashMap<>()).put(v.vatRateCode(), v);
        }
        List<String> head = new ArrayList<>(List.of("Serie", "Număr", "Data", "Client", "CUI/CNP"));
        for (RateColumn r : rates) {
            head.add("Bază " + r.label());
            head.add("TVA " + r.label());
        }
        head.addAll(List.of("Total", "Moneda", "Total în Lei", "Status"));

        List<List<Object>> rows = new ArrayList<>();
        for (JournalRow row : repo.journal(from, to)) {
            List<Object> cells = new ArrayList<>(List.of(row.series(), row.number(), row.issueDate(), row.clientName(),
                    row.clientCode() == null ? "" : row.clientCode()));
            Map<String, JournalVat> mine = vat.getOrDefault(row.id(), Map.of());
            for (RateColumn r : rates) {
                JournalVat v = mine.get(r.code());
                cells.add(v == null ? null : v.taxableAmount());
                cells.add(v == null ? null : v.vatAmount());
            }
            cells.addAll(List.of(row.total(), row.currency(), row.totalRon(), STATUS.getOrDefault(row.status(), row.status())));
            rows.add(cells);
        }
        int total = 5 + rates.size() * 2;
        List<Integer> sums = new ArrayList<>();
        for (int c = 5; c <= total; c++) {
            sums.add(c);
        }
        return new ReportTable(head, rows, total + 1, sums, total + 2);
    }

    /** Data, chitanța (doar la numerar), factura, clientul, suma, moneda. */
    private ReportTable paymentsTable(LocalDate from, LocalDate to) {
        List<List<Object>> rows = new ArrayList<>();
        for (PaymentRow p : repo.payments(from, to)) {
            rows.add(Arrays.asList(p.paidOn(), p.receiptNumber(), p.invoiceNumber(), p.clientName(), p.amount(), p.currency()));
        }
        return new ReportTable(List.of("Data", "Chitanța", "Factura", "Clientul", "Suma", "Moneda"), rows, 5, List.of(4),
                ReportTable.NO_LEI);
    }

    private static void period(LocalDate from, LocalDate to) {
        if (from == null) {
            throw ApiException.invalid("from");
        }
        if (to == null) {
            throw ApiException.invalid("to");
        }
        if (from.isAfter(to)) {
            throw ApiException.invalid("from");
        }
    }

    private static ResponseEntity<byte[]> csv(ReportTable table, String fileName) {
        Csv csv = new Csv().row(table.head());
        table.rows().forEach(csv::row);
        table.computedTotals().forEach(csv::row);
        return attachment(csv.bytes(), CSV, fileName);
    }

    private static ResponseEntity<byte[]> attachment(byte[] body, MediaType type, String fileName) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .body(body);
    }
}
