package ro.ulbs.p21.invoices;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Reminder-ele automate (D-072): zilnic la 09:00, ora României. Oprit implicit; pornește doar cu
 * P21_REMINDERS_AUTO=true în .env (p21.reminders.auto). Regula (zile după termen, la câte zile se
 * repetă, câte cel mult) e în ReminderService.dueForAuto.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "p21.reminders.auto", havingValue = "true")
class ReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final ReminderService service;

    ReminderJob(ReminderService service) {
        this.service = service;
    }

    @Scheduled(cron = "0 0 9 * * *", zone = "Europe/Bucharest")
    void daily() {
        try {
            service.runAuto(InvoiceService.today());
        } catch (RuntimeException e) {
            log.warn("Reminder-ele automate nu au rulat: {}", e.getMessage());
        }
    }
}
