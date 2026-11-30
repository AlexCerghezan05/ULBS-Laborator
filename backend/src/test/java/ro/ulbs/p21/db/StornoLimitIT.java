package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * D-059 în baza de date (V12): linia de storno e legată de o linie a facturii originale, are
 * semnul opus și nu trece de cantitatea rămasă nestornată; storno-urile nu trec de totalul facturii.
 */
@SpringBootTest
@Transactional
class StornoLimitIT {

    @Autowired
    private JdbcTemplate jdbc;

    private DbFixtures fx;
    private long series;
    private long invoice;
    private long line;

    @BeforeEach
    void setUp() {
        fx = new DbFixtures(jdbc);
        series = fx.series("FACTURA");
        // 3 × 120.00 cu TVA = 360.00 (297.52 + 62.48)
        invoice = fx.invoice(series);
        line = jdbc.queryForObject("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount)
                values (?, 1, 'Inchiriere masina 1 zi', 'buc', 3, 99.1733, 'S21', 297.52, 120.00, 62.48) returning id""",
                Long.class, invoice);
    }

    private long storno(String total) {
        BigDecimal t = new BigDecimal(total);
        BigDecimal net = t.divide(new BigDecimal("1.21"), 2, java.math.RoundingMode.HALF_UP);
        Map<String, Object> v = new HashMap<>();
        v.put("client_id", jdbc.queryForObject("select client_id from invoice where id = ?", Long.class, invoice));
        v.put("doc_type", "STORNO");
        v.put("original_invoice_id", invoice);
        v.put("original_doc_type", "FACTURA");
        v.put("net_total", net);
        v.put("vat_total", t.subtract(net));
        v.put("total", t);
        v.put("net_total_ron", net);
        v.put("vat_total_ron", t.subtract(net));
        v.put("total_ron", t);
        return fx.invoice(series, v);
    }

    private void stornoLine(long stornoId, int position, String quantity, Long originalLine) {
        jdbc.update("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount, original_line_id)
                values (?, ?, 'Inchiriere masina 1 zi', 'buc', ?, 99.1733, 'S21', -99.17, 120.00, -20.83, ?)""",
                stornoId, position, new BigDecimal(quantity), originalLine);
    }

    private static String sqlState(Throwable e) {
        return ((SQLException) ((DataAccessException) e).getMostSpecificCause()).getSQLState();
    }

    @Test
    void partialStornoLinesUpToTheRemainingQuantityAreAccepted() {
        stornoLine(storno("-120.00"), 1, "-1", line);
        stornoLine(storno("-240.00"), 1, "-2", line);
        assertThat(jdbc.queryForObject("select sum(quantity)::int from invoice_line where original_line_id = ?", Integer.class, line))
                .isEqualTo(-3);
    }

    @Test
    void aStornoLineOverTheRemainingQuantityIsRejected() {
        stornoLine(storno("-240.00"), 1, "-2", line);
        long second = storno("-120.00");
        assertThatThrownBy(() -> stornoLine(second, 1, "-2", line))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo("P0P23"));
    }

    @Test
    void aStornoLineWithTheSameSignAsTheOriginalIsRejected() {
        long s = storno("-120.00");
        assertThatThrownBy(() -> stornoLine(s, 1, "1", line)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aStornoLineWithoutAnOriginalLineIsRejected() {
        long s = storno("-120.00");
        assertThatThrownBy(() -> stornoLine(s, 1, "-1", null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aStornoLineLinkedToALineOfAnotherInvoiceIsRejected() {
        long other = fx.invoice(series);
        long otherLine = jdbc.queryForObject("""
                insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount,
                                          gross_unit_price, vat_amount)
                values (?, 1, 'X', 'buc', 3, 99.1733, 'S21', 297.52, 120.00, 62.48) returning id""", Long.class, other);
        long s = storno("-120.00");
        assertThatThrownBy(() -> stornoLine(s, 1, "-1", otherLine)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anInvoiceLineCannotHaveAnOriginalLine() {
        long other = fx.invoice(series);
        assertThatThrownBy(() -> stornoLine(other, 1, "1", line)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void stornosOverTheInvoiceTotalAreRejected() {
        storno("-240.00");
        assertThatThrownBy(() -> storno("-240.00"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo("P0P23"));
    }
}
