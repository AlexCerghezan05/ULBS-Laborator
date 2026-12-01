package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminder-ele de plată trimise manual (D-022, D-072, C-002), pe un server SMTP fals (GreenMail,
 * fără rețea): conținutul emailului, PDF-ul atașat, refuzurile, dublurile, drepturile și CSRF.
 */
@SpringBootTest(properties = {
        "p21.mail.host=localhost", "p21.mail.port=3025", "p21.mail.starttls=false",
        "p21.mail.from=facturare@exemplu.ro"})
@AutoConfigureMockMvc
@Transactional
class ReminderApiIT {

    @RegisterExtension
    static final GreenMailExtension SMTP = new GreenMailExtension(ServerSetupTest.SMTP);

    private static final DateTimeFormatter RO = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private long client;
    private long invoice;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        client = fx.client(InvoiceApiFixtures.unique("CLIENT REMINDER "));
        jdbc.update("update client set email = 'plata@client-exemplu.ro' where id = ?", client);
        invoice = fx.issued(session, body(series, client, today(), null, List.of(s1Line())));
    }

    private ResultActions send(MockHttpSession s, long id) throws Exception {
        return mvc.perform(post("/api/invoices/" + id + "/reminders").session(s).with(csrf()));
    }

    private ResultActions state(MockHttpSession s, long id) throws Exception {
        return mvc.perform(get("/api/invoices/" + id + "/reminders").session(s));
    }

    private String number(long id) {
        return jdbc.queryForObject("select " + InvoiceRepository.NUMBER
                + " from invoice i join series s on s.id = i.series_id where i.id = ?", String.class, id);
    }

    /** Textul simplu al emailului, oriunde ar sta în părțile lui. */
    private static String plainText(Part p) throws Exception {
        if (p.isMimeType("text/plain") && !Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition())) {
            return (String) p.getContent();
        }
        if (p.getContent() instanceof Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) {
                String s = plainText(mp.getBodyPart(i));
                if (s != null) {
                    return s;
                }
            }
        }
        return null;
    }

    /** Atașamentul emailului (singurul). */
    private static Part attachment(MimeMessage m) throws Exception {
        Multipart mp = (Multipart) m.getContent();
        for (int i = 0; i < mp.getCount(); i++) {
            if (Part.ATTACHMENT.equalsIgnoreCase(mp.getBodyPart(i).getDisposition())) {
                return mp.getBodyPart(i);
            }
        }
        throw new AssertionError("Emailul nu are atașament");
    }

    @Test
    void theEmailHasTheNumberDatesRemainingAmountAndThePdf() throws Exception {
        String no = number(invoice);
        send(session, invoice)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipient").value("plata@client-exemplu.ro"))
                .andExpect(jsonPath("$.kind").value("MANUAL"))
                .andExpect(jsonPath("$.sentBy").value("Test OPERATOR"))
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.error").isEmpty());

        MimeMessage[] got = SMTP.getReceivedMessages();
        assertThat(got).hasSize(1);
        MimeMessage m = got[0];
        assertThat(m.getAllRecipients()).extracting(Object::toString).containsExactly("plata@client-exemplu.ro");
        assertThat(m.getFrom()).extracting(Object::toString).containsExactly("facturare@exemplu.ro");
        assertThat(m.getSubject()).isEqualTo("Reminder de plată: factura " + no + " din " + today().format(RO));
        String plain = plainText(m);
        assertThat(plain)
                .contains("factura " + no + " din " + today().format(RO))
                .contains("cu termenul de plată " + today().format(RO))
                .contains("are un rest de plată de 360.00 Lei")
                .contains("Găsiți factura atașată")
                .contains(jdbc.queryForObject("select supplier_name from invoice where id = ?", String.class, invoice));

        Part pdf = attachment(m);
        assertThat(pdf.getFileName()).isEqualTo(no + ".pdf");
        assertThat(pdf.getContentType()).startsWith("application/pdf");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        pdf.getDataHandler().writeTo(bytes);
        assertThat(new String(bytes.toByteArray(), 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    void theRemainingAmountIsWhatIsLeftAfterPayments() throws Exception {
        fx.pay(session, invoice, paymentBody(today(), "100.00", "TRANSFER")).andExpect(status().isCreated());
        send(session, invoice).andExpect(status().isCreated());
        String plain = plainText(SMTP.getReceivedMessages()[0]);
        assertThat(plain).contains("are un rest de plată de 260.00 Lei");
    }

    @Test
    void theStateTellsTheClientEmailAndThatItCanBeSent() throws Exception {
        state(session, invoice)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"emailConfigured":true,"clientId":%d,"recipient":"plata@client-exemplu.ro","canSend":true,"reason":null,"log":[]}""".formatted(client), true));
    }

    @Test
    void aClientWithoutEmailGetsNoReminder() throws Exception {
        jdbc.update("update client set email = null where id = ?", client);
        send(session, invoice).andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"NO_CLIENT_EMAIL\"}", true));
        state(session, invoice).andExpect(jsonPath("$.canSend").value(false))
                .andExpect(jsonPath("$.reason").value("NO_CLIENT_EMAIL"))
                .andExpect(jsonPath("$.recipient").isEmpty());
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void theCurrentClientEmailIsUsedNotACopyFromIssue() throws Exception {
        jdbc.update("update client set email = 'nou@client-exemplu.ro' where id = ?", client);
        send(session, invoice).andExpect(status().isCreated()).andExpect(jsonPath("$.recipient").value("nou@client-exemplu.ro"));
        assertThat(SMTP.getReceivedMessages()[0].getAllRecipients()[0].toString()).isEqualTo("nou@client-exemplu.ro");
    }

    @Test
    void aPaidInvoiceGetsNoReminder() throws Exception {
        fx.pay(session, invoice, paymentBody(today(), "360.00", "TRANSFER")).andExpect(status().isCreated());
        send(session, invoice).andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"NOT_PAYABLE\"}", true));
        state(session, invoice).andExpect(jsonPath("$.reason").value("NOT_PAYABLE"));
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void aStornoGetsNoReminder() throws Exception {
        long storno = InvoiceApiFixtures.createdId(fx.storno(session, invoice,
                stornoBody(today(), new long[][] {{fx.lineIds(invoice).get(0), 1}})).andExpect(status().isCreated()));
        send(session, storno).andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"NOT_PAYABLE\"}", true));
        send(session, invoice).andExpect(status().isConflict());
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void anUnknownInvoiceIs404() throws Exception {
        send(session, Long.MAX_VALUE).andExpect(status().isNotFound()).andExpect(content().json("{\"error\":\"NOT_FOUND\"}", true));
        state(session, Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    void aSecondReminderTheSameDayIsRefused() throws Exception {
        send(session, invoice).andExpect(status().isCreated());
        send(fx.sessionFor("ADMIN"), invoice).andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"ALREADY_SENT_TODAY\"}", true));
        state(session, invoice).andExpect(jsonPath("$.canSend").value(false))
                .andExpect(jsonPath("$.reason").value("ALREADY_SENT_TODAY"))
                .andExpect(jsonPath("$.log.length()").value(1));
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    @Test
    void anAutomaticReminderTodayAlsoBlocksTheManualOne() throws Exception {
        jdbc.update("insert into reminder_log (invoice_id, recipient_email, kind) values (?, 'plata@client-exemplu.ro', 'AUTO')", invoice);
        send(session, invoice).andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"ALREADY_SENT_TODAY\"}", true));
    }

    @Test
    void aFailedAttemptTodayDoesNotBlockARetry() throws Exception {
        jdbc.update("""
                insert into reminder_log (invoice_id, recipient_email, kind, status, error_message)
                values (?, 'plata@client-exemplu.ro', 'AUTO', 'ERROR', 'Serverul de email nu a răspuns.')""", invoice);
        state(session, invoice).andExpect(jsonPath("$.canSend").value(true));
        send(session, invoice).andExpect(status().isCreated());
        state(session, invoice)
                .andExpect(jsonPath("$.log.length()").value(2))
                .andExpect(jsonPath("$.log[0].kind").value("AUTO"))
                .andExpect(jsonPath("$.log[0].sentBy").isEmpty())
                .andExpect(jsonPath("$.log[0].status").value("ERROR"))
                .andExpect(jsonPath("$.log[0].error").value("Serverul de email nu a răspuns."))
                .andExpect(jsonPath("$.log[1].status").value("OK"));
    }

    @Test
    void theAccountantReadsTheLogButCannotSend() throws Exception {
        MockHttpSession contabil = fx.sessionFor("CONTABIL");
        state(contabil, invoice).andExpect(status().isOk());
        send(contabil, invoice).andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"FORBIDDEN\"}", true));
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void withoutASessionBothRoutesAre401() throws Exception {
        mvc.perform(get("/api/invoices/" + invoice + "/reminders")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/invoices/" + invoice + "/reminders").with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test
    void sendingWithoutTheCsrfTokenIsRefused() throws Exception {
        mvc.perform(post("/api/invoices/" + invoice + "/reminders").session(session))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"CSRF\"}", true));
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }
}
