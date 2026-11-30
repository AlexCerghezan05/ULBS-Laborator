package ro.ulbs.p21.rates;

import java.io.IOException;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import ro.ulbs.p21.web.ApiException;

/**
 * Importul cursurilor BNR (D-008): descarcă XML-ul, inserează EUR și USD fără să schimbe un curs
 * deja importat (o rulare umple și golurile), apoi scrie încercarea în bnr_import. O eroare de
 * rețea se reîncearcă o dată; un XML greșit nu. Fără tranzacție: încercarea eșuată rămâne în log.
 */
@Service
public class BnrImportService {

    static final String AUTO = "AUTO";
    static final String MANUAL = "MANUAL";
    static final String UNAVAILABLE = "BNR_UNAVAILABLE";
    static final String INVALID_XML = "BNR_INVALID_XML";

    private static final Logger log = LoggerFactory.getLogger(BnrImportService.class);

    record Result(int imported, LocalDate latestDate) {
    }

    private final JdbcTemplate jdbc;
    private final BnrSource source;
    private final Duration retryDelay;

    @Autowired
    BnrImportService(JdbcTemplate jdbc, BnrSource source) {
        this(jdbc, source, Duration.ofSeconds(2));
    }

    BnrImportService(JdbcTemplate jdbc, BnrSource source, Duration retryDelay) {
        this.jdbc = jdbc;
        this.source = source;
        this.retryDelay = retryDelay;
    }

    /** trigger: AUTO (job-ul) sau MANUAL (Admin). Eșecul: 502 BNR_UNAVAILABLE, după ce s-a scris în log. */
    Result run(String trigger) {
        List<BnrXml.Rate> rates;
        try {
            rates = BnrXml.parse(fetchWithRetry());
        } catch (IOException e) {
            return fail(trigger, UNAVAILABLE, e);
        } catch (BnrXml.InvalidXmlException e) {
            return fail(trigger, INVALID_XML, e);
        }
        int imported = 0;
        for (BnrXml.Rate r : rates) {
            imported += jdbc.update("insert into bnr_rate (rate_date, currency, rate) values (?, ?, ?) on conflict do nothing",
                    Date.valueOf(r.date()), r.currency(), r.rate());
        }
        LocalDate latest = rates.stream().map(BnrXml.Rate::date).max(Comparator.naturalOrder()).orElseThrow();
        jdbc.update("insert into bnr_import (trigger, status, imported, latest_date) values (?, 'OK', ?, ?)",
                trigger, imported, Date.valueOf(latest));
        log.info("Import BNR {}: {} cursuri noi, cel mai nou din {}", trigger, imported, latest);
        return new Result(imported, latest);
    }

    private byte[] fetchWithRetry() throws IOException {
        try {
            return source.fetch();
        } catch (IOException first) {
            log.warn("Import BNR: prima încercare a eșuat ({}); reîncerc", first.getMessage());
            try {
                Thread.sleep(retryDelay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw first;
            }
            return source.fetch();
        }
    }

    private Result fail(String trigger, String error, Exception e) {
        jdbc.update("insert into bnr_import (trigger, status, imported, error) values (?, 'ERROR', 0, ?)", trigger, error);
        log.warn("Import BNR {} eșuat: {} ({})", trigger, error, e.getMessage());
        throw new ApiException(HttpStatus.BAD_GATEWAY, UNAVAILABLE);
    }
}
