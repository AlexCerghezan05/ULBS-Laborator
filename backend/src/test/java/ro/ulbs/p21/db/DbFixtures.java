package ro.ulbs.p21.db;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Date de pornire pentru testele de integrare pe schemă: utilizator, client, serie, factură.
 * Numărul documentelor îl pune trigger-ul de la INSERT (D-005), deci fixture-urile nu-l dau.
 */
final class DbFixtures {

    private final JdbcTemplate jdbc;

    DbFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    long user() {
        return jdbc.queryForObject("insert into app_user (username, full_name, role) values (?, 'Test', 'OPERATOR') returning id",
                Long.class, unique("u-"));
    }

    long client() {
        return jdbc.queryForObject("""
                insert into client (client_type, name, cif, address, city, county_code)
                values ('PFA', 'Client test', '76543210', 'Str. X', 'Sibiu', 'RO-SB') returning id""", Long.class);
    }

    long series(String docType) {
        return jdbc.queryForObject("insert into series (name, doc_type) values (?, ?) returning id",
                Long.class, unique("T"), docType);
    }

    /** O serie de facturi EXTERN (D-048): numărul vine de pe factura platformei. */
    long externalSeries() {
        return jdbc.queryForObject("insert into series (name, doc_type, numbering) values (?, 'FACTURA', 'EXTERN') returning id",
                Long.class, unique("B"));
    }

    /** O factură RON de 297.52 + 62.48 = 360.00 pe seria dată; overrides înlocuiesc coloane. */
    long invoice(long seriesId, Map<String, Object> overrides) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("doc_type", "FACTURA");
        v.put("series_id", seriesId);
        v.put("series_type", "FACTURA");
        v.put("issue_date", LocalDate.of(2026, 11, 10));
        v.put("due_date", LocalDate.of(2026, 11, 10));
        v.put("client_id", client());
        v.put("client_type", "PFA");
        v.put("client_name", "Client test");
        v.put("client_cif", "76543210");
        v.put("client_address", "Str. X");
        v.put("client_city", "Sibiu");
        v.put("client_county_code", "RO-SB");
        v.put("supplier_name", "Furnizor test");
        v.put("supplier_cif", "RO12345674");
        v.put("supplier_reg_com", "J2023000123456");
        v.put("supplier_address", "Str. Y");
        v.put("supplier_city", "Sibiu");
        v.put("supplier_county_code", "RO-SB");
        v.put("currency", "RON");
        v.put("net_total", new BigDecimal("297.52"));
        v.put("vat_total", new BigDecimal("62.48"));
        v.put("total", new BigDecimal("360.00"));
        v.put("net_total_ron", new BigDecimal("297.52"));
        v.put("vat_total_ron", new BigDecimal("62.48"));
        v.put("total_ron", new BigDecimal("360.00"));
        v.put("issued_by", user());
        v.putAll(overrides);
        String cols = String.join(", ", v.keySet());
        String marks = v.keySet().stream().map(k -> "?").collect(Collectors.joining(", "));
        return jdbc.queryForObject("insert into invoice (" + cols + ") values (" + marks + ") returning id",
                Long.class, v.values().toArray());
    }

    /** Data emiterii după ultima factură reală din seed (S5, 28.11.2026), pentru seria Aa: D-056. */
    static final Map<String, Object> AFTER_S5 =
            Map.of("issue_date", LocalDate.of(2026, 11, 30), "due_date", LocalDate.of(2026, 11, 30));

    long invoice(long seriesId) {
        return invoice(seriesId, Map.of());
    }

    int numberOf(long invoiceId) {
        return jdbc.queryForObject("select number from invoice where id = ?", Integer.class, invoiceId);
    }

    /** O linie ca pe S1 (360.00 cu TVA pe bucată); TVA-ul liniei e 21% din net, rotunjit (D-052). */
    void line(long invoiceId, int position, String quantity, String netAmount) {
        BigDecimal net = new BigDecimal(netAmount);
        jdbc.update("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount)
                values (?, ?, 'Inchiriere masina 7 zile', '1', ?, 297.52, 'S21', ?, 360.00, ?)""",
                invoiceId, position, new BigDecimal(quantity), net,
                net.multiply(new BigDecimal("0.21")).setScale(2, java.math.RoundingMode.HALF_UP));
    }

    long payment(long invoiceId, String amount, String method) {
        return jdbc.queryForObject("""
                insert into payment (invoice_id, paid_on, amount, method)
                values (?, date '2026-11-10', ?, ?) returning id""", Long.class, invoiceId, new BigDecimal(amount), method);
    }

    long receipt(long paymentId, long seriesId) {
        return jdbc.queryForObject("""
                insert into receipt (payment_id, series_id, issue_date)
                values (?, ?, date '2026-11-10') returning id""", Long.class, paymentId, seriesId);
    }
}
