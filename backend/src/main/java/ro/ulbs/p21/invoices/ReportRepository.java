package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Citirile pentru rapoartele CSV (Q-014, Q-020): același număr și același status ca lista de facturi. */
@Repository
class ReportRepository {

    /** Numărul fără serie, cu zerourile din față (0060; la seria EXTERN, numărul platformei). */
    private static final String NUMBER_ONLY = """
            case when length(i.number::text) >= s.number_width then i.number::text
                 else lpad(i.number::text, s.number_width, '0') end""";

    record JournalRow(long id, String series, String number, LocalDate issueDate, String clientName, String clientCode,
                      BigDecimal total, String currency, BigDecimal totalRon, String status) {
    }

    record JournalVat(long invoiceId, String vatRateCode, BigDecimal taxableAmount, BigDecimal vatAmount) {
    }

    record RateColumn(String code, String label) {
    }

    record PaymentRow(LocalDate paidOn, String receiptNumber, String invoiceNumber, String clientName, BigDecimal amount,
                      String currency) {
    }

    private final JdbcTemplate jdbc;

    ReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Facturile și storno-urile emise în perioadă, din toate seriile (inclusiv EXTERN, Q-046); fără proforme. */
    List<JournalRow> journal(LocalDate from, LocalDate to) {
        return jdbc.query("select i.id, s.name as series, " + NUMBER_ONLY + " as number, i.issue_date, i.client_name,"
                        + " coalesce(nullif(i.client_cif, ''), i.client_cnp) as client_code, i.total, i.currency, i.total_ron, "
                        + InvoiceRepository.STATUS + " as status"
                        + " from invoice i join series s on s.id = i.series_id" + InvoiceRepository.AMOUNTS
                        + " where i.doc_type in ('FACTURA', 'STORNO') and i.issue_date between ? and ?"
                        + " order by i.issue_date, s.name, i.number, i.id",
                new DataClassRowMapper<>(JournalRow.class),
                Date.valueOf(InvoiceService.today()), Date.valueOf(from), Date.valueOf(to));
    }

    List<JournalVat> journalVat(LocalDate from, LocalDate to) {
        return jdbc.query("""
                select v.invoice_id, v.vat_rate_code, v.taxable_amount, v.vat_amount
                from invoice_vat_summary v join invoice i on i.id = v.invoice_id
                where i.doc_type in ('FACTURA', 'STORNO') and i.issue_date between ? and ?""",
                new DataClassRowMapper<>(JournalVat.class), Date.valueOf(from), Date.valueOf(to));
    }

    /** Cotele care apar în perioadă, cea mai mare prima: câte o pereche de coloane (bază, TVA) pe cotă. */
    List<RateColumn> journalRates(LocalDate from, LocalDate to) {
        return jdbc.query("""
                select r.code, r.label from vat_rate r
                where exists (select 1 from invoice_vat_summary v join invoice i on i.id = v.invoice_id
                              where v.vat_rate_code = r.code and i.doc_type in ('FACTURA', 'STORNO')
                                and i.issue_date between ? and ?)
                order by r.percent desc, r.code""",
                new DataClassRowMapper<>(RateColumn.class), Date.valueOf(from), Date.valueOf(to));
    }

    /** Încasările din perioadă (data încasării), cele mai vechi primele; chitanța doar la numerar. */
    List<PaymentRow> payments(LocalDate from, LocalDate to) {
        return jdbc.query("select p.paid_on, " + InvoiceRepository.RECEIPT_NUMBER + " as receipt_number, "
                        + InvoiceRepository.NUMBER + " as invoice_number, i.client_name, p.amount, i.currency"
                        + " from payment p join invoice i on i.id = p.invoice_id join series s on s.id = i.series_id"
                        + " left join receipt r on r.payment_id = p.id left join series rs on rs.id = r.series_id"
                        + " where p.paid_on between ? and ? order by p.paid_on, p.id",
                new DataClassRowMapper<>(PaymentRow.class), Date.valueOf(from), Date.valueOf(to));
    }
}
