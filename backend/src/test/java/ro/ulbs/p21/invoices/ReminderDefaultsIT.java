package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminder-ele cu configurarea implicită (D-072): fără SMTP în configurare, emailul „nu este
 * configurat”; job-ul automat e oprit; regula lui (3 zile după termen, apoi la 7 zile, cel mult 3).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReminderDefaultsIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private ReminderService service;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long client;
    private long invoice;
    private LocalDate due;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        client = fx.client(InvoiceApiFixtures.unique("CLIENT AUTO "));
        jdbc.update("update client set email = 'plata@client-exemplu.ro' where id = ?", client);
        invoice = fx.issued(session, body(fx.series(), client, today(), null, List.of(s1Line())));
        due = today();
    }

    /** Un reminder în jurnal, trimis la 09:00 (ora României) în ziua dată. */
    private void logged(LocalDate day, String kind, String status) {
        Long user = "MANUAL".equals(kind) ? jdbc.queryForObject("select min(id) from app_user", Long.class) : null;
        jdbc.update("""
                insert into reminder_log (invoice_id, recipient_email, kind, sent_by, status, error_message, sent_at)
                values (?, 'plata@client-exemplu.ro', ?, ?, ?, ?, (?::date + time '09:00') at time zone 'Europe/Bucharest')""",
                invoice, kind, user, status, "OK".equals(status) ? null : "Serverul de email nu a răspuns.",
                java.sql.Date.valueOf(day));
    }

    @Test
    void withoutSmtpSettingsTheEmailIsNotConfigured() throws Exception {
        assertThat(context.getBeansOfType(JavaMailSender.class)).isEmpty();
        mvc.perform(get("/api/invoices/" + invoice + "/reminders").session(session))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"emailConfigured":false,"clientId":%d,"recipient":"plata@client-exemplu.ro","canSend":false,
                         "reason":"EMAIL_NOT_CONFIGURED","log":[]}""".formatted(client), true));
        mvc.perform(post("/api/invoices/" + invoice + "/reminders").session(session).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"EMAIL_NOT_CONFIGURED\"}", true));
        assertThat(jdbc.queryForObject("select count(*) from reminder_log where invoice_id = ?", Integer.class, invoice)).isZero();
    }

    @Test
    void theAutomaticJobIsOffByDefault() {
        assertThat(context.getBeansOfType(ReminderJob.class)).isEmpty();
        assertThat(context.getEnvironment().getProperty("p21.reminders.auto")).isEqualTo("false");
    }

    @Test
    void theFirstAutomaticReminderComesThreeDaysAfterTheDueDate() {
        assertThat(service.dueForAuto(due.plusDays(2))).doesNotContain(invoice);
        assertThat(service.dueForAuto(due.plusDays(3))).contains(invoice);
    }

    @Test
    void thenEverySevenDaysAfterTheLastSuccessfulReminder() {
        logged(due.plusDays(3), "AUTO", "OK");
        assertThat(service.dueForAuto(due.plusDays(9))).doesNotContain(invoice);
        assertThat(service.dueForAuto(due.plusDays(10))).contains(invoice);
        logged(due.plusDays(12), "MANUAL", "OK");
        assertThat(service.dueForAuto(due.plusDays(18))).doesNotContain(invoice);
        assertThat(service.dueForAuto(due.plusDays(19))).contains(invoice);
    }

    @Test
    void failedAttemptsDoNotCountAndAreRetried() {
        logged(due.plusDays(3), "AUTO", "ERROR");
        assertThat(service.dueForAuto(due.plusDays(4))).contains(invoice);
    }

    @Test
    void atMostThreeAutomaticReminders() {
        logged(due.plusDays(3), "AUTO", "OK");
        logged(due.plusDays(10), "AUTO", "OK");
        logged(due.plusDays(17), "MANUAL", "OK");
        assertThat(service.dueForAuto(due.plusDays(24))).contains(invoice);
        logged(due.plusDays(24), "AUTO", "OK");
        assertThat(service.dueForAuto(due.plusDays(60))).doesNotContain(invoice);
    }

    @Test
    void noAutomaticReminderWithoutClientEmailOrWhenPaid() throws Exception {
        jdbc.update("update client set email = null where id = ?", client);
        assertThat(service.dueForAuto(due.plusDays(3))).doesNotContain(invoice);
        jdbc.update("update client set email = 'plata@client-exemplu.ro' where id = ?", client);
        fx.pay(session, invoice, paymentBody(today(), "360.00", "TRANSFER")).andExpect(status().isCreated());
        assertThat(service.dueForAuto(due.plusDays(3))).doesNotContain(invoice);
    }
}
