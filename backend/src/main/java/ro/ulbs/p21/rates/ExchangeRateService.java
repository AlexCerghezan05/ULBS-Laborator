package ro.ulbs.p21.rates;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Cursul pentru o factură în EUR/USD (D-008, D-061) și citirile pentru DS-p21-exchange-rates. */
@Service
public class ExchangeRateService {

    /**
     * Cursul ales: ultimul curs BNR anterior datei emiterii. expectedDate = ziua bancară precedentă;
     * fallback = cursul e mai vechi decât ea („curs de rezervă”, cu mențiune).
     */
    public record Choice(String currency, BigDecimal rate, LocalDate rateDate, boolean fallback, LocalDate expectedDate) {
    }

    record DayRates(LocalDate date, BigDecimal eur, BigDecimal usd) {
    }

    record LastImport(OffsetDateTime at, String trigger, String status, int imported, LocalDate latestDate, String message) {
    }

    private record Row(LocalDate rateDate, BigDecimal rate) {
    }

    private final JdbcTemplate jdbc;

    ExchangeRateService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Choice> choose(String currency, LocalDate issueDate) {
        return jdbc.query("""
                        select rate_date, rate from bnr_rate where currency = ? and rate_date < ?
                        order by rate_date desc limit 1""",
                        new DataClassRowMapper<>(Row.class), currency, Date.valueOf(issueDate)).stream().findFirst()
                .map(r -> {
                    LocalDate expected = BankCalendar.previousBankDay(issueDate);
                    return new Choice(currency, r.rate(), r.rateDate(), r.rateDate().isBefore(expected), expected);
                });
    }

    /** Ultimele zile cu curs, cele mai noi primele. */
    List<DayRates> latest(int days) {
        return jdbc.query("""
                select rate_date as date,
                       max(rate) filter (where currency = 'EUR') as eur,
                       max(rate) filter (where currency = 'USD') as usd
                from bnr_rate group by rate_date order by rate_date desc limit ?""",
                new DataClassRowMapper<>(DayRates.class), days);
    }

    Optional<LastImport> lastImport() {
        return jdbc.query("""
                select at, trigger, status, imported, latest_date, error as message
                from bnr_import order by id desc limit 1""", new DataClassRowMapper<>(LastImport.class)).stream().findFirst();
    }
}
