package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * D-056 (Q-037): într-o serie CONTOR, data emiterii nu e înaintea ultimei facturi din aceeași
 * serie și același an; regula e în trigger-ul de numerotare (V11), deci ține și la SQL direct.
 */
@SpringBootTest
@Transactional
class IssueDateOrderIT {

    @Autowired
    private JdbcTemplate jdbc;

    private DbFixtures fx;

    @BeforeEach
    void setUp() {
        fx = new DbFixtures(jdbc);
    }

    private static Map<String, Object> on(int year, int month, int day) {
        LocalDate d = LocalDate.of(year, month, day);
        return Map.of("issue_date", d, "due_date", d);
    }

    @Test
    void theSameDayAndLaterDaysAreAllowed() {
        long series = fx.series("FACTURA");
        fx.invoice(series, on(2026, 11, 10));
        assertThatCode(() -> {
            fx.invoice(series, on(2026, 11, 10));
            fx.invoice(series, on(2026, 11, 11));
        }).doesNotThrowAnyException();
    }

    @Test
    void anotherYearOrAnotherSeriesIsNotCompared() {
        long series = fx.series("FACTURA");
        fx.invoice(series, on(2027, 1, 4));
        fx.invoice(series, on(2026, 11, 10));
        fx.invoice(fx.series("FACTURA"), on(2026, 1, 2));
    }

    @Test
    void anExternalSeriesIsNotCompared() {
        long series = fx.externalSeries();
        fx.invoice(series, Map.of("series_numbering", "EXTERN", "number", 88772, "issue_date", LocalDate.of(2026, 11, 28), "due_date", LocalDate.of(2026, 11, 28)));
        fx.invoice(series, Map.of("series_numbering", "EXTERN", "number", 88700, "issue_date", LocalDate.of(2026, 11, 2), "due_date", LocalDate.of(2026, 11, 2)));
    }

    @Test
    void anEarlierDayIsRefused() {
        long series = fx.series("FACTURA");
        fx.invoice(series, on(2026, 11, 10));
        assertThatThrownBy(() -> fx.invoice(series, on(2026, 11, 9)))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("înaintea ultimei facturi");
    }
}
