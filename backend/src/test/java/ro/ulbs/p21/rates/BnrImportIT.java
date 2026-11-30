package ro.ulbs.p21.rates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import ro.ulbs.p21.web.ApiException;

/**
 * Importul cursurilor BNR (D-008) din XML-ul salvat, fără rețea: idempotent, umple golurile,
 * fiecare încercare în bnr_import; o rulare fără cursuri noi e OK cu 0; o eroare de rețea se
 * reîncearcă o dată.
 */
@SpringBootTest
@Transactional
class BnrImportIT {

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void noRates() {
        jdbc.update("delete from bnr_rate");
        jdbc.update("delete from bnr_import");
    }

    private BnrImportService service(BnrSource source) {
        return new BnrImportService(jdbc, source, Duration.ZERO);
    }

    private Map<String, Object> lastLog() {
        return jdbc.queryForMap("select trigger, status, imported, latest_date, error from bnr_import order by id desc limit 1");
    }

    @Test
    void importsEurAndUsdAndLogsTheRun() throws Exception {
        BnrImportService.Result r = service(BnrXmlTest::saved).run(BnrImportService.MANUAL);

        assertThat(r.imported()).isEqualTo(20);
        assertThat(r.latestDate()).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(jdbc.queryForObject("select rate from bnr_rate where rate_date = '2026-11-27' and currency = 'EUR'", BigDecimal.class))
                .isEqualByComparingTo("5.3434");
        assertThat(lastLog()).containsEntry("trigger", "MANUAL").containsEntry("status", "OK").containsEntry("imported", 20)
                .containsEntry("error", null);
    }

    @Test
    void aRunWithoutNewRatesIsOkWithZero() throws Exception {
        service(BnrXmlTest::saved).run(BnrImportService.AUTO);
        BnrImportService.Result again = service(BnrXmlTest::saved).run(BnrImportService.AUTO);

        assertThat(again.imported()).isZero();
        assertThat(again.latestDate()).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(lastLog()).containsEntry("trigger", "AUTO").containsEntry("status", "OK").containsEntry("imported", 0);
        assertThat(jdbc.queryForObject("select count(*) from bnr_rate", Integer.class)).isEqualTo(20);
    }

    @Test
    void fillsTheGapsAndKeepsTheRatesAlreadyImported() throws Exception {
        jdbc.update("insert into bnr_rate (rate_date, currency, rate) values ('2026-11-27', 'EUR', 5.3434)");

        assertThat(service(BnrXmlTest::saved).run(BnrImportService.AUTO).imported()).isEqualTo(19);
    }

    @Test
    void aNetworkErrorIsRetriedOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        BnrSource flaky = () -> {
            if (calls.incrementAndGet() == 1) {
                throw new IOException("timeout");
            }
            return BnrXmlTest.saved();
        };

        assertThat(service(flaky).run(BnrImportService.AUTO).imported()).isEqualTo(20);
        assertThat(calls).hasValue(2);
    }

    @Test
    void aFailedRunIsLoggedAndReportedAsBnrUnavailable() {
        AtomicInteger calls = new AtomicInteger();
        BnrSource down = () -> {
            calls.incrementAndGet();
            throw new IOException("connection refused");
        };

        assertThatThrownBy(() -> service(down).run(BnrImportService.MANUAL))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.code()).isEqualTo("BNR_UNAVAILABLE");
                });
        assertThat(calls).hasValue(2);
        assertThat(lastLog()).containsEntry("status", "ERROR").containsEntry("imported", 0).containsEntry("error", "BNR_UNAVAILABLE");
    }

    @Test
    void anInvalidXmlIsLoggedWithoutRetry() {
        AtomicInteger calls = new AtomicInteger();
        BnrSource html = () -> {
            calls.incrementAndGet();
            return "<html>BNR</html>".getBytes();
        };

        assertThatThrownBy(() -> service(html).run(BnrImportService.AUTO)).isInstanceOf(ApiException.class);
        assertThat(calls).hasValue(1);
        assertThat(lastLog()).containsEntry("status", "ERROR").containsEntry("error", "BNR_INVALID_XML");
        assertThat(jdbc.queryForObject("select count(*) from bnr_rate", Integer.class)).isZero();
    }
}
