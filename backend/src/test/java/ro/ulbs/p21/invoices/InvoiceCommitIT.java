package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Emiteri cu commit real, ca în producție (fără @Transactional): emiterile simultane prin API nu
 * dublează și nu sar numere (D-048, PATTERN-003), factura emisă nu se mai modifică prin API
 * (CONTEXT.md „Factură emisă”), iar data emiterii nu coboară sub ultima factură din serie (D-056).
 * Testul își creează seria și o șterge la final.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InvoiceCommitIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate tx;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private long client;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        client = fx.client("Client test commit");
    }

    @AfterEach
    void tearDown() {
        InvoiceApiFixtures.dropSeries(tx, jdbc, series);
        jdbc.update("delete from client where id = ?", client);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 10})
    void simultaneousIssuesThroughTheApiGetConsecutiveNumbers(int requests) throws Exception {
        String request = body(series, client, today(), null, List.of(s1Line()));
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return fx.issue(session, request).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> r : results) {
                assertThat(r.get(60, TimeUnit.SECONDS)).isEqualTo(201);
            }
        } finally {
            pool.shutdownNow();
        }

        List<Integer> numbers = jdbc.queryForList("select number from invoice where series_id = ? order by number",
                Integer.class, series);
        assertThat(numbers).as("fără dubluri și fără goluri")
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, requests).boxed().toList());
        assertThat(fx.counter(series)).isEqualTo(requests);
    }

    @Test
    void anIssuedInvoiceCannotBeChangedThroughTheApi() throws Exception {
        String location = fx.issue(session, body(series, client, today(), null, List.of(s1Line())))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
        Map<String, Object> before = jdbc.queryForMap("select * from invoice where id = ?", id);
        List<Map<String, Object>> linesBefore = jdbc.queryForList("select * from invoice_line where invoice_id = ?", id);
        String change = "{\"lines\":[{\"name\":\"Alt text\",\"unit\":\"1\",\"quantity\":\"2\",\"grossUnitPrice\":\"1\","
                + "\"discountPercent\":\"0\",\"vatRateCode\":\"S21\"}]}";

        mvc.perform(put("/api/invoices/" + id).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(patch("/api/invoices/" + id).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete("/api/invoices/" + id).session(session).with(csrf()))
                .andExpect(status().isMethodNotAllowed());

        assertThat(jdbc.queryForMap("select * from invoice where id = ?", id)).isEqualTo(before);
        assertThat(jdbc.queryForList("select * from invoice_line where invoice_id = ?", id)).isEqualTo(linesBefore);
    }

    @Test
    void anIssueDateBeforeTheLastInvoiceOfTheSeriesIsRefusedWithoutLosingTheNumber() throws Exception {
        LocalDate day = today();
        assumeTrue(day.getDayOfYear() > 1, "pe 1 ianuarie nu există o zi anterioară în același an");
        fx.issue(session, body(series, client, day, null, List.of(s1Line()))).andExpect(status().isCreated());

        fx.issue(session, body(series, client, day.withDayOfYear(1), null, List.of(s1Line())))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"ISSUE_DATE_BEFORE_LAST\"}", true));
        assertThat(fx.counter(series)).as("numărul refuzat nu se pierde").isEqualTo(1);

        fx.issue(session, body(series, client, day, null, List.of(s1Line()))).andExpect(status().isCreated());
        assertThat(jdbc.queryForList("select number from invoice where series_id = ? order by number", Integer.class, series))
                .containsExactly(1, 2);
    }
}
