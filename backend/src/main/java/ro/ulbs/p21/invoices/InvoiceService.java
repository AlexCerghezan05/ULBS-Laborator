package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import ro.ulbs.p21.invoices.InvoiceRepository.Company;
import ro.ulbs.p21.invoices.InvoiceRepository.NewLine;
import ro.ulbs.p21.invoices.InvoiceRepository.VatRate;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Emiterea unei facturi în RON (C-002), după PATTERN-003: tot calculul întâi (D-052, BR-CO-17,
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
    /** SQLSTATE ridicat de trigger-ul de numerotare (V11) pentru o dată înaintea ultimei facturi. */
    private static final String ISSUE_DATE_BEFORE_LAST = "P0P21";
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final InvoiceRepository repo;

    InvoiceService(InvoiceRepository repo) {
        this.repo = repo;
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

    private Calculated calculate(Company company, List<LineRequest> lines) {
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
            String name = Check.text(l.name(), 300, f + "name");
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
                    l.vatRateCode(), r.netAmount(), l.grossUnitPrice(), r.vatAmount()));
        }
        List<String> categories = valid.stream().map(l -> rates.get(l.vatRateCode()).categoryCode()).toList();
        return new Calculated(newLines, result, LegalNotes.of(company.vatOnCollection(), categories), rates);
    }

    /** Totalurile pentru formular, fără să emită și fără să atingă contorul. */
    @Transactional(readOnly = true)
    public Preview preview(InvoiceRequest request) {
        Calculated c = calculate(company(), request.lines());
        return new Preview(
                c.result().lines().stream().map(r -> new PreviewLine(r.grossAmount(), r.netAmount(), r.vatAmount(), r.unitPrice())).toList(),
                c.result().vat().stream().map(g -> new PreviewVat(g.vatRateCode(), c.rates().get(g.vatRateCode()).label(),
                        g.vatPercent(), g.taxableAmount(), g.vatAmount())).toList(),
                c.result().netTotal(), c.result().vatTotal(), c.result().total(), c.notes());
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
        Calculated c = calculate(company, request.lines());

        long id;
        try {
            id = repo.insertInvoice(request.seriesId(), issueDate, dueDate, client, company,
                    c.result().netTotal(), c.result().vatTotal(), c.result().total(), userId);
        } catch (DataAccessException e) {
            if (e.getMostSpecificCause() instanceof SQLException sql && ISSUE_DATE_BEFORE_LAST.equals(sql.getSQLState())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ISSUE_DATE_BEFORE_LAST");
            }
            throw e;
        }
        repo.insertChildren(id, c.lines(), c.result().vat(), c.notes());
        return new Issued(id, repo.number(id));
    }
}
