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
import ro.ulbs.p21.invoices.InvoiceDtos.DocumentRef;
import ro.ulbs.p21.invoices.InvoiceDtos.InvoiceRate;
import ro.ulbs.p21.invoices.InvoiceDtos.ListItem;
import ro.ulbs.p21.invoices.InvoiceDtos.Party;
import ro.ulbs.p21.invoices.InvoiceDtos.PaymentRow;
import ro.ulbs.p21.invoices.InvoiceDtos.SeriesOption;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoFormLine;
import ro.ulbs.p21.invoices.InvoiceDtos.StornoRef;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewLine;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewVat;
import ro.ulbs.p21.invoices.InvoiceDtos.VatRateOption;

/** Citirile și scrierile pentru facturi (C-002). Numărul îl pune trigger-ul la INSERT (D-048). */
@Repository
class InvoiceRepository {

    static final int PAGE_SIZE = 50;
    private static final String RON = InvoiceService.RON;

    /** Seria și numărul, ca pe factură (Aa0060); după lățimea seriei, numărul nu se taie (Q-008). */
    static final String NUMBER = """
            s.name || case when length(i.number::text) >= s.number_width then i.number::text
                           else lpad(i.number::text, s.number_width, '0') end""";

    /** Numărul chitanței, cu spațiu între serie și număr (Aa 0021), ca pe chitanțele clientului. */
    static final String RECEIPT_NUMBER = """
            rs.name || ' ' || case when length(r.number::text) >= rs.number_width then r.number::text
                                   else lpad(r.number::text, rs.number_width, '0') end""";

    /**
     * Sumele storno-urilor și ale încasărilor fiecărei facturi, pentru status și restul de plată
     * (A1, D-058). Se adaugă după join-ul cu seria.
     */
    static final String AMOUNTS = """

             left join lateral (select coalesce(sum(st.total), 0) as storno from invoice st where st.original_invoice_id = i.id) st on true
             left join lateral (select coalesce(sum(p.amount), 0) as paid from payment p where p.invoice_id = i.id) pa on true
            """;

    /** Restul de plată: total + storno − încasări; null pe un storno. */
    static final String REMAINING = "case when i.doc_type = 'FACTURA' then i.total + st.storno - pa.paid end";

    /**
     * Statusul (A1), cu prioritatea: stornată, plătită, restantă (termen depășit; parametrul e ziua
     * de azi a firmei), parțial plătită, neîncasată; STORNO pe un storno.
     */
    static final String STATUS = """
            case when i.doc_type = 'STORNO' then 'STORNO'
                 when st.storno <> 0 and i.total + st.storno = 0 then 'STORNATA'
                 when i.total + st.storno - pa.paid <= 0 then 'PLATITA'
                 when i.due_date < ? then 'RESTANTA'
                 when pa.paid > 0 then 'PARTIAL'
                 else 'NEINCASATA' end""";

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
                   String vatRateCode, BigDecimal netAmount, BigDecimal grossUnitPrice, BigDecimal vatAmount, Long originalLineId) {
    }

    /** Factura de stornat, citită cu lock (D-059): stornoSum = Σ totalurilor storno-urilor ei (negative). */
    record StornoTarget(long id, String docType, String numbering, String currency, BigDecimal total, BigDecimal stornoSum,
                        String number, String clientName, String seriesName) {
    }

    /** O linie a facturii de stornat, cu ce s-a stornat deja din ea (cantitate, net și TVA, cu semn opus). */
    record OriginalLine(long id, int position, Long productId, String name, String unit, BigDecimal quantity, BigDecimal unitPrice,
                        BigDecimal grossUnitPrice, BigDecimal discountPercent, String vatRateCode, BigDecimal vatPercent,
                        BigDecimal netAmount, BigDecimal vatAmount, BigDecimal stornoedQuantity, BigDecimal stornoedNet,
                        BigDecimal stornoedVat) {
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
     * seriei până la commit. În RON, sumele în RON sunt aceleași (invoice_ron_equivalent); la EUR/USD,
     * cursul ales și echivalentul în RON (D-008, D-062); rate e null în RON.
     */
    long insertInvoice(long seriesId, LocalDate issueDate, LocalDate dueDate, Client c, Company s, String currency,
                       ro.ulbs.p21.rates.ExchangeRateService.Choice rate, BigDecimal net, BigDecimal vat, BigDecimal total,
                       InvoiceService.RonTotals ron, long issuedBy) {
        return jdbc.queryForObject("""
                insert into invoice (doc_type, series_id, series_type, issue_date, due_date,
                                     client_id, client_type, client_name, client_cif, client_reg_com, client_cnp,
                                     client_address, client_city, client_county_code,
                                     supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                                     supplier_county_code, supplier_iban, supplier_bank, currency,
                                     exchange_rate, exchange_rate_date, fallback_rate,
                                     net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
                values ('FACTURA', ?, 'FACTURA', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                returning id""", Long.class,
                seriesId, Date.valueOf(issueDate), Date.valueOf(dueDate),
                c.id(), c.clientType(), c.name(), c.cif(), c.regCom(), c.cnp(), c.address(), c.city(), c.countyCode(),
                s.name(), s.cif(), s.regCom(), s.address(), s.city(), s.countyCode(), s.iban(), s.bank(), currency,
                rate == null ? null : rate.rate(), rate == null ? null : Date.valueOf(rate.rateDate()), rate != null && rate.fallback(),
                net, vat, total, ron.net(), ron.vat(), ron.total(), issuedBy);
    }

    /** Liniile, TVA-ul pe cote și mențiunile: în tranzacția facturii, fără savepoint (PATTERN-003). */
    void insertChildren(long invoiceId, List<NewLine> lines, List<InvoiceCalculator.VatGroup> vat, List<String> notes) {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            rows.add(new Object[] {invoiceId, i + 1, l.productId(), l.name(), l.unit(), l.quantity(), l.unitPrice(),
                    l.discountPercent(), l.vatRateCode(), l.netAmount(), l.grossUnitPrice(), l.vatAmount(), l.originalLineId()});
        }
        jdbc.batchUpdate("""
                insert into invoice_line (invoice_id, position, product_id, name, unit, quantity, unit_price, discount_percent,
                                          vat_rate_code, net_amount, gross_unit_price, vat_amount, original_line_id)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows);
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

    private static final String FILTER = "from invoice i join series s on s.id = i.series_id" + AMOUNTS + """
            where (cast(? as text) is null or lower(i.client_name) like ? or lower(coalesce(i.client_cif, '')) like ?)
              and (cast(? as date) is null or i.issue_date >= ?)
              and (cast(? as date) is null or i.issue_date <= ?)
              and (cast(? as bigint) is null or i.client_id = ?)""";

    /** clientId: doar documentele clientului (pagina clientului, DS-p21-clients). */
    private static Object[] filterArgs(String q, LocalDate from, LocalDate to, Long clientId) {
        String like = q == null ? null : "%" + q + "%";
        Date f = from == null ? null : Date.valueOf(from);
        Date t = to == null ? null : Date.valueOf(to);
        return new Object[] {like, like, like, f, f, t, t, clientId, clientId};
    }

    long count(String q, LocalDate from, LocalDate to, Long clientId) {
        return jdbc.queryForObject("select count(*) " + FILTER, Long.class, filterArgs(q, from, to, clientId));
    }

    List<ListItem> page(String q, LocalDate from, LocalDate to, Long clientId, int page) {
        Object[] args = filterArgs(q, from, to, clientId);
        Object[] all = java.util.Arrays.copyOf(args, args.length + 2);
        all[args.length] = PAGE_SIZE;
        all[args.length + 1] = (long) page * PAGE_SIZE;
        Object[] withToday = new Object[all.length + 1];
        withToday[0] = Date.valueOf(InvoiceService.today());
        System.arraycopy(all, 0, withToday, 1, all.length);
        return jdbc.query("select i.id, i.doc_type, " + NUMBER + " as number, i.issue_date, i.due_date, i.client_name, i.total, i.currency, "
                        + STATUS + " as status, " + REMAINING + " as remaining "
                        + FILTER + " order by i.issue_date desc, i.number desc, i.id desc limit ? offset ?",
                new DataClassRowMapper<>(ListItem.class), withToday);
    }

    /** Numărul de pe factură (BT-1): seria EXTERN are numărul platformei, fără numele seriei (A1). */
    private static final String PRINTED_NUMBER = """
            case when s.numbering = 'EXTERN'
                 then case when length(i.number::text) >= s.number_width then i.number::text
                           else lpad(i.number::text, s.number_width, '0') end
                 else """ + "(" + NUMBER + ") end";

    /**
     * Factura sau storno-ul emis, pentru XML-ul e-Factura (D-009): copia de la emitere (D-027). Storno-ul
     * trimite la factura originală (BT-25, BT-26; D-059). Proforma nu are XML.
     */
    Optional<EFacturaXml.Invoice> xmlInvoice(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select i.*, " + NUMBER + " as display_number, "
                + PRINTED_NUMBER + " as printed_number, o.issue_date as original_issue_date, "
                + PRINTED_NUMBER.replace("i.", "o.").replace("s.", "os.") + " as original_number"
                + " from invoice i join series s on s.id = i.series_id"
                + " left join invoice o on o.id = i.original_invoice_id left join series os on os.id = o.series_id"
                + " where i.id = ? and i.doc_type in ('FACTURA', 'STORNO')", id);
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
                (BigDecimal) r.get("total"), RON.equals(r.get("currency")) ? null : (BigDecimal) r.get("vat_total_ron"),
                notes, (String) r.get("original_number"),
                r.get("original_issue_date") == null ? null : ((Date) r.get("original_issue_date")).toLocalDate()));
    }

    /** Facturile și storno-urile din exportul în lot: aceleași filtre ca lista (C-002), cele mai vechi primele. */
    List<Long> xmlInvoiceIds(String q, LocalDate from, LocalDate to) {
        return jdbc.queryForList("select i.id " + FILTER + " and i.doc_type in ('FACTURA', 'STORNO') order by i.issue_date, i.number, i.id",
                Long.class, filterArgs(q, from, to, null));
    }

    Optional<View> view(long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select i.*, " + NUMBER + " as display_number, u.full_name as issued_by_name, "
                + STATUS + " as status, " + REMAINING + " as remaining, s.numbering"
                + " from invoice i join series s on s.id = i.series_id" + AMOUNTS
                + " join app_user u on u.id = i.issued_by where i.id = ?", Date.valueOf(InvoiceService.today()), id);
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
        String status = (String) r.get("status");
        boolean stornoAllowed = "FACTURA".equals(r.get("doc_type")) && "CONTOR".equals(r.get("numbering"))
                && "RON".equals(r.get("currency")) && !"STORNATA".equals(status);
        InvoiceRate rate = r.get("exchange_rate") == null ? null : new InvoiceRate((String) r.get("currency"),
                (BigDecimal) r.get("exchange_rate"), ((Date) r.get("exchange_rate_date")).toLocalDate(), (Boolean) r.get("fallback_rate"));
        Long originalId = (Long) r.get("original_invoice_id");
        DocumentRef original = originalId == null ? null : new DocumentRef(originalId, number(originalId));
        return Optional.of(new View(id, (String) r.get("doc_type"), (String) r.get("display_number"),
                ((Date) r.get("issue_date")).toLocalDate(), ((Date) r.get("due_date")).toLocalDate(), (String) r.get("currency"),
                client, supplier, lines, vat, (BigDecimal) r.get("net_total"), (BigDecimal) r.get("vat_total"),
                (BigDecimal) r.get("total"), rate, (BigDecimal) r.get("net_total_ron"), (BigDecimal) r.get("vat_total_ron"),
                (BigDecimal) r.get("total_ron"), notes, (String) r.get("issued_by_name"), status, (BigDecimal) r.get("remaining"),
                stornoAllowed, original, stornos(id), payments(id)));
    }

    LocalDate issueDate(long invoiceId) {
        return jdbc.queryForObject("select issue_date from invoice where id = ?", LocalDate.class, invoiceId);
    }

    List<StornoRef> stornos(long invoiceId) {
        return jdbc.query("select i.id, " + NUMBER + " as number, i.issue_date, i.total from invoice i join series s on s.id = i.series_id"
                        + " where i.original_invoice_id = ? order by i.issue_date, i.number, i.id",
                new DataClassRowMapper<>(StornoRef.class), invoiceId);
    }

    List<PaymentRow> payments(long invoiceId) {
        return jdbc.query("select p.id, p.paid_on, p.method, " + RECEIPT_NUMBER + " as receipt_number, p.amount from payment p"
                        + " left join receipt r on r.payment_id = p.id left join series rs on rs.id = r.series_id"
                        + " where p.invoice_id = ? order by p.paid_on, p.id",
                new DataClassRowMapper<>(PaymentRow.class), invoiceId);
    }

    /**
     * Factura de stornat, cu lock pe rând până la commit (D-059, PATTERN-006): storno-urile și
     * încasările pe aceeași factură se fac una după alta. Lock-ul se ia înaintea celui pe contor.
     */
    Optional<StornoTarget> lockForStorno(long id) {
        return jdbc.query("select i.id, i.doc_type, s.numbering, i.currency, i.total,"
                        + " coalesce((select sum(x.total) from invoice x where x.original_invoice_id = i.id), 0) as storno_sum, "
                        + NUMBER + " as number, i.client_name, s.name as series_name"
                        + " from invoice i join series s on s.id = i.series_id where i.id = ? for update of i",
                new DataClassRowMapper<>(StornoTarget.class), id).stream().findFirst();
    }

    List<OriginalLine> originalLines(long invoiceId) {
        return jdbc.query("""
                select l.id, l.position, l.product_id, l.name, l.unit, l.quantity, l.unit_price, l.gross_unit_price, l.discount_percent,
                       l.vat_rate_code, l.vat_percent, l.net_amount, l.vat_amount,
                       coalesce(sum(x.quantity), 0) as stornoed_quantity, coalesce(sum(x.net_amount), 0) as stornoed_net,
                       coalesce(sum(x.vat_amount), 0) as stornoed_vat
                from invoice_line l left join invoice_line x on x.original_line_id = l.id
                where l.invoice_id = ? group by l.id order by l.position""", new DataClassRowMapper<>(OriginalLine.class), invoiceId);
    }

    List<StornoFormLine> stornoFormLines(long invoiceId) {
        return originalLines(invoiceId).stream().map(l -> new StornoFormLine(l.id(), l.position(), l.name(), l.unit(), l.quantity(),
                l.stornoedQuantity(), l.quantity().add(l.stornoedQuantity()), l.grossUnitPrice(), l.discountPercent(),
                l.vatRateCode(), l.vatPercent(), l.netAmount().add(l.stornoedNet()), l.vatAmount().add(l.stornoedVat()))).toList();
    }

    List<String> legalNotes(long invoiceId) {
        return jdbc.queryForList("select text from invoice_legal_note where invoice_id = ? order by position", String.class, invoiceId);
    }

    /**
     * Storno-ul, după tot calculul (PATTERN-003): în seria facturii, cu clientul și furnizorul copiate
     * de pe ea (D-059), termenul = data emiterii. Doar în RON (stornoAllowed).
     */
    long insertStorno(long originalId, LocalDate issueDate, BigDecimal net, BigDecimal vat, BigDecimal total, long issuedBy) {
        return jdbc.queryForObject("""
                insert into invoice (doc_type, series_id, series_type, issue_date, due_date, original_invoice_id, original_doc_type,
                                     client_id, client_type, client_name, client_cif, client_reg_com, client_cnp,
                                     client_address, client_city, client_county_code,
                                     supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                                     supplier_county_code, supplier_iban, supplier_bank, currency,
                                     net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
                select 'STORNO', series_id, 'FACTURA', ?, ?, id, 'FACTURA',
                       client_id, client_type, client_name, client_cif, client_reg_com, client_cnp,
                       client_address, client_city, client_county_code,
                       supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                       supplier_county_code, supplier_iban, supplier_bank, 'RON',
                       ?, ?, ?, ?, ?, ?, ?
                from invoice where id = ? and doc_type = 'FACTURA' and currency = 'RON'
                returning id""", Long.class,
                Date.valueOf(issueDate), Date.valueOf(issueDate), net, vat, total, net, vat, total, issuedBy, originalId);
    }
}
