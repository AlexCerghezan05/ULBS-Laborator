package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cu commit real: două storno-uri sau două încasări simultane pe aceeași factură nu trec
 * împreună de plafon (D-058, D-059). Lock-ul pe factura originală le pune una după alta.
 * Încasările sunt prin transfer, ca să nu consume numere din seria de chitanțe.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StornoPaymentConcurrencyIT {

    private static final int THREADS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate tx;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private long invoice;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        invoice = fx.issued(session, body(series, fx.client(InvoiceApiFixtures.unique("CLIENT CONC ")), today(), null,
                List.of(line("3", "120.00", "0", "S21"))));
    }

    @AfterEach
    void tearDown() {
        InvoiceApiFixtures.dropSeriesWithPayments(tx, jdbc, series);
    }

    private List<Integer> concurrently(Callable<Integer> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return call.call();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return statuses;
    }

    @Test
    void simultaneousStornosNeverExceedTheRemainingQuantity() throws Exception {
        long lineId = fx.lineIds(invoice).get(0);
        String storno = stornoBody(today(), new long[][] {{lineId, 2}});
        List<Integer> statuses = concurrently(() -> fx.storno(session, invoice, storno).andReturn().getResponse().getStatus());

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 422).hasSize(THREADS - 1);
        assertThat(jdbc.queryForObject("select sum(quantity)::int from invoice_line where original_line_id = ?", Integer.class, lineId))
                .isEqualTo(-2);
    }

    @Test
    void simultaneousPaymentsNeverExceedTheTotal() throws Exception {
        String payment = paymentBody(today(), "200.00", "TRANSFER");
        List<Integer> statuses = concurrently(() -> fx.pay(session, invoice, payment).andReturn().getResponse().getStatus());

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 422).hasSize(THREADS - 1);
        assertThat(jdbc.queryForObject("select sum(amount)::text from payment where invoice_id = ?", String.class, invoice))
                .isEqualTo("200.00");
    }
}
