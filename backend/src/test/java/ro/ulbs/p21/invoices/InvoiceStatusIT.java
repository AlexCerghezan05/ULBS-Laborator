package ro.ulbs.p21.invoices;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.createdId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.time.LocalDate;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Statusul și restul de plată în listă și pe pagina facturii (C-002, A1): stornată > plătită >
 * restantă > parțial plătită > neîncasată; storno-ul are statusul STORNO. Soldul per client:
 * facturat + storno − încasat, cu partea restantă (GET /api/clients/balances).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoiceStatusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private String clientName;
    private long client;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        clientName = InvoiceApiFixtures.unique("CLIENT STATUS ");
        client = fx.client(clientName);
    }

    private long invoice(LocalDate issue, LocalDate due, String line) throws Exception {
        return fx.issued(session, body(series, client, issue, due, List.of(line)));
    }

    private void pay(long id, String amount) throws Exception {
        fx.pay(session, id, paymentBody(today(), amount, "TRANSFER")).andExpect(status().isCreated());
    }

    private long stornoAll(long id) throws Exception {
        long lineId = fx.lineIds(id).get(0);
        int qty = jdbc.queryForObject("select quantity::int from invoice_line where id = ?", Integer.class, lineId);
        return createdId(fx.storno(session, id, stornoBody(today(), new long[][] {{lineId, qty}})).andExpect(status().isCreated()));
    }

    private void expectStatus(long id, String status, Object remaining) throws Exception {
        mvc.perform(get("/api/invoices/" + id).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(remaining == null ? jsonPath("$.remaining").doesNotExist() : jsonPath("$.remaining").value(remaining));
        mvc.perform(get("/api/invoices").param("q", clientName.toLowerCase()).session(session))
                .andExpect(jsonPath("$.items[?(@.id == " + id + ")].status").value(status));
    }

    @Test
    void eachStatusFollowsPaymentsStornoAndTheDueDate() throws Exception {
        LocalDate past = today().minusDays(10);
        long overdue = invoice(past, past.plusDays(5), s1Line());
        long overduePartial = invoice(past, past.plusDays(5), s1Line());
        long unpaid = invoice(today(), null, s1Line());
        long partial = invoice(today(), null, s1Line());
        long paid = invoice(today(), null, s1Line());
        long stornoed = invoice(today(), null, s1Line());
        long paidThenStornoed = invoice(today(), null, s1Line());

        pay(overduePartial, "100.00");
        pay(partial, "100.00");
        pay(paid, "360.00");
        long storno = stornoAll(stornoed);
        pay(paidThenStornoed, "360.00");
        stornoAll(paidThenStornoed);

        expectStatus(overdue, "RESTANTA", 360.00);
        expectStatus(overduePartial, "RESTANTA", 260.00);
        expectStatus(unpaid, "NEINCASATA", 360.00);
        expectStatus(partial, "PARTIAL", 260.00);
        expectStatus(paid, "PLATITA", 0.00);
        expectStatus(stornoed, "STORNATA", 0.00);
        expectStatus(paidThenStornoed, "STORNATA", -360.00);
        expectStatus(storno, "STORNO", null);
    }

    @Test
    void theInvoicePageListsPaymentsStornosAndTheOriginal() throws Exception {
        long id = invoice(today(), null, line("3", "120.00", "0", "S21"));
        fx.pay(session, id, paymentBody(today(), "50.00", "NUMERAR")).andExpect(status().isCreated());
        pay(id, "100.00");
        long storno = createdId(fx.storno(session, id, stornoBody(today(), new long[][] {{fx.lineIds(id).get(0), 1}})));

        mvc.perform(get("/api/invoices/" + id).session(fx.sessionFor("CONTABIL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIAL"))
                .andExpect(jsonPath("$.remaining").value(90.00))
                .andExpect(jsonPath("$.stornoAllowed").value(true))
                .andExpect(jsonPath("$.payments.length()").value(2))
                .andExpect(jsonPath("$.payments[0].method").value("NUMERAR"))
                .andExpect(jsonPath("$.payments[0].receiptNumber").isString())
                .andExpect(jsonPath("$.payments[0].amount").value(50.00))
                .andExpect(jsonPath("$.payments[1].receiptNumber").doesNotExist())
                .andExpect(jsonPath("$.stornos[0].id").value(storno))
                .andExpect(jsonPath("$.stornos[0].total").value(-120.00))
                .andExpect(jsonPath("$.originalInvoice").doesNotExist());

        mvc.perform(get("/api/invoices/" + storno).session(session))
                .andExpect(jsonPath("$.docType").value("STORNO"))
                .andExpect(jsonPath("$.stornoAllowed").value(false))
                .andExpect(jsonPath("$.originalInvoice.id").value(id))
                .andExpect(jsonPath("$.originalInvoice.number").value(fx.seriesName(series) + "0001"))
                .andExpect(jsonPath("$.payments.length()").value(0));
    }

    @Test
    void theClientBalanceSumsInvoicesStornosAndPayments() throws Exception {
        LocalDate past = today().minusDays(10);
        invoice(past, past, s1Line());
        long current = invoice(today(), null, line("3", "120.00", "0", "S21"));
        createdId(fx.storno(session, current, stornoBody(today(), new long[][] {{fx.lineIds(current).get(0), 1}})));
        pay(current, "150.00");

        String other = InvoiceApiFixtures.unique("CLIENT RESTITUIRE ");
        long refund = fx.issued(session, body(series, fx.client(other), today(), null, List.of(s1Line())));
        pay(refund, "360.00");
        stornoAll(refund);

        mvc.perform(get("/api/clients/balances").param("q", clientName.toLowerCase()).session(fx.sessionFor("CONTABIL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value(clientName))
                .andExpect(jsonPath("$[0].clientId").value(client))
                .andExpect(jsonPath("$[0].currency").value("RON"))
                .andExpect(jsonPath("$[0].invoiced").value(720.00))
                .andExpect(jsonPath("$[0].storno").value(-120.00))
                .andExpect(jsonPath("$[0].paid").value(150.00))
                .andExpect(jsonPath("$[0].balance").value(450.00))
                .andExpect(jsonPath("$[0].overdue").value(360.00));
        mvc.perform(get("/api/clients/balances").param("q", other.toLowerCase()).session(session))
                .andExpect(jsonPath("$[0].balance").value(-360.00))
                .andExpect(jsonPath("$[0].overdue").value(0.00));
        mvc.perform(get("/api/clients/balances").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", Matchers.hasItem(clientName)));
    }
}
