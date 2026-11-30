package ro.ulbs.p21.rates;

import java.time.LocalDate;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Importul automat al cursurilor BNR (D-008). BNR publică în jurul orei 13:00 în zilele bancare
 * (D-061): job-ul rulează din 15 în 15 minute între 13:00 și 16:45 până apare cursul zilei, deci
 * încercările ratate se reiau singure. La pornire, un import pe un fir separat: nu întârzie pornirea
 * și nu pică health check-ul sau deploy-ul dacă BNR nu răspunde. Oprit în teste (p21.bnr.schedule=false).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "p21.bnr.schedule", havingValue = "true", matchIfMissing = true)
class BnrImportJob {

    private static final Logger log = LoggerFactory.getLogger(BnrImportJob.class);
    private static final ZoneId ZONE = ZoneId.of("Europe/Bucharest");

    private final BnrImportService service;
    private final JdbcTemplate jdbc;

    BnrImportJob(BnrImportService service, JdbcTemplate jdbc) {
        this.service = service;
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    void atStartup() {
        Thread.ofVirtual().name("bnr-import-start").start(this::runQuietly);
    }

    @Scheduled(cron = "0 */15 13-16 * * MON-FRI", zone = "Europe/Bucharest")
    void daily() {
        LocalDate today = LocalDate.now(ZONE);
        boolean haveToday = jdbc.queryForObject("select count(*) from bnr_rate where rate_date = ?", Integer.class,
                java.sql.Date.valueOf(today)) > 0;
        if (BankCalendar.isBankDay(today) && !haveToday) {
            runQuietly();
        }
    }

    /** Eșecul e deja în bnr_import și în log (BnrImportService); aici nu oprește nimic. */
    private void runQuietly() {
        try {
            service.run(BnrImportService.AUTO);
        } catch (RuntimeException e) {
            log.warn("Importul automat BNR nu a reușit: {}", e.getMessage());
        }
    }
}
