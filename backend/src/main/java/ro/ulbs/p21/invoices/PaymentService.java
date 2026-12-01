package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.ulbs.p21.invoices.InvoiceDtos.ClientBalance;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentCreated;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentListItem;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentRequest;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Încasările (C-002, DS-p21-payments): parțiale și multiple, numerar sau transfer, în moneda
 * facturii (D-028); cel mult restul de plată (D-058), verificat cu lock pe factură și, ca plasă,
 * de trigger-ul din V12. La numerar, chitanța din seria de chitanțe, în aceeași tranzacție (D-033,
 * Q-012). Soldul per client (DS-p21-client-balance) se calculează la citire.
 */
@Service
class PaymentService {

    /** SQLSTATE ridicat de V12 când încasarea trece de restul de plată (D-058). */
    private static final String PAYMENT_LIMIT = "P0P22";

    private final JdbcTemplate jdbc;
    private final InvoiceRepository invoices;

    PaymentService(JdbcTemplate jdbc, InvoiceRepository invoices) {
        this.jdbc = jdbc;
        this.invoices = invoices;
    }

    @Transactional
    public PaymentCreated pay(long invoiceId, PaymentRequest request) {
        // Lock pe factură înaintea oricărei citiri a sumelor (PATTERN-006), apoi contorul chitanței.
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select doc_type, issue_date, total,
                       coalesce((select sum(x.total) from invoice x where x.original_invoice_id = i.id), 0)
                       - coalesce((select sum(p.amount) from payment p where p.invoice_id = i.id), 0) as adjustments
                from invoice i where id = ? for update""", invoiceId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        Map<String, Object> inv = rows.get(0);
        if (!"FACTURA".equals(inv.get("doc_type"))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NOT_PAYABLE");
        }
        LocalDate paidOn = request.paidOn();
        if (paidOn == null || paidOn.isAfter(InvoiceService.today()) || paidOn.isBefore(((Date) inv.get("issue_date")).toLocalDate())) {
            throw ApiException.invalid("paidOn");
        }
        BigDecimal amount = Check.decimal(request.amount(), 2, "amount");
        if (amount.signum() <= 0) {
            throw ApiException.invalid("amount");
        }
        amount = amount.setScale(2);
        String method = request.method();
        if (!"NUMERAR".equals(method) && !"TRANSFER".equals(method)) {
            throw ApiException.invalid("method");
        }
        BigDecimal remaining = ((BigDecimal) inv.get("total")).add((BigDecimal) inv.get("adjustments"));
        if (amount.compareTo(remaining) > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PAYMENT_EXCEEDS_BALANCE");
        }
        Long receiptSeries = null;
        if ("NUMERAR".equals(method)) {
            receiptSeries = jdbc.queryForList("select id from series where doc_type = 'CHITANTA' order by name, id limit 1", Long.class)
                    .stream().findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "RECEIPT_SERIES_MISSING"));
        }

        long id;
        try {
            id = jdbc.queryForObject("insert into payment (invoice_id, paid_on, amount, method) values (?, ?, ?, ?) returning id",
                    Long.class, invoiceId, Date.valueOf(paidOn), amount, method);
        } catch (DataAccessException e) {
            if (e.getMostSpecificCause() instanceof SQLException sql && PAYMENT_LIMIT.equals(sql.getSQLState())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PAYMENT_EXCEEDS_BALANCE");
            }
            throw e;
        }
        if (receiptSeries == null) {
            return new PaymentCreated(id, null);
        }
        jdbc.update("insert into receipt (payment_id, series_id, issue_date) values (?, ?, ?)", id, receiptSeries, Date.valueOf(paidOn));
        return new PaymentCreated(id, invoices.payments(invoiceId).stream()
                .filter(p -> p.id() == id).findFirst().orElseThrow().receiptNumber());
    }

    /** Încasările, cele mai noi primele; q: denumirea sau CIF-ul clientului (text, litere mici); from/to: data încasării. */
    List<PaymentListItem> list(String q, LocalDate from, LocalDate to) {
        String like = q == null ? null : "%" + q + "%";
        Date f = from == null ? null : Date.valueOf(from);
        Date t = to == null ? null : Date.valueOf(to);
        return jdbc.query("select p.id, p.paid_on, i.id as invoice_id, " + InvoiceRepository.NUMBER + " as invoice_number,"
                        + " i.client_name, p.method, " + InvoiceRepository.RECEIPT_NUMBER + " as receipt_number, p.amount, i.currency"
                        + " from payment p join invoice i on i.id = p.invoice_id join series s on s.id = i.series_id"
                        + " left join receipt r on r.payment_id = p.id left join series rs on rs.id = r.series_id"
                        + " where (cast(? as text) is null or lower(i.client_name) like ? or lower(coalesce(i.client_cif, '')) like ?)"
                        + " and (cast(? as date) is null or p.paid_on >= ?) and (cast(? as date) is null or p.paid_on <= ?)"
                        + " order by p.paid_on desc, p.id desc",
                new DataClassRowMapper<>(PaymentListItem.class), like, like, like, f, f, t, t);
    }

    /**
     * Soldul per client și monedă (CONTEXT.md „Sold client”): facturat + storno − încasat; overdue =
     * restul de plată al facturilor cu termenul depășit (A1). Cel mai mare sold primul.
     */
    List<ClientBalance> balances(String q, Long clientId) {
        String like = q == null ? null : "%" + q + "%";
        return jdbc.query("select c.id as client_id, c.name, c.cif, i.currency,"
                        + " sum(case when i.doc_type = 'FACTURA' then i.total else 0 end) as invoiced,"
                        + " sum(case when i.doc_type = 'STORNO' then i.total else 0 end) as storno,"
                        + " sum(pa.paid) as paid,"
                        + " sum(i.total) - sum(pa.paid) as balance,"
                        + " sum(case when i.doc_type = 'FACTURA' and i.due_date < ? and i.total + st.storno - pa.paid > 0"
                        + "          then i.total + st.storno - pa.paid else 0 end) as overdue"
                        + " from invoice i join client c on c.id = i.client_id" + InvoiceRepository.AMOUNTS
                        + " where i.doc_type in ('FACTURA', 'STORNO')"
                        + " and (cast(? as text) is null or lower(c.name) like ? or lower(coalesce(c.cif, '')) like ?)"
                        + " and (cast(? as bigint) is null or c.id = ?)"
                        + " group by c.id, c.name, c.cif, i.currency order by balance desc, c.name, c.id",
                new DataClassRowMapper<>(ClientBalance.class), Date.valueOf(InvoiceService.today()), like, like, like,
                clientId, clientId);
    }
}
