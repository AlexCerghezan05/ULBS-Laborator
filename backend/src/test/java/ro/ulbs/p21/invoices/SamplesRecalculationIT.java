package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import ro.ulbs.p21.invoices.InvoiceCalculator.LineInput;
import ro.ulbs.p21.invoices.InvoiceCalculator.Result;

/**
 * Facturile reale S1–S5 din seed (D-047, D-051), recalculate cu regula GROSS (D-052) doar din
 * cantitate, prețul cu TVA, discount și cotă: liniile, TVA-ul pe cote și totalurile ies exact ca
 * pe PDF-uri (SAMPLES.md).
 */
@SpringBootTest
class SamplesRecalculationIT {

    @Autowired
    private JdbcTemplate jdbc;

    private void assertRecalculated(String series, int number) {
        Map<String, Object> inv = jdbc.queryForMap("""
                select i.* from invoice i join series s on s.id = i.series_id
                where s.name = ? and s.doc_type = 'FACTURA' and i.number = ?""", series, number);
        long id = (Long) inv.get("id");
        List<Map<String, Object>> lines = jdbc.queryForList("select * from invoice_line where invoice_id = ? order by position", id);
        Result r = InvoiceCalculator.calculate(lines.stream().map(l -> new LineInput(
                (BigDecimal) l.get("quantity"), (BigDecimal) l.get("gross_unit_price"), (BigDecimal) l.get("discount_percent"),
                (String) l.get("vat_rate_code"), (BigDecimal) l.get("vat_percent"))).toList());

        String what = series + number;
        for (int i = 0; i < lines.size(); i++) {
            assertThat(r.lines().get(i).netAmount()).as(what + " net linia " + (i + 1)).isEqualByComparingTo((BigDecimal) lines.get(i).get("net_amount"));
            assertThat(r.lines().get(i).vatAmount()).as(what + " TVA linia " + (i + 1)).isEqualByComparingTo((BigDecimal) lines.get(i).get("vat_amount"));
            assertThat(r.lines().get(i).unitPrice()).as(what + " preț fără TVA linia " + (i + 1)).isEqualByComparingTo((BigDecimal) lines.get(i).get("unit_price"));
        }
        assertThat(r.netTotal()).as(what).isEqualByComparingTo((BigDecimal) inv.get("net_total"));
        assertThat(r.vatTotal()).as(what).isEqualByComparingTo((BigDecimal) inv.get("vat_total"));
        assertThat(r.total()).as(what).isEqualByComparingTo((BigDecimal) inv.get("total"));
        List<Map<String, Object>> summary = jdbc.queryForList(
                "select * from invoice_vat_summary where invoice_id = ? order by vat_rate_code", id);
        assertThat(r.vat()).hasSameSizeAs(summary);
        for (Map<String, Object> s : summary) {
            InvoiceCalculator.VatGroup g = r.vat().stream().filter(x -> x.vatRateCode().equals(s.get("vat_rate_code"))).findFirst().orElseThrow();
            assertThat(g.taxableAmount()).as(what).isEqualByComparingTo((BigDecimal) s.get("taxable_amount"));
            assertThat(g.vatAmount()).as(what).isEqualByComparingTo((BigDecimal) s.get("vat_amount"));
            assertThat(g.withinTolerance()).as(what + " BR-CO-17").isTrue();
        }
    }

    @Test
    void s1ToS4() {
        for (int number : new int[] {60, 56, 67, 68}) {
            assertRecalculated("Aa", number);
        }
    }

    @Test
    void s5WithTheReduction() {
        assertRecalculated("Bolt", 88772);
    }
}
