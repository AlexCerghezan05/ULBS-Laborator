package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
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
 * D-048: o serie EXTERN (facturile emise de o platformă, de ex. Bolt) păstrează numărul de pe
 * factură, unic în serie indiferent de an, fără contor și fără storno. Seriile CONTOR rămân ca
 * în D-005: numărul dat de apelant se ignoră.
 */
@SpringBootTest
@Transactional
class ExternalSeriesIT {

    @Autowired
    private JdbcTemplate jdbc;

    private DbFixtures fx;

    @BeforeEach
    void setUp() {
        fx = new DbFixtures(jdbc);
    }

    private long external(long series, Object number, Map<String, Object> more) {
        Map<String, Object> v = new HashMap<>(more);
        v.put("series_numbering", "EXTERN");
        v.put("number", number);
        return fx.invoice(series, v);
    }

    private long external(long series, Object number) {
        return external(series, number, Map.of());
    }

    @Test
    void newSeriesAreCounterSeriesByDefault() {
        long series = fx.series("FACTURA");
        assertThat(jdbc.queryForObject("select numbering from series where id = ?", String.class, series)).isEqualTo("CONTOR");
    }

    @Test
    void numberFromThePlatformIsKept() {
        long series = fx.externalSeries();
        assertThat(fx.numberOf(external(series, 88772))).isEqualTo(88772);
    }

    @Test
    void gapsAreAllowed() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThat(fx.numberOf(external(series, 90001))).isEqualTo(90001);
    }

    @Test
    void externalSeriesHasNoCounter() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThat(jdbc.queryForObject("select count(*) from series_counter where series_id = ?", Integer.class, series)).isZero();
    }

    @Test
    void missingNumberIsRejected() {
        long series = fx.externalSeries();
        assertThatThrownBy(() -> fx.invoice(series, Map.of("series_numbering", "EXTERN")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("obligatoriu");
    }

    @Test
    void duplicateNumberInTheSameSeriesIsRejected() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThatThrownBy(() -> external(series, 88772)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateNumberInAnotherYearIsRejected() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThatThrownBy(() -> external(series, 88772,
                Map.of("issue_date", LocalDate.of(2027, 1, 4), "due_date", LocalDate.of(2027, 1, 4))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameNumberInAnotherExternalSeriesIsAccepted() {
        external(fx.externalSeries(), 88772);
        assertThat(fx.numberOf(external(fx.externalSeries(), 88772))).isEqualTo(88772);
    }

    @Test
    void invoiceClaimingCounterNumberingOnAnExternalSeriesIsRejected() {
        long series = fx.externalSeries();
        assertThatThrownBy(() -> fx.invoice(series, Map.of("number", 88772)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invoiceClaimingExternalNumberingOnACounterSeriesIsRejected() {
        long series = fx.series("FACTURA");
        assertThatThrownBy(() -> external(series, 88772)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void counterSeriesStillIgnoresAGivenNumber() {
        external(fx.externalSeries(), 88772);
        long series = fx.series("FACTURA");
        assertThat(fx.numberOf(fx.invoice(series, Map.of("number", 88772)))).isEqualTo(1);
        assertThat(fx.numberOf(fx.invoice(series, Map.of("number", 88772)))).isEqualTo(2);
    }

    @Test
    void externalReceiptSeriesIsRejected() {
        assertThatThrownBy(() -> jdbc.update("insert into series (name, doc_type, numbering) values ('X1', 'CHITANTA', 'EXTERN')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void externalProformaSeriesIsRejected() {
        assertThatThrownBy(() -> jdbc.update("insert into series (name, doc_type, numbering) values ('X2', 'PROFORMA', 'EXTERN')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownNumberingIsRejected() {
        assertThatThrownBy(() -> jdbc.update("insert into series (name, doc_type, numbering) values ('X3', 'FACTURA', 'MANUAL')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unusedSeriesCanChangeItsNumbering() {
        long series = fx.series("FACTURA");
        jdbc.update("update series set numbering = 'EXTERN' where id = ?", series);
        assertThat(jdbc.queryForObject("select numbering from series where id = ?", String.class, series)).isEqualTo("EXTERN");
    }

    @Test
    void usedExternalSeriesCannotChangeItsNumbering() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThatThrownBy(() -> jdbc.update("update series set numbering = 'CONTOR' where id = ?", series))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void usedCounterSeriesCannotChangeItsNumbering() {
        long series = fx.series("FACTURA");
        fx.invoice(series);
        assertThatThrownBy(() -> jdbc.update("update series set numbering = 'EXTERN' where id = ?", series))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("documente emise");
    }

    /** O serie EXTERN nu are contor, deci „folosită” înseamnă că are facturi. */
    @Test
    void usedExternalSeriesCannotBeRenamed() {
        long series = fx.externalSeries();
        external(series, 88772);
        assertThatThrownBy(() -> jdbc.update("update series set name = 'Altceva' where id = ?", series))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("documente emise");
    }

    @Test
    void stornoInAnExternalSeriesIsRejected() {
        long series = fx.externalSeries();
        long original = external(series, 88772);
        Map<String, Object> storno = new HashMap<>(Map.of(
                "doc_type", "STORNO", "original_invoice_id", original, "original_doc_type", "FACTURA",
                "client_id", jdbc.queryForObject("select client_id from invoice where id = ?", Long.class, original),
                "net_total", new BigDecimal("-297.52"), "vat_total", new BigDecimal("-62.48"), "total", new BigDecimal("-360.00"),
                "net_total_ron", new BigDecimal("-297.52"), "vat_total_ron", new BigDecimal("-62.48"),
                "total_ron", new BigDecimal("-360.00")));
        assertThatThrownBy(() -> external(series, 88773, storno)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
