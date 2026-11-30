package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.ulbs.p21.invoices.InvoiceDtos.InvoiceRequest;
import ro.ulbs.p21.invoices.InvoiceDtos.Issued;
import ro.ulbs.p21.invoices.InvoiceDtos.LineRequest;
import ro.ulbs.p21.invoices.InvoiceDtos.Preview;
import ro.ulbs.p21.invoices.InvoiceDtos.PreviewLine;
import ro.ulbs.p21.invoices.InvoiceDtos.PreviewVat;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoForm;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoLineRequest;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoRequest;
import ro.ulbs.p21.invoices.InvoiceRepository.Company;
import ro.ulbs.p21.invoices.InvoiceRepository.NewLine;
import ro.ulbs.p21.invoices.InvoiceRepository.VatRate;
import ro.ulbs.p21.rates.ExchangeRateService;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Emiterea unei facturi în RON, EUR sau USD (C-002, D-008), după PATTERN-003: tot calculul întâi (D-052, BR-CO-17,
 * mențiunile D-015), apoi factura, la final, și în aceeași tranzacție liniile, TVA-ul pe cote și
 * mențiunile. Numărul și ordinea datelor le verifică trigger-ul (D-048, D-056); factura emisă
 * nu se mai modifică (trigger-ele din V5; API-ul nu are rute de modificare).
 */
@Service
class InvoiceService {

    /** Data de azi a firmei: data emiterii nu e în viitor (D-056). */
    static final ZoneId ZONE = ZoneId.of("Europe/Bucharest");
    /** U.M. implicită pentru o linie scrisă liber (răspunsul la Q-015, 30.11.2026). */
    static final String DEFAULT_UNIT = "buc";
    /** Poziția liniei e smallint; o limită clară înainte de baza de date. */
    private static final int MAX_LINES = 1000;
    static final int MAX_LINE_NAME = 100;
    /** SQLSTATE ridicat de trigger-ul de numerotare (V11) pentru o dată înaintea ultimei facturi. */
    private static final String ISSUE_DATE_BEFORE_LAST = "P0P21";
    /** SQLSTATE ridicat de V12 când storno-ul trece de ce a rămas nestornat (D-059). */
    private static final String STORNO_LIMIT = "P0P23";
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    static final String RON = "RON";
    private static final Set<String> CURRENCIES = Set.of(RON, "EUR", "USD");

    private final InvoiceRepository repo;
    private final ExchangeRateService rates;

    InvoiceService(InvoiceRepository repo, ExchangeRateService rates) {
        this.repo = repo;
        this.rates = rates;
    }

    /** Totalurile în RON (D-062): netul și TVA-ul convertite separat, rotunjite la 2 zecimale. */
    record RonTotals(BigDecimal net, BigDecimal vat, BigDecimal total) {
    }

    private static String currency(String requested) {
        String c = requested == null ? RON : requested;
        if (!CURRENCIES.contains(c)) {
            throw ApiException.invalid("currency");
        }
        return c;
    }

    /** Cursul pentru EUR/USD (D-008, D-061); null în RON. Fără niciun curs anterior: 409. */
    private ExchangeRateService.Choice rate(String currency, LocalDate issueDate) {
        if (RON.equals(currency)) {
            return null;
        }
        return rates.choose(currency, issueDate)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "EXCHANGE_RATE_MISSING"));
    }

    static RonTotals ron(InvoiceCalculator.Result r, ExchangeRateService.Choice rate) {
        if (rate == null) {
            return new RonTotals(r.netTotal(), r.vatTotal(), r.total());
        }
        BigDecimal net = r.netTotal().multiply(rate.rate()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal vat = r.vatTotal().multiply(rate.rate()).setScale(2, RoundingMode.HALF_UP);
        return new RonTotals(net, vat, net.add(vat));
    }

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** Liniile validate, calculul și mențiunile: comune previzualizării și emiterii. */
    private record Calculated(List<NewLine> lines, InvoiceCalculator.Result result, List<String> notes,
                              Map<String, VatRate> rates) {
    }

    private Company company() {
        Company c = repo.company().orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "COMPANY_MISSING"));
        if (!"GROSS".equals(c.roundingRule())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROUNDING_RULE_UNSUPPORTED");
        }
        if (!c.vatPayer()) {
            throw new ApiException(HttpStatus.CONFLICT, "COMPANY_NOT_VAT_PAYER");
        }
        return c;
    }

    private Calculated calculate(Company company, List<LineRequest> lines, ExchangeRateService.Choice exchange) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw ApiException.invalid("lines");
        }
        Map<String, VatRate> rates = repo.vatRates();
        List<InvoiceCalculator.LineInput> inputs = new ArrayList<>();
        List<LineRequest> valid = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            LineRequest l = lines.get(i);
            String f = "lines[" + i + "].";
            if (l == null) {
                throw ApiException.invalid("lines[" + i + "]");
            }
            if (l.productId() != null && !repo.productExists(l.productId())) {
                throw ApiException.invalid(f + "productId");
            }
            // D-060 (Q-053): CIUS-RO acceptă cel mult 100 de caractere la numele articolului (BR-RO-L100).
            String name = Check.text(l.name(), MAX_LINE_NAME, f + "name");
            String unit = Check.text(l.unit(), 16, f + "unit");
            BigDecimal qty = Check.decimal(l.quantity(), 4, f + "quantity");
            if (qty.signum() == 0) {
                throw ApiException.invalid(f + "quantity");
            }
            BigDecimal price = Check.decimal(l.grossUnitPrice(), 4, f + "grossUnitPrice");
            if (price.signum() < 0) {
                throw ApiException.invalid(f + "grossUnitPrice");
            }
            BigDecimal discount = l.discountPercent() == null ? BigDecimal.ZERO : Check.decimal(l.discountPercent(), 2, f + "discountPercent");
            // D-049: discount între 0 și 100; linia de reducere (cantitate negativă) are discount 0.
            if (discount.signum() < 0 || discount.compareTo(HUNDRED) > 0 || (qty.signum() < 0 && discount.signum() != 0)) {
                throw ApiException.invalid(f + "discountPercent");
            }
            VatRate rate = l.vatRateCode() == null ? null : rates.get(l.vatRateCode());
            if (rate == null) {
                throw ApiException.invalid(f + "vatRateCode");
            }
            valid.add(new LineRequest(l.productId(), name, unit, qty, price, discount, rate.code()));
            inputs.add(new InvoiceCalculator.LineInput(qty, price, discount, rate.code(), rate.percent()));
        }
        // Scutirea cere motivul pentru XML (Q-034): nu se emite până atunci.
        if (valid.stream().anyMatch(l -> "E".equals(rates.get(l.vatRateCode()).categoryCode()))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VAT_EXEMPT_UNSUPPORTED");
        }
        InvoiceCalculator.Result result = InvoiceCalculator.calculate(inputs);
        if (result.total().signum() < 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOTAL_NEGATIVE");
        }
        for (InvoiceCalculator.VatGroup g : result.vat()) {
            if (!g.withinTolerance()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VAT_ROUNDING_TOLERANCE", "vatRateCode", g.vatRateCode());
            }
        }
        List<NewLine> newLines = new ArrayList<>();
        for (int i = 0; i < valid.size(); i++) {
            LineRequest l = valid.get(i);
            InvoiceCalculator.LineResult r = result.lines().get(i);
            newLines.add(new NewLine(l.productId(), l.name(), l.unit(), l.quantity(), r.unitPrice(), l.discountPercent(),
                    l.vatRateCode(), r.netAmount(), l.grossUnitPrice(), r.vatAmount(), null));
        }
        List<String> categories = valid.stream().map(l -> rates.get(l.vatRateCode()).categoryCode()).toList();
        LocalDate fallback = exchange != null && exchange.fallback() ? exchange.rateDate() : null;
        return new Calculated(newLines, result, LegalNotes.of(company.vatOnCollection(), categories, fallback), rates);
    }

    /** Totalurile pentru formular, fără să emită și fără să atingă contorul. */
    @Transactional(readOnly = true)
    public Preview preview(InvoiceRequest request) {
        Company company = company();
        String currency = currency(request.currency());
        ExchangeRateService.Choice rate = rate(currency, request.issueDate() == null ? today() : request.issueDate());
        Calculated c = calculate(company, request.lines(), rate);
        RonTotals ron = ron(c.result(), rate);
        return new Preview(
                c.result().lines().stream().map(r -> new PreviewLine(r.grossAmount(), r.netAmount(), r.vatAmount(), r.unitPrice())).toList(),
                c.result().vat().stream().map(g -> new PreviewVat(g.vatRateCode(), c.rates().get(g.vatRateCode()).label(),
                        g.vatPercent(), g.taxableAmount(), g.vatAmount())).toList(),
                c.result().netTotal(), c.result().vatTotal(), c.result().total(), rate, ron.net(), ron.vat(), ron.total(), c.notes());
    }

    @Transactional
    public Issued issue(InvoiceRequest request, long userId) {
        Company company = company();
        if (request.seriesId() == null
                || repo.counterInvoiceSeries().stream().noneMatch(s -> s.id() == request.seriesId())) {
            throw ApiException.invalid("seriesId");
        }
        LocalDate issueDate = request.issueDate();
        if (issueDate == null) {
            throw ApiException.invalid("issueDate");
        }
        if (issueDate.isAfter(today())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ISSUE_DATE_IN_FUTURE");
        }
        LocalDate dueDate = request.dueDate() == null ? issueDate : request.dueDate();
        if (dueDate.isBefore(issueDate)) {
            throw ApiException.invalid("dueDate");
        }
        InvoiceRepository.Client client = request.clientId() == null ? null
                : repo.activeClient(request.clientId()).orElse(null);
        if (client == null) {
            throw ApiException.invalid("clientId");
        }
        String currency = currency(request.currency());
        ExchangeRateService.Choice rate = rate(currency, issueDate);
        Calculated c = calculate(company, request.lines(), rate);
        RonTotals ron = ron(c.result(), rate);

        long id;
        try {
            id = repo.insertInvoice(request.seriesId(), issueDate, dueDate, client, company, currency, rate,
                    c.result().netTotal(), c.result().vatTotal(), c.result().total(), ron, userId);
        } catch (DataAccessException e) {
            if (e.getMostSpecificCause() instanceof SQLException sql && ISSUE_DATE_BEFORE_LAST.equals(sql.getSQLState())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ISSUE_DATE_BEFORE_LAST");
            }
            throw e;
        }
        repo.insertChildren(id, c.lines(), c.result().vat(), c.notes());
        return new Issued(id, repo.number(id));
    }

    /** Factura de stornat, cu lock (D-059): doar o FACTURA în RON dintr-o serie CONTOR (D-048). */
    private InvoiceRepository.StornoTarget stornoTarget(long id) {
        InvoiceRepository.StornoTarget t = repo.lockForStorno(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (!"FACTURA".equals(t.docType()) || !"CONTOR".equals(t.numbering()) || !"RON".equals(t.currency())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STORNO_NOT_ALLOWED");
        }
        return t;
    }

    /** Liniile cu ce a rămas nestornat (DS-p21-storno-form); lock-ul e scurt, cât citirea. */
    @Transactional
    public StornoForm stornoForm(long id) {
        InvoiceRepository.StornoTarget t = stornoTarget(id);
        return new StornoForm(t.id(), t.number(), t.clientName(), t.seriesName(), today(), repo.stornoFormLines(id), repo.stornos(id));
    }

    /**
     * Storno total sau parțial (D-059), după PATTERN-003: lock pe factura originală, tot calculul,
     * apoi storno-ul în seria ei și liniile legate de liniile originale. Cantitățile sunt negative
     * (pozitive pe linia de reducere); o linie stornată pe tot restul ia exact restul sumelor.
     */
    @Transactional
    public Issued storno(long id, StornoRequest request, long userId) {
        InvoiceRepository.StornoTarget target = stornoTarget(id);
        company();
        LocalDate issueDate = request.issueDate();
        if (issueDate == null) {
            throw ApiException.invalid("issueDate");
        }
        if (issueDate.isAfter(today())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ISSUE_DATE_IN_FUTURE");
        }
        if (request.lines() == null || request.lines().isEmpty()) {
            throw ApiException.invalid("lines");
        }
        Map<Long, InvoiceRepository.OriginalLine> originals = new java.util.LinkedHashMap<>();
        for (InvoiceRepository.OriginalLine l : repo.originalLines(id)) {
            originals.put(l.id(), l);
        }
        Map<Long, BigDecimal> chosen = new java.util.HashMap<>();
        for (int i = 0; i < request.lines().size(); i++) {
            StornoLineRequest l = request.lines().get(i);
            String f = "lines[" + i + "].";
            if (l == null || l.lineId() == null || !originals.containsKey(l.lineId()) || chosen.containsKey(l.lineId())) {
                throw ApiException.invalid(f + "lineId");
            }
            BigDecimal qty = Check.decimal(l.quantity(), 4, f + "quantity");
            if (qty.signum() < 0) {
                throw ApiException.invalid(f + "quantity");
            }
            InvoiceRepository.OriginalLine o = originals.get(l.lineId());
            if (qty.compareTo(o.quantity().add(o.stornoedQuantity()).abs()) > 0) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STORNO_EXCEEDS_REMAINING", "field", f + "quantity");
            }
            chosen.put(l.lineId(), qty);
        }

        List<InvoiceRepository.OriginalLine> lines = originals.values().stream()
                .filter(o -> chosen.get(o.id()) != null && chosen.get(o.id()).signum() > 0).toList();
        if (lines.isEmpty()) {
            throw ApiException.invalid("lines");
        }
        List<InvoiceCalculator.LineInput> inputs = new ArrayList<>();
        List<InvoiceCalculator.LineResult> results = new ArrayList<>();
        for (InvoiceRepository.OriginalLine o : lines) {
            BigDecimal remaining = o.quantity().add(o.stornoedQuantity());
            BigDecimal qty = chosen.get(o.id()).multiply(BigDecimal.valueOf(-o.quantity().signum()));
            InvoiceCalculator.LineInput in = new InvoiceCalculator.LineInput(qty, o.grossUnitPrice(), o.discountPercent(),
                    o.vatRateCode(), o.vatPercent());
            inputs.add(in);
            if (qty.negate().compareTo(remaining) == 0) {
                // Tot restul: exact ce n-a fost încă stornat din net și TVA, fără o nouă rotunjire.
                BigDecimal net = o.netAmount().add(o.stornoedNet()).negate();
                BigDecimal vat = o.vatAmount().add(o.stornoedVat()).negate();
                results.add(new InvoiceCalculator.LineResult(net.add(vat), net, vat, o.unitPrice()));
            } else {
                results.add(InvoiceCalculator.line(in));
            }
        }
        InvoiceCalculator.Result result = InvoiceCalculator.summarize(inputs, results);
        if (result.total().signum() > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STORNO_TOTAL_POSITIVE");
        }
        if (target.total().add(target.stornoSum()).add(result.total()).signum() < 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STORNO_EXCEEDS_REMAINING");
        }
        for (InvoiceCalculator.VatGroup g : result.vat()) {
            if (!g.withinTolerance()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VAT_ROUNDING_TOLERANCE", "vatRateCode", g.vatRateCode());
            }
        }

        long stornoId;
        try {
            stornoId = repo.insertStorno(id, issueDate, result.netTotal(), result.vatTotal(), result.total(), userId);
        } catch (DataAccessException e) {
            if (e.getMostSpecificCause() instanceof SQLException sql) {
                if (ISSUE_DATE_BEFORE_LAST.equals(sql.getSQLState())) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ISSUE_DATE_BEFORE_LAST");
                }
                if (STORNO_LIMIT.equals(sql.getSQLState())) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "STORNO_EXCEEDS_REMAINING");
                }
            }
            throw e;
        }
        List<NewLine> newLines = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            InvoiceRepository.OriginalLine o = lines.get(i);
            InvoiceCalculator.LineResult r = results.get(i);
            newLines.add(new NewLine(o.productId(), o.name(), o.unit(), inputs.get(i).quantity(), r.unitPrice(), o.discountPercent(),
                    o.vatRateCode(), r.netAmount(), o.grossUnitPrice(), r.vatAmount(), o.id()));
        }
        repo.insertChildren(stornoId, newLines, result.vat(), repo.legalNotes(id));
        return new Issued(stornoId, repo.number(stornoId));
    }
}
