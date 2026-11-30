package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * D-049: linia de reducere cu sumă fixă e o cantitate negativă × un preț pozitiv (S5: −1 × 1,40).
 * Prețul unitar nu e niciodată negativ (BR-27, fatal în EN 16931), iar totalul facturii rămâne ≥ 0.
 */
@SpringBootTest
@Transactional
class ReductionLineIT {

    @Autowired
    private JdbcTemplate jdbc;

    private void line(long invoice, int position, String name, String quantity, String unitPrice, String net,
                      String grossUnitPrice, String vat) {
        jdbc.update("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount)
                values (?, ?, ?, 'buc', ?, ?, 'S21', ?, ?, ?)""",
                invoice, position, name, new BigDecimal(quantity), new BigDecimal(unitPrice), new BigDecimal(net),
                new BigDecimal(grossUnitPrice), new BigDecimal(vat));
    }

    private long s5Totals(DbFixtures fx) {
        return fx.invoice(fx.series("FACTURA"), Map.of(
                "net_total", new BigDecimal("10.58"), "vat_total", new BigDecimal("2.22"), "total", new BigDecimal("12.80"),
                "net_total_ron", new BigDecimal("10.58"), "vat_total_ron", new BigDecimal("2.22"),
                "total_ron", new BigDecimal("12.80")));
    }

    @Test
    void invoiceWithAFixedAmountReductionLineIsAccepted() {
        DbFixtures fx = new DbFixtures(jdbc);
        long invoice = s5Totals(fx);
        line(invoice, 1, "Tarif de călătorie", "1", "11.98", "11.98", "14.50", "2.52");
        line(invoice, 2, "Reducere", "-1", "1.40", "-1.40", "1.70", "-0.30");
        assertThat(jdbc.queryForObject("select sum(net_amount)::text from invoice_line where invoice_id = ?", String.class, invoice))
                .isEqualTo("10.58");
        assertThat(jdbc.queryForObject("select discount_percent::text from invoice_line where invoice_id = ? and position = 2",
                String.class, invoice)).isEqualTo("0");
    }

    @Test
    void negativeUnitPriceIsRejected() {
        DbFixtures fx = new DbFixtures(jdbc);
        long invoice = s5Totals(fx);
        assertThatThrownBy(() -> line(invoice, 1, "Reducere", "1", "-1.40", "-1.40", "1.70", "-0.30"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invoiceTotalBelowZeroIsRejected() {
        DbFixtures fx = new DbFixtures(jdbc);
        assertThatThrownBy(() -> fx.invoice(fx.series("FACTURA"), Map.of(
                "net_total", new BigDecimal("-1.40"), "vat_total", new BigDecimal("-0.30"), "total", new BigDecimal("-1.70"),
                "net_total_ron", new BigDecimal("-1.40"), "vat_total_ron", new BigDecimal("-0.30"),
                "total_ron", new BigDecimal("-1.70"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
