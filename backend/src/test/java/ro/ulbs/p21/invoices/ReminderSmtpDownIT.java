package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Serverul de email nu răspunde (D-072): 502, iar încercarea rămâne în jurnal ca ERROR. Fără
 * tranzacția testului, ca să se vadă că rândul se salvează chiar dacă răspunsul e o eroare.
 */
@SpringBootTest(properties = {"p21.mail.host=localhost", "p21.mail.port=1", "p21.mail.starttls=false"})
@AutoConfigureMockMvc
class ReminderSmtpDownIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate tx;

    private long series;

    /** Testul face commit: șterge jurnalul, factura și seria (SeedIT vrea doar seria Aa). */
    @AfterEach
    void cleanUp() {
        jdbc.update("delete from reminder_log where invoice_id in (select id from invoice where series_id = ?)", series);
        InvoiceApiFixtures.dropSeries(tx, jdbc, series);
    }

    @Test
    void aFailedSendIsLoggedAsErrorAndCanBeRetried() throws Exception {
        InvoiceApiFixtures fx = new InvoiceApiFixtures(jdbc, mvc);
        MockHttpSession session = fx.sessionFor("OPERATOR");
        long client = fx.client(InvoiceApiFixtures.unique("CLIENT SMTP "));
        jdbc.update("update client set email = 'plata@client-exemplu.ro' where id = ?", client);
        series = fx.series();
        long invoice = fx.issued(session, body(series, client, today(), null, List.of(s1Line())));

        mvc.perform(post("/api/invoices/" + invoice + "/reminders").session(session).with(csrf()))
                .andExpect(status().isBadGateway())
                .andExpect(content().json("{\"error\":\"EMAIL_SEND_FAILED\"}", true));

        assertThat(jdbc.queryForList("select status || ' ' || error_message from reminder_log where invoice_id = ?",
                String.class, invoice)).containsExactly("ERROR Serverul de email nu a răspuns.");
        mvc.perform(get("/api/invoices/" + invoice + "/reminders").session(session))
                .andExpect(jsonPath("$.canSend").value(true))
                .andExpect(jsonPath("$.log[0].status").value("ERROR"));
    }
}
