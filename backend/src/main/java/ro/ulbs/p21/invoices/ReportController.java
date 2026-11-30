package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
 * Rapoartele CSV (C-002, D-064): jurnalul de vânzări (Q-020) și încasările (Q-014) pe o perioadă,
 * ca atașament (PATTERN-010). Doar Admin și Contabil (D-012).
 */
@RestController
class ReportController {

    private static final String ERR = "#/components/schemas/ApiError";
    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");
    private static final List<String> CURRENCIES = List.of("RON", "EUR", "USD");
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
        List<RateColumn> rates = repo.journalRates(from, to);
        Map<Long, Map<String, JournalVat>> vat = new HashMap<>();
        for (JournalVat v : repo.journalVat(from, to)) {
            vat.computeIfAbsent(v.invoiceId(), k -> new HashMap<>()).put(v.vatRateCode(), v);
        }
        List<Object> head = new ArrayList<>(List.of("Serie", "Număr", "Data", "Client", "CUI/CNP"));
        for (RateColumn r : rates) {
            head.add("Bază " + r.label());
            head.add("TVA " + r.label());
        }
        head.addAll(List.of("Total", "Moneda", "Total în Lei", "Status"));
        Csv csv = new Csv().row(head);

        // Pe fiecare monedă: bază și TVA pe cote, totalul și totalul în Lei.
        int amounts = rates.size() * 2;
        Map<String, BigDecimal[]> sums = new HashMap<>();
        BigDecimal totalRon = BigDecimal.ZERO;
        for (JournalRow row : repo.journal(from, to)) {
            List<Object> cells = new ArrayList<>(List.of(row.series(), row.number(), row.issueDate(), row.clientName(),
                    row.clientCode() == null ? "" : row.clientCode()));
            BigDecimal[] sum = sums.computeIfAbsent(row.currency(), c -> zeros(amounts + 2));
            Map<String, JournalVat> mine = vat.getOrDefault(row.id(), Map.of());
            for (int i = 0; i < rates.size(); i++) {
                JournalVat v = mine.get(rates.get(i).code());
                cells.add(v == null ? null : v.taxableAmount());
                cells.add(v == null ? null : v.vatAmount());
                if (v != null) {
                    sum[2 * i] = sum[2 * i].add(v.taxableAmount());
                    sum[2 * i + 1] = sum[2 * i + 1].add(v.vatAmount());
                }
            }
            sum[amounts] = sum[amounts].add(row.total());
            sum[amounts + 1] = sum[amounts + 1].add(row.totalRon());
            totalRon = totalRon.add(row.totalRon());
            cells.addAll(List.of(row.total(), row.currency(), row.totalRon(), STATUS.getOrDefault(row.status(), row.status())));
            csv.row(cells);
        }
        for (String currency : ordered(sums.keySet())) {
            BigDecimal[] sum = sums.get(currency);
            List<Object> cells = new ArrayList<>(List.of("TOTAL " + currency, "", "", "", ""));
            cells.addAll(Arrays.asList(sum).subList(0, amounts + 1));
            cells.addAll(List.of(currency, sum[amounts + 1], ""));
            csv.row(cells);
        }
        List<Object> general = new ArrayList<>(List.of("TOTAL GENERAL în Lei", "", "", "", ""));
        for (int i = 0; i < amounts + 2; i++) {
            general.add("");
        }
        general.addAll(List.of(totalRon, ""));
        csv.row(general);
        return attachment(csv, "jurnal_vanzari_" + from + "_" + to + ".csv");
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
        Csv csv = new Csv().row("Data", "Chitanța", "Factura", "Clientul", "Suma", "Moneda");
        Map<String, BigDecimal> sums = new HashMap<>();
        for (PaymentRow p : repo.payments(from, to)) {
            csv.row(p.paidOn(), p.receiptNumber(), p.invoiceNumber(), p.clientName(), p.amount(), p.currency());
            sums.merge(p.currency(), p.amount(), BigDecimal::add);
        }
        if (sums.isEmpty()) {
            csv.row("TOTAL", "", "", "", BigDecimal.ZERO, "");
        }
        for (String currency : ordered(sums.keySet())) {
            csv.row("TOTAL " + currency, "", "", "", sums.get(currency), currency);
        }
        return attachment(csv, "incasari_" + from + "_" + to + ".csv");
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

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] a = new BigDecimal[n];
        Arrays.fill(a, BigDecimal.ZERO);
        return a;
    }

    /** RON, EUR, USD, apoi orice altă monedă în ordine alfabetică. */
    private static List<String> ordered(Set<String> currencies) {
        TreeSet<String> sorted = new TreeSet<>(Comparator.comparingInt((String c) -> {
            int i = CURRENCIES.indexOf(c);
            return i < 0 ? CURRENCIES.size() : i;
        }).thenComparing(Comparator.naturalOrder()));
        sorted.addAll(currencies);
        return List.copyOf(sorted);
    }

    private static ResponseEntity<byte[]> attachment(Csv csv, String fileName) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .body(csv.bytes());
    }
}
