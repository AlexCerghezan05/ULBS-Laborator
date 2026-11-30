package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ro.ulbs.p21.invoices.InvoiceDtos.ListItem;
import ro.ulbs.p21.invoices.InvoiceDtos.Party;
import ro.ulbs.p21.invoices.InvoiceDtos.SeriesOption;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewLine;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewVat;
import ro.ulbs.p21.invoices.InvoiceDtos.VatRateOption;

/** Citirile și scrierile pentru facturi (C-002). Numărul îl pune trigger-ul la INSERT (D-048). */
@Repository
class InvoiceRepository {

    static final int PAGE_SIZE = 50;

    /** Seria și numărul, ca pe factură (Aa0060); după lățimea seriei, numărul nu se taie (Q-008). */
    private static final String NUMBER = """
            s.name || case when length(i.number::text) >= s.number_width then i.number::text
                           else lpad(i.number::text, s.number_width, '0') end""";

    record Company(String name, String cif, String regCom, String address, String city, String countyCode, String iban,
                   String bank, boolean vatPayer, boolean vatOnCollection, String roundingRule) {
    }

    record Client(long id, String clientType, String name, String cif, String regCom, String cnp, String address, String city,
                  String countyCode) {
    }

    record VatRate(String code, String label, BigDecimal percent, String categoryCode) {
    }

    /** O linie gata de scris: intrarea validată și rezultatul calculului (D-052). */
    record NewLine(Long productId, String name, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent,
                   String vatRateCode, BigDecimal netAmount, BigDecimal grossUnitPrice, BigDecimal vatAmount) {
    }

    private final JdbcTemplate jdbc;

    InvoiceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Company> company() {
        return jdbc.query("""
                select name, cif, reg_com, address, city, county_code, iban, bank, vat_payer, vat_on_collection, rounding_rule
                from company where id = 1""", new DataClassRowMapper<>(Company.class)).stream().findFirst();
    }

    /** Seriile de facturi cu contor: singurele din care formularul emite (fără EXTERN, D-048). */
    List<SeriesOption> counterInvoiceSeries() {
        return jdbc.query("select id, name from series where doc_type = 'FACTURA' and numbering = 'CONTOR' order by name, id",
                new DataClassRowMapper<>(SeriesOption.class));
    }

    Map<String, VatRate> vatRates() {
        return jdbc.query("select code, label, percent, category_code from vat_rate order by percent desc, code",
                        new DataClassRowMapper<>(VatRate.class)).stream()
                .collect(Collectors.toMap(VatRate::code, r -> r, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    List<VatRateOption> vatRateOptions() {
        return vatRates().values().stream().map(r -> new VatRateOption(r.code(), r.label(), r.percent())).toList();
    }

    Optional<Client> activeClient(long id) {
        return jdbc.query("""
                select id, client_type, name, cif, reg_com, cnp, address, city, county_code
                from client where id = ? and active""", new DataClassRowMapper<>(Client.class), id).stream().findFirst();
    }

    boolean productExists(long id) {
        return jdbc.queryForObject("select count(*) from product where id = ?", Integer.class, id) > 0;
    }

    /**
     * Factura, după tot calculul (PATTERN-003): trigger-ul alocă numărul și ține lock pe contorul
     * seriei până la commit. Moneda e RON, deci sumele în RON sunt aceleași (invoice_ron_equivalent).
     */
    long insertInvoice(long seriesId, LocalDate issueDate, LocalDate dueDate, Client c, Company s, BigDecimal net,
                       BigDecimal vat, BigDecimal total, long issuedBy) {
        return jdbc.queryForObject("""
                insert into invoice (doc_type, series_id, series_type, issue_date, due_date,
                                     client_id, client_type, client_name, client_cif, client_reg_com, client_cnp,
                                     client_address, client_city, client_county_code,
                                     supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                                     supplier_county_code, supplier_iban, supplier_bank, currency,
                                     net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
                values ('FACTURA', ?, 'FACTURA', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'RON',
                        ?, ?, ?, ?, ?, ?, ?)
                returning id""", Long.class,
                seriesId, Date.valueOf(issueDate), Date.valueOf(dueDate),
                c.id(), c.clientType(), c.name(), c.cif(), c.regCom(), c.cnp(), c.address(), c.city(), c.countyCode(),
                s.name(), s.cif(), s.regCom(), s.address(), s.city(), s.countyCode(), s.iban(), s.bank(),
                net, vat, total, net, vat, total, issuedBy);
    }

    /** Liniile, TVA-ul pe cote și mențiunile: în tranzacția facturii, fără savepoint (PATTERN-003). */
    void insertChildren(long invoiceId, List<NewLine> lines, List<InvoiceCalculator.VatGroup> vat, List<String> notes) {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            rows.add(new Object[] {invoiceId, i + 1, l.productId(), l.name(), l.unit(), l.quantity(), l.unitPrice(),
                    l.discountPercent(), l.vatRateCode(), l.netAmount(), l.grossUnitPrice(), l.vatAmount()});
        }
        jdbc.batchUpdate("""
                insert into invoice_line (invoice_id, position, product_id, name, unit, quantity, unit_price, discount_percent,
                                          vat_rate_code, net_amount, gross_unit_price, vat_amount)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows);
        for (InvoiceCalculator.VatGroup g : vat) {
            jdbc.update("insert into invoice_vat_summary (invoice_id, vat_rate_code, taxable_amount, vat_amount) values (?, ?, ?, ?)",
                    invoiceId, g.vatRateCode(), g.taxableAmount(), g.vatAmount());
        }
        for (int i = 0; i < notes.size(); i++) {
            jdbc.update("insert into invoice_legal_note (invoice_id, position, text) values (?, ?, ?)", invoiceId, i + 1, notes.get(i));
        }
    }

    String number(long invoiceId) {
        return jdbc.queryForObject("select " + NUMBER + " from invoice i join series s on s.id = i.series_id where i.id = ?",
                String.class, invoiceId);
    }

    private static final String FILTER = """
            from invoice i join series s on s.id = i.series_id
            where (cast(? as text) is null or lower(i.client_name) like ? or lower(coalesce(i.client_cif, '')) like ?)
              and (cast(? as date) is null or i.issue_date >= ?)
              and (cast(? as date) is null or i.issue_date <= ?)""";

    private static Object[] filterArgs(String q, LocalDate from, LocalDate to) {
        String like = q == null ? null : "%" + q + "%";
        Date f = from == null ? null : Date.valueOf(from);
        Date t = to == null ? null : Date.valueOf(to);
        return new Object[] {like, like, like, f, f, t, t};
    }

    long count(String q, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select count(*) " + FILTER, Long.class, filterArgs(q, from, to));
    }

    List<ListItem> page(String q, LocalDate from, LocalDate to, int page) {
        Object[] args = filterArgs(q, from, to);
        Object[] all = java.util.Arrays.copyOf(args, args.length + 2);
        all[args.length] = PAGE_SIZE;
        all[args.length + 1] = (long) page * PAGE_SIZE;
        return jdbc.query("select i.id, i.doc_type, " + NUMBER + " as number, i.issue_date, i.due_date, i.client_name, i.total, i.currency "
                        + FILTER + " order by i.issue_date desc, i.number desc, i.id desc limit ? offset ?",
                new DataClassRowMapper<>(ListItem.class), all);
    }

    /** Numărul de pe factură (BT-1): seria EXTERN are numărul platformei, fără numele seriei (A1). */
    private static final String PRINTED_NUMBER = """
            case when s.numbering = 'EXTERN'
                 then case when length(i.number::text) >= s.number_width then i.number::text
                           else lpad(i.number::text, s.number_width, '0') end
                 else """ + "(" + NUMBER + ") end";

    /** Factura emisă, pentru XML-ul e-Factura (D-009): copia de la emitere (D-027). Doar FACTURA (A4). */
    Optional<EFacturaXml.Invoice> xmlInvoice(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select i.*, " + NUMBER + " as display_number, "
                + PRINTED_NUMBER + " as printed_number from invoice i join series s on s.id = i.series_id"
                + " where i.id = ? and i.doc_type = 'FACTURA'", id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = rows.get(0);
        EFacturaXml.Party client = new EFacturaXml.Party((String) r.get("client_type"), (String) r.get("client_name"),
                (String) r.get("client_cif"), (String) r.get("client_reg_com"), (String) r.get("client_cnp"),
                (String) r.get("client_address"), (String) r.get("client_city"), (String) r.get("client_county_code"));
        EFacturaXml.Party supplier = new EFacturaXml.Party(null, (String) r.get("supplier_name"), (String) r.get("supplier_cif"),
                (String) r.get("supplier_reg_com"), null, (String) r.get("supplier_address"), (String) r.get("supplier_city"),
                (String) r.get("supplier_county_code"));
        List<EFacturaXml.Line> lines = jdbc.query("""
                select position, name, unit, quantity, unit_price, discount_percent, vat_category_code, vat_percent, net_amount
                from invoice_line where invoice_id = ? order by position""", new DataClassRowMapper<>(EFacturaXml.Line.class), id);
        List<EFacturaXml.Vat> vat = jdbc.query("""
                select vat_category_code, vat_percent, taxable_amount, vat_amount
                from invoice_vat_summary where invoice_id = ? order by vat_percent desc, vat_rate_code""",
                new DataClassRowMapper<>(EFacturaXml.Vat.class), id);
        List<String> notes = jdbc.queryForList("select text from invoice_legal_note where invoice_id = ? order by position",
                String.class, id);
        return Optional.of(new EFacturaXml.Invoice((String) r.get("printed_number"), (String) r.get("display_number"),
                ((Date) r.get("issue_date")).toLocalDate(), ((Date) r.get("due_date")).toLocalDate(), (String) r.get("currency"),
                supplier, client, lines, vat, (BigDecimal) r.get("net_total"), (BigDecimal) r.get("vat_total"),
                (BigDecimal) r.get("total"), notes));
    }

    /** Facturile din exportul în lot: aceleași filtre ca lista (C-002), cele mai vechi primele. */
    List<Long> xmlInvoiceIds(String q, LocalDate from, LocalDate to) {
        return jdbc.queryForList("select i.id " + FILTER + " and i.doc_type = 'FACTURA' order by i.issue_date, i.number, i.id",
                Long.class, filterArgs(q, from, to));
    }

    Optional<View> view(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select i.*, " + NUMBER + " as display_number, u.full_name as issued_by_name"
                + " from invoice i join series s on s.id = i.series_id join app_user u on u.id = i.issued_by where i.id = ?", id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = rows.get(0);
        Party client = new Party((String) r.get("client_type"), (String) r.get("client_name"), (String) r.get("client_cif"),
                (String) r.get("client_reg_com"), (String) r.get("client_cnp"), (String) r.get("client_address"),
                (String) r.get("client_city"), (String) r.get("client_county_code"), null, null);
        Party supplier = new Party(null, (String) r.get("supplier_name"), (String) r.get("supplier_cif"),
                (String) r.get("supplier_reg_com"), null, (String) r.get("supplier_address"), (String) r.get("supplier_city"),
                (String) r.get("supplier_county_code"), (String) r.get("supplier_iban"), (String) r.get("supplier_bank"));
        List<ViewLine> lines = jdbc.query("""
                select position, name, unit, quantity, unit_price, gross_unit_price, discount_percent, vat_rate_code, vat_percent,
                       net_amount, vat_amount
                from invoice_line where invoice_id = ? order by position""", new DataClassRowMapper<>(ViewLine.class), id);
        List<ViewVat> vat = jdbc.query("""
                select vat_rate_code, vat_percent, taxable_amount, vat_amount
                from invoice_vat_summary where invoice_id = ? order by vat_percent desc, vat_rate_code""",
                new DataClassRowMapper<>(ViewVat.class), id);
        List<String> notes = jdbc.queryForList("select text from invoice_legal_note where invoice_id = ? order by position",
                String.class, id);
        return Optional.of(new View(id, (String) r.get("doc_type"), (String) r.get("display_number"),
                ((Date) r.get("issue_date")).toLocalDate(), ((Date) r.get("due_date")).toLocalDate(), (String) r.get("currency"),
                client, supplier, lines, vat, (BigDecimal) r.get("net_total"), (BigDecimal) r.get("vat_total"),
                (BigDecimal) r.get("total"), notes, (String) r.get("issued_by_name")));
    }
}
