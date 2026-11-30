package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** D-058 în baza de date (V12): Σ încasări ≤ total + Σ storno, și la corectarea unei încasări. */
@SpringBootTest
@Transactional
class PaymentLimitIT {

    @Autowired
    private JdbcTemplate jdbc;

    private DbFixtures fx;
    private long series;
    private long invoice;

    @BeforeEach
    void setUp() {
        fx = new DbFixtures(jdbc);
        series = fx.series("FACTURA");
        invoice = fx.invoice(series);
    }

    private static String sqlState(Throwable e) {
        return ((SQLException) ((DataAccessException) e).getMostSpecificCause()).getSQLState();
    }

    @Test
    void paymentsUpToTheTotalAreAccepted() {
        fx.payment(invoice, "300.00", "TRANSFER");
        fx.payment(invoice, "60.00", "NUMERAR");
        assertThat(jdbc.queryForObject("select sum(amount)::text from payment where invoice_id = ?", String.class, invoice))
                .isEqualTo("360.00");
    }

    @Test
    void aPaymentOverTheRemainingBalanceIsRejected() {
        fx.payment(invoice, "300.00", "TRANSFER");
        assertThatThrownBy(() -> fx.payment(invoice, "60.01", "NUMERAR"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo("P0P22"));
    }

    @Test
    void theRemainingBalanceIsReducedByAStorno() {
        long client = jdbc.queryForObject("select client_id from invoice where id = ?", Long.class, invoice);
        fx.invoice(series, Map.of("client_id", client, "doc_type", "STORNO", "original_invoice_id", invoice,
                "original_doc_type", "FACTURA", "net_total", new BigDecimal("-99.17"), "vat_total", new BigDecimal("-20.83"),
                "total", new BigDecimal("-120.00"), "net_total_ron", new BigDecimal("-99.17"),
                "vat_total_ron", new BigDecimal("-20.83"), "total_ron", new BigDecimal("-120.00")));
        fx.payment(invoice, "240.00", "TRANSFER");
        assertThatThrownBy(() -> fx.payment(invoice, "0.01", "NUMERAR"))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo("P0P22"));
    }

    @Test
    void correctingAPaymentOverTheBalanceIsRejected() {
        long payment = fx.payment(invoice, "100.00", "TRANSFER");
        fx.payment(invoice, "200.00", "TRANSFER");
        jdbc.update("update payment set amount = 160.00 where id = ?", payment);
        assertThatThrownBy(() -> jdbc.update("update payment set amount = 160.01 where id = ?", payment))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo("P0P22"));
    }
}
