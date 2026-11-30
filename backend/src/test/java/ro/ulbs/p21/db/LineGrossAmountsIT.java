package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * D-052: linia păstrează prețul cu TVA (niciodată negativ, cel mult 4 zecimale) și TVA-ul ei (cel
 * mult 2 zecimale), amândouă obligatorii. Firma pornește cu regula de rotunjire GROSS.
 */
@SpringBootTest
@Transactional
class LineGrossAmountsIT {

    @Autowired
    private JdbcTemplate jdbc;

    private long invoice;

    @BeforeEach
    void setUp() {
        DbFixtures fx = new DbFixtures(jdbc);
        invoice = fx.invoice(fx.series("FACTURA"));
    }

    private void line(Object grossUnitPrice, Object vat) {
        jdbc.update("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount)
                values (?, 1, 'Reducere', 'buc', -1, 1.40, 'S21', -1.40, ?, ?)""", invoice, grossUnitPrice, vat);
    }

    @Test
    void reductionLineOfS5KeepsItsGrossPriceAndItsVat() {
        line(new BigDecimal("1.70"), new BigDecimal("-0.30"));
        assertThat(jdbc.queryForObject("select gross_unit_price::text || ' ' || vat_amount::text from invoice_line where invoice_id = ?",
                String.class, invoice)).isEqualTo("1.70 -0.30");
    }

    @Test
    void missingGrossPriceIsRejected() {
        assertThatThrownBy(() -> line(null, new BigDecimal("-0.30"))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void missingVatIsRejected() {
        assertThatThrownBy(() -> line(new BigDecimal("1.70"), null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeGrossPriceIsRejected() {
        assertThatThrownBy(() -> line(new BigDecimal("-1.70"), new BigDecimal("-0.30")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void grossPriceWithMoreThan4DecimalsIsRejectedNotRounded() {
        assertThatThrownBy(() -> line(new BigDecimal("1.70001"), new BigDecimal("-0.30")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void vatWithMoreThan2DecimalsIsRejectedNotRounded() {
        assertThatThrownBy(() -> line(new BigDecimal("1.70"), new BigDecimal("-0.294")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void newCompanyStartsWithTheGrossRoundingRule() {
        assertThat(jdbc.queryForObject("""
                select column_default from information_schema.columns
                where table_name = 'company' and column_name = 'rounding_rule'""", String.class)).startsWith("'GROSS'");
    }
}
