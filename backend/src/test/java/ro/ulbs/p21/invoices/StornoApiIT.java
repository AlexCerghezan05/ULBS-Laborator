package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.ART_319;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.createdId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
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
 * Storno-ul prin API (D-059, C-002): total sau parțial pe linii și cantități, în seria facturii,
 * legat de originală, cu cantități negative; nu trece de ce a rămas nestornat; o linie stornată
 * pe tot restul ia exact restul sumei; fără storno în seria EXTERN (D-048).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StornoApiIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession session;
    private long series;
    private long client;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        session = fx.sessionFor("OPERATOR");
        series = fx.series();
        client = fx.client("CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA");
    }

    private long invoice(String... lines) throws Exception {
        return fx.issued(session, body(series, client, today(), null, List.of(lines)));
    }

    private static String reduction(String grossUnitPrice) {
        return line("-1", grossUnitPrice, "0", "S21").replace("Inchiriere masina 7 zile", "Reducere");
    }

    @Test
    void aTotalStornoTakesTheNextNumberAndReversesTheInvoice() throws Exception {
        long original = invoice(s1Line());
        long lineId = fx.lineIds(original).get(0);

        long storno = createdId(fx.storno(session, original, stornoBody(today(), new long[][] {{lineId, 1}}))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value(fx.seriesName(series) + "0002")));

        Map<String, Object> s = jdbc.queryForMap("select * from invoice where id = ?", storno);
        assertThat(s.get("doc_type")).isEqualTo("STORNO");
        assertThat(s.get("original_invoice_id")).isEqualTo(original);
        assertThat(s.get("series_id")).isEqualTo(series);
        assertThat(s.get("client_name")).isEqualTo("CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA");
        assertThat(s.get("due_date")).isEqualTo(s.get("issue_date"));
        assertThat(((BigDecimal) s.get("net_total"))).isEqualByComparingTo("-297.52");
        assertThat(((BigDecimal) s.get("vat_total"))).isEqualByComparingTo("-62.48");
        assertThat(((BigDecimal) s.get("total"))).isEqualByComparingTo("-360.00");

        Map<String, Object> l = jdbc.queryForMap("select * from invoice_line where invoice_id = ?", storno);
        assertThat(((BigDecimal) l.get("quantity"))).isEqualByComparingTo("-1");
        assertThat(l.get("original_line_id")).isEqualTo(lineId);
        assertThat(((BigDecimal) l.get("gross_unit_price"))).isEqualByComparingTo("360.00");
        assertThat(((BigDecimal) l.get("net_amount"))).isEqualByComparingTo("-297.52");
        assertThat(((BigDecimal) l.get("vat_amount"))).isEqualByComparingTo("-62.48");
        assertThat(jdbc.queryForList("select text from invoice_legal_note where invoice_id = ?", String.class, storno))
                .containsExactly(ART_319);
        assertThat(jdbc.queryForObject("select vat_amount from invoice_vat_summary where invoice_id = ?", BigDecimal.class, storno))
                .isEqualByComparingTo("-62.48");
    }

    @Test
    void partialStornosOnChosenLinesAndQuantitiesEndExactlyAtZero() throws Exception {
        // 3 × 10.00 = 30.00 → 24.79 + 5.21; o treime ar fi 8.26 + 1.74, deci 3 × treimea ≠ totalul
        long original = invoice(line("3", "10.00", "0", "S21"), line("1", "360.00", "0", "S21"));
        List<Long> lines = fx.lineIds(original);

        for (int i = 0; i < 3; i++) {
            fx.storno(session, original, stornoBody(today(), new long[][] {{lines.get(0), 1}, {lines.get(1), 0}}))
                    .andExpect(status().isCreated());
        }
        Map<String, Object> sums = jdbc.queryForMap("""
                select sum(net_amount) as net, sum(vat_amount) as vat, sum(quantity) as qty
                from invoice_line where original_line_id = ?""", lines.get(0));
        assertThat((BigDecimal) sums.get("net")).isEqualByComparingTo("-24.79");
        assertThat((BigDecimal) sums.get("vat")).isEqualByComparingTo("-5.21");
        assertThat((BigDecimal) sums.get("qty")).isEqualByComparingTo("-3");
        assertThat(jdbc.queryForObject("select count(*) from invoice_line where original_line_id = ?", Integer.class, lines.get(1)))
                .isZero();

        mvc.perform(get("/api/invoices/" + original + "/storno-form").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].remaining").value(0))
                .andExpect(jsonPath("$.lines[0].stornoed").value(-3))
                .andExpect(jsonPath("$.lines[1].remaining").value(1))
                .andExpect(jsonPath("$.lines[1].remainingNet").value(297.52))
                .andExpect(jsonPath("$.lines[1].remainingVat").value(62.48))
                .andExpect(jsonPath("$.lines[1].vatPercent").value(21.00))
                .andExpect(jsonPath("$.lines[0].remainingNet").value(0.00))
                .andExpect(jsonPath("$.stornos.length()").value(3));
    }

    @Test
    void aQuantityOverTheRemainingIsRejectedWithoutUsingANumber() throws Exception {
        long original = invoice(line("3", "120.00", "0", "S21"));
        long lineId = fx.lineIds(original).get(0);
        fx.storno(session, original, stornoBody(today(), new long[][] {{lineId, 2}})).andExpect(status().isCreated());
        int counter = fx.counter(series);

        fx.storno(session, original, stornoBody(today(), new long[][] {{lineId, 2}}))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"STORNO_EXCEEDS_REMAINING\",\"field\":\"lines[0].quantity\"}", true));
        assertThat(fx.counter(series)).isEqualTo(counter);
    }

    @Test
    void aStornoOverTheInvoiceTotalIsRejected() throws Exception {
        // 3 × 120.00 − 20.00 = 340.00: stornarea celor 3 zile fără reducere ar fi −360.00
        long original = invoice(line("3", "120.00", "0", "S21"), reduction("20.00"));
        List<Long> lines = fx.lineIds(original);
        fx.storno(session, original, stornoBody(today(), new long[][] {{lines.get(0), 3}}))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"STORNO_EXCEEDS_REMAINING\"}", true));
        fx.storno(session, original, stornoBody(today(), new long[][] {{lines.get(0), 3}, {lines.get(1), 1}}))
                .andExpect(status().isCreated());
    }

    @Test
    void aStornoOfOnlyTheReductionHasAPositiveTotalAndIsRejected() throws Exception {
        long original = invoice(line("3", "120.00", "0", "S21"), reduction("20.00"));
        long reductionLine = fx.lineIds(original).get(1);
        fx.storno(session, original, stornoBody(today(), new long[][] {{reductionLine, 1}}))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"STORNO_TOTAL_POSITIVE\"}", true));
    }

    @Test
    void theReductionLineIsReversedWithAPositiveQuantity() throws Exception {
        long original = invoice(line("3", "120.00", "0", "S21"), reduction("20.00"));
        List<Long> lines = fx.lineIds(original);
        long storno = createdId(fx.storno(session, original, stornoBody(today(), new long[][] {{lines.get(0), 3}, {lines.get(1), 1}}))
                .andExpect(status().isCreated()));
        assertThat(jdbc.queryForList("select quantity::int from invoice_line where invoice_id = ? order by position", Integer.class, storno))
                .containsExactly(-3, 1);
        assertThat(jdbc.queryForObject("select total from invoice where id = ?", BigDecimal.class, storno)).isEqualByComparingTo("-340.00");
    }

    @Test
    void invalidStornoRequestsNameTheField() throws Exception {
        long original = invoice(s1Line());
        long lineId = fx.lineIds(original).get(0);
        fx.storno(session, original, stornoBody(today(), new long[][] {{lineId, 0}}))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"lines\"}", true));
        fx.storno(session, original, stornoBody(today(), new long[][] {{lineId + 100000, 1}}))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"lines[0].lineId\"}", true));
        fx.storno(session, original, "{\"issueDate\":\"" + today() + "\",\"lines\":[{\"lineId\":" + lineId + ",\"quantity\":\"-1\"}]}")
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"lines[0].quantity\"}", true));
        fx.storno(session, original, stornoBody(today().plusDays(1), new long[][] {{lineId, 1}}))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"ISSUE_DATE_IN_FUTURE\"}", true));
    }

    @Test
    void theExternalSeriesAndStornosCannotBeStornoed() throws Exception {
        long bolt = jdbc.queryForObject("""
                select i.id from invoice i join series s on s.id = i.series_id
                where s.name = 'Bolt' and i.number = 88772""", Long.class);
        fx.storno(session, bolt, stornoBody(today(), new long[][] {{fx.lineIds(bolt).get(0), 1}}))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"STORNO_NOT_ALLOWED\"}", true));
        mvc.perform(get("/api/invoices/" + bolt + "/storno-form").session(session))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"STORNO_NOT_ALLOWED\"}", true));

        long original = invoice(s1Line());
        long storno = createdId(fx.storno(session, original, stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}})));
        fx.storno(session, storno, stornoBody(today(), new long[][] {{fx.lineIds(storno).get(0), 1}}))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"STORNO_NOT_ALLOWED\"}", true));
        fx.storno(session, 999999999L, stornoBody(today(), new long[][] {{1, 1}}))
                .andExpect(status().isNotFound());
    }

    @Test
    void theContabilCannotStorno() throws Exception {
        long original = invoice(s1Line());
        MockHttpSession contabil = fx.sessionFor("CONTABIL");
        fx.storno(contabil, original, stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}}))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/invoices/" + original + "/storno-form").session(contabil)).andExpect(status().isForbidden());
    }
}
