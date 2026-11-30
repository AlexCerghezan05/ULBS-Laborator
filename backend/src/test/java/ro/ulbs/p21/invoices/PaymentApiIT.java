package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.createdId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.util.List;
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
 * Încasările prin API (C-002): parțiale și multiple, numerar sau transfer, în moneda facturii
 * (D-028); la numerar chitanța din seria de chitanțe (D-033, Q-012); cel mult restul de plată (D-058).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentApiIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private String clientName;
    private long invoice;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        clientName = InvoiceApiFixtures.unique("CLIENT PLATI ");
        invoice = fx.issued(session, body(series, fx.client(clientName), today(), null, List.of(s1Line())));
    }

    private String receiptSeries() {
        return jdbc.queryForObject("select name from series where doc_type = 'CHITANTA' order by name, id limit 1", String.class);
    }

    @Test
    void aCashPaymentGetsTheNextReceiptNumber() throws Exception {
        int year = today().getYear();
        int last = jdbc.queryForObject("""
                select coalesce(max(c.last_number), 0) from series_counter c join series s on s.id = c.series_id
                where s.id = (select id from series where doc_type = 'CHITANTA' order by name, id limit 1) and c.year = ?""",
                Integer.class, year);

        long payment = createdId(fx.pay(session, invoice, paymentBody(today(), "100.00", "NUMERAR"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptNumber").value(receiptSeries() + " " + String.format("%04d", last + 1))));

        assertThat(jdbc.queryForObject("select amount::text from payment where id = ?", String.class, payment)).isEqualTo("100.00");
        assertThat(jdbc.queryForObject("select issue_date from receipt where payment_id = ?", java.sql.Date.class, payment).toLocalDate())
                .isEqualTo(today());
    }

    @Test
    void aTransferHasNoReceipt() throws Exception {
        long payment = createdId(fx.pay(session, invoice, paymentBody(today(), "100.00", "TRANSFER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptNumber").doesNotExist()));
        assertThat(jdbc.queryForObject("select count(*) from receipt where payment_id = ?", Integer.class, payment)).isZero();
    }

    @Test
    void severalPartialPaymentsUpToTheTotalAreAcceptedThenTheRestIsRejected() throws Exception {
        fx.pay(session, invoice, paymentBody(today(), "100.00", "NUMERAR")).andExpect(status().isCreated());
        fx.pay(session, invoice, paymentBody(today(), "160.00", "TRANSFER")).andExpect(status().isCreated());
        fx.pay(session, invoice, paymentBody(today(), "100.01", "TRANSFER"))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"PAYMENT_EXCEEDS_BALANCE\"}", true));
        fx.pay(session, invoice, paymentBody(today(), "100.00", "NUMERAR")).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select count(*) from payment where invoice_id = ?", Integer.class, invoice)).isEqualTo(3);
    }

    @Test
    void aStornoLowersWhatCanBePaid() throws Exception {
        long lineId = fx.lineIds(invoice).get(0);
        long other = fx.issued(session, body(series, fx.client(clientName), today(), null, List.of(line("3", "120.00", "0", "S21"))));
        fx.storno(session, other, stornoBody(today(), new long[][] {{fx.lineIds(other).get(0), 1}})).andExpect(status().isCreated());
        fx.pay(session, other, paymentBody(today(), "240.01", "TRANSFER"))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"PAYMENT_EXCEEDS_BALANCE\"}", true));
        fx.pay(session, other, paymentBody(today(), "240.00", "TRANSFER")).andExpect(status().isCreated());
        assertThat(lineId).isPositive();
    }

    @Test
    void invalidPaymentsNameTheField() throws Exception {
        Object[][] cases = {
                {paymentBody(today().plusDays(1), "1.00", "NUMERAR"), "paidOn"},
                {paymentBody(today().minusDays(1), "1.00", "NUMERAR"), "paidOn"},
                {"{\"amount\":\"1.00\",\"method\":\"NUMERAR\"}", "paidOn"},
                {paymentBody(today(), "0.00", "NUMERAR"), "amount"},
                {paymentBody(today(), "1.005", "NUMERAR"), "amount"},
                {paymentBody(today(), "-1.00", "NUMERAR"), "amount"},
                {paymentBody(today(), "1.00", "CARD"), "method"},
        };
        for (Object[] c : cases) {
            fx.pay(session, invoice, (String) c[0])
                    .andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
        assertThat(jdbc.queryForObject("select count(*) from payment where invoice_id = ?", Integer.class, invoice)).isZero();
    }

    @Test
    void aStornoIsNotPayableAndAnUnknownInvoiceIs404() throws Exception {
        long storno = createdId(fx.storno(session, invoice, stornoBody(today(), new long[][] {{fx.lineIds(invoice).get(0), 1}})));
        fx.pay(session, storno, paymentBody(today(), "1.00", "TRANSFER"))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"NOT_PAYABLE\"}", true));
        fx.pay(session, 999999999L, paymentBody(today(), "1.00", "TRANSFER")).andExpect(status().isNotFound());
    }

    @Test
    void theContabilReadsButCannotPay() throws Exception {
        fx.pay(session, invoice, paymentBody(today(), "60.00", "NUMERAR")).andExpect(status().isCreated());
        fx.pay(session, invoice, paymentBody(today(), "50.00", "TRANSFER")).andExpect(status().isCreated());
        MockHttpSession contabil = fx.sessionFor("CONTABIL");
        fx.pay(contabil, invoice, paymentBody(today(), "1.00", "TRANSFER")).andExpect(status().isForbidden());

        mvc.perform(get("/api/payments").param("q", clientName.toLowerCase()).param("from", today().toString())
                        .param("to", today().toString()).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].method").value("TRANSFER"))
                .andExpect(jsonPath("$[0].amount").value(50.00))
                .andExpect(jsonPath("$[0].receiptNumber").doesNotExist())
                .andExpect(jsonPath("$[0].invoiceId").value(invoice))
                .andExpect(jsonPath("$[0].invoiceNumber").value(fx.seriesName(series) + "0001"))
                .andExpect(jsonPath("$[0].clientName").value(clientName))
                .andExpect(jsonPath("$[0].paidOn").value(today().toString()))
                .andExpect(jsonPath("$[1].method").value("NUMERAR"))
                .andExpect(jsonPath("$[1].receiptNumber").isString());
        mvc.perform(get("/api/payments").param("q", clientName.toLowerCase()).param("from", today().plusDays(1).toString())
                        .session(contabil))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
