package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.ART_319;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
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
 * Emiterea prin API (C-002): numărul din trigger (D-048), calculul GROSS și BR-CO-17 (D-052),
 * linia de reducere (D-049), copia datelor (D-027), termenul implicit (D-016), mențiunile (D-015),
 * data emiterii (D-056), emitentul (D-030) și rolurile (D-012). Testul rulează într-o tranzacție
 * cu rollback; MockMvc rulează pe același fir, deci emiterea intră în aceeași tranzacție.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoiceIssueIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private String operator;
    private MockHttpSession session;
    private long series;
    private long client;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.username("OPERATOR");
        session = fx.session(operator);
        series = fx.series();
        client = fx.client("CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA");
    }

    private long issuedId(String body) throws Exception {
        String location = fx.issue(session, body).andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    private void expectError(String body, int httpStatus, String json) throws Exception {
        fx.issue(session, body).andExpect(status().is(httpStatus)).andExpect(content().json(json, true));
    }

    @Test
    void issuesWithTheNextNumberFromTheCounterAndCopiesTheData() throws Exception {
        LocalDate day = today();
        fx.issue(session, body(series, client, day, null, List.of(s1Line())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value(fx.seriesName(series) + "0001"));

        Map<String, Object> inv = jdbc.queryForMap("select * from invoice where series_id = ?", series);
        assertThat(inv.get("number")).isEqualTo(1);
        assertThat(inv.get("doc_type")).isEqualTo("FACTURA");
        assertThat(inv.get("currency")).isEqualTo("RON");
        assertThat(inv.get("due_date").toString()).as("termen implicit = data emiterii (D-016)").isEqualTo(day.toString());
        assertThat((BigDecimal) inv.get("net_total")).isEqualByComparingTo("297.52");
        assertThat((BigDecimal) inv.get("vat_total")).isEqualByComparingTo("62.48");
        assertThat((BigDecimal) inv.get("total")).isEqualByComparingTo("360.00");
        assertThat((BigDecimal) inv.get("total_ron")).isEqualByComparingTo("360.00");
        assertThat(inv.get("issued_by")).isEqualTo(
                jdbc.queryForObject("select id from app_user where username = ?", Long.class, operator));

        Map<String, Object> c = jdbc.queryForMap("select * from client where id = ?", client);
        for (String col : List.of("client_type", "name", "cif", "reg_com", "cnp", "address", "city", "county_code")) {
            assertThat(inv.get(col.startsWith("client_") ? col : "client_" + col)).as(col).isEqualTo(c.get(col));
        }
        Map<String, Object> co = jdbc.queryForMap("select * from company where id = 1");
        for (String col : List.of("name", "cif", "reg_com", "address", "city", "county_code", "iban", "bank")) {
            assertThat(inv.get("supplier_" + col)).as(col).isEqualTo(co.get(col));
        }

        Map<String, Object> l = jdbc.queryForMap("select * from invoice_line where invoice_id = ?", inv.get("id"));
        assertThat(((Number) l.get("position")).intValue()).isEqualTo(1);
        assertThat(l.get("name")).isEqualTo("Inchiriere masina 7 zile");
        assertThat(l.get("unit")).isEqualTo("1");
        assertThat((BigDecimal) l.get("gross_unit_price")).isEqualByComparingTo("360.00");
        assertThat((BigDecimal) l.get("unit_price")).isEqualByComparingTo("297.52");
        assertThat((BigDecimal) l.get("net_amount")).isEqualByComparingTo("297.52");
        assertThat((BigDecimal) l.get("vat_amount")).isEqualByComparingTo("62.48");

        Map<String, Object> v = jdbc.queryForMap("select * from invoice_vat_summary where invoice_id = ?", inv.get("id"));
        assertThat(v.get("vat_rate_code")).isEqualTo("S21");
        assertThat((BigDecimal) v.get("taxable_amount")).isEqualByComparingTo("297.52");
        assertThat((BigDecimal) v.get("vat_amount")).isEqualByComparingTo("62.48");

        assertThat(jdbc.queryForList("select text from invoice_legal_note where invoice_id = ? order by position",
                String.class, inv.get("id"))).containsExactly(ART_319);
    }

    /** D-060 (Q-053): denumirea liniei are cel mult 100 de caractere (BR-RO-L100), la emitere și la previzualizare. */
    @Test
    void aLineNameLongerThan100CharactersIsRejected() throws Exception {
        String name100 = "N".repeat(100);
        String long101 = s1Line().replace("Inchiriere masina 7 zile", name100 + "X");
        expectError(body(series, client, today(), null, List.of(long101)), 422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].name\"}");
        fx.preview(session, body(series, client, today(), null, List.of(long101)))
                .andExpect(status().is(422)).andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"lines[0].name\"}", true));
        fx.issue(session, body(series, client, today(), null, List.of(s1Line().replace("Inchiriere masina 7 zile", name100))))
                .andExpect(status().isCreated());
    }

    @Test
    void consecutiveIssuesGetConsecutiveNumbers() throws Exception {
        fx.issue(session, body(series, client, today(), null, List.of(s1Line()))).andExpect(status().isCreated());
        fx.issue(session, body(series, client, today(), null, List.of(s1Line())))
                .andExpect(jsonPath("$.number").value(fx.seriesName(series) + "0002"));
    }

    @Test
    void aLaterEditOfTheClientDoesNotChangeTheInvoice() throws Exception {
        long id = issuedId(body(series, client, today(), null, List.of(s1Line())));
        jdbc.update("update client set name = 'ALT NUME', address = 'Alta adresa' where id = ?", client);

        mvc.perform(get("/api/invoices/" + id).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.client.name").value("CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA"))
                .andExpect(jsonPath("$.client.address").value("Str. Fictiva, Nr.2"));
    }

    @Test
    void theReductionLineOfS5IsIssued() throws Exception {
        long id = issuedId(body(series, client, today(), null,
                List.of(line("1", "14.50", "0", "S21"), line("-1", "1.70", "0", "S21"))));

        Map<String, Object> inv = jdbc.queryForMap("select * from invoice where id = ?", id);
        assertThat((BigDecimal) inv.get("net_total")).isEqualByComparingTo("10.58");
        assertThat((BigDecimal) inv.get("vat_total")).isEqualByComparingTo("2.22");
        assertThat((BigDecimal) inv.get("total")).isEqualByComparingTo("12.80");
        Map<String, Object> reduction = jdbc.queryForMap("select * from invoice_line where invoice_id = ? and position = 2", id);
        assertThat((BigDecimal) reduction.get("quantity")).isEqualByComparingTo("-1");
        assertThat((BigDecimal) reduction.get("gross_unit_price")).isEqualByComparingTo("1.70");
        assertThat((BigDecimal) reduction.get("unit_price")).isEqualByComparingTo("1.40");
        assertThat((BigDecimal) reduction.get("net_amount")).isEqualByComparingTo("-1.40");
        assertThat((BigDecimal) reduction.get("vat_amount")).isEqualByComparingTo("-0.30");
    }

    @Test
    void twoLinesOf170AreIssued() throws Exception {
        long id = issuedId(body(series, client, today(), null, Collections.nCopies(2, line("1", "1.70", "0", "S21"))));

        assertThat(jdbc.queryForObject("select vat_total from invoice where id = ?", BigDecimal.class, id))
                .isEqualByComparingTo("0.60");
    }

    @Test
    void twoHundredLinesOf170AreRefusedByBrCo17WithoutConsumingANumber() throws Exception {
        expectError(body(series, client, today(), null, Collections.nCopies(200, line("1", "1.70", "0", "S21"))),
                422, "{\"error\":\"VAT_ROUNDING_TOLERANCE\",\"vatRateCode\":\"S21\"}");

        assertThat(fx.counter(series)).as("contorul nu avansează").isZero();
        assertThat(jdbc.queryForObject("select count(*) from invoice where series_id = ?", Integer.class, series)).isZero();
    }

    @Test
    void aReductionLineWithADiscountIsRefused() throws Exception {
        expectError(body(series, client, today(), null, List.of(s1Line(), line("-1", "1.70", "10", "S21"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[1].discountPercent\"}");
    }

    @Test
    void aNegativeTotalIsRefused() throws Exception {
        expectError(body(series, client, today(), null, List.of(line("1", "1.00", "0", "S21"), line("-1", "2.00", "0", "S21"))),
                422, "{\"error\":\"TOTAL_NEGATIVE\"}");
    }

    @Test
    void aDueDateBeforeTheIssueDateIsRefused() throws Exception {
        expectError(body(series, client, today(), today().minusDays(1), List.of(s1Line())),
                422, "{\"error\":\"VALIDATION\",\"field\":\"dueDate\"}");
    }

    @Test
    void anIssueDateInTheFutureIsRefused() throws Exception {
        expectError(body(series, client, today().plusDays(1), null, List.of(s1Line())),
                422, "{\"error\":\"ISSUE_DATE_IN_FUTURE\"}");
        assertThat(fx.counter(series)).isZero();
    }

    @Test
    void invalidInputsNameTheField() throws Exception {
        long external = jdbc.queryForObject(
                "insert into series (name, doc_type, numbering) values (?, 'FACTURA', 'EXTERN') returning id",
                Long.class, InvoiceApiFixtures.unique("B"));
        expectError(body(external, client, today(), null, List.of(s1Line())), 422, "{\"error\":\"VALIDATION\",\"field\":\"seriesId\"}");
        expectError(body(series, -1, today(), null, List.of(s1Line())), 422, "{\"error\":\"VALIDATION\",\"field\":\"clientId\"}");
        expectError(body(series, client, today(), null, List.of()), 422, "{\"error\":\"VALIDATION\",\"field\":\"lines\"}");
        expectError(body(series, client, today(), null, List.of(line("0", "360.00", "0", "S21"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].quantity\"}");
        expectError(body(series, client, today(), null, List.of(line("1", "360.00001", "0", "S21"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].grossUnitPrice\"}");
        expectError(body(series, client, today(), null, List.of(line("1", "-1", "0", "S21"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].grossUnitPrice\"}");
        expectError(body(series, client, today(), null, List.of(line("1", "360.00", "101", "S21"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].discountPercent\"}");
        expectError(body(series, client, today(), null, List.of(line("1", "360.00", "0", "S19"))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].vatRateCode\"}");
        expectError(body(series, client, today(), null, List.of(line("1", "360.00", "0", "S21").replace("\"unit\":\"1\"", "\"unit\":\" \""))),
                422, "{\"error\":\"VALIDATION\",\"field\":\"lines[0].unit\"}");
        assertThat(fx.counter(series)).isZero();
    }

    @Test
    void theExemptRateIsRefusedUntilQ034() throws Exception {
        expectError(body(series, client, today(), null, List.of(line("1", "100.00", "0", "E"))),
                422, "{\"error\":\"VAT_EXEMPT_UNSUPPORTED\"}");
    }

    @Test
    void reverseChargeAndVatOnCollectionAddTheirLegalNotes() throws Exception {
        jdbc.update("update company set vat_on_collection = true where id = 1");
        long id = issuedId(body(series, client, today(), null, List.of(s1Line(), line("1", "100.00", "0", "AE"))));

        assertThat(jdbc.queryForList("select text from invoice_legal_note where invoice_id = ? order by position",
                String.class, id)).containsExactly(ART_319, "TVA la încasare", "Taxare inversă.");
    }

    @Test
    void onlyTheGrossRoundingRuleIsSupported() throws Exception {
        jdbc.update("update company set rounding_rule = 'LINE' where id = 1");
        expectError(body(series, client, today(), null, List.of(s1Line())), 409, "{\"error\":\"ROUNDING_RULE_UNSUPPORTED\"}");
    }

    @Test
    void aSupplierThatIsNotAVatPayerIsRefused() throws Exception {
        jdbc.update("update company set vat_payer = false where id = 1");
        expectError(body(series, client, today(), null, List.of(s1Line())), 409, "{\"error\":\"COMPANY_NOT_VAT_PAYER\"}");
    }

    @Test
    void contabilCannotIssue() throws Exception {
        fx.issue(fx.sessionFor("CONTABIL"), body(series, client, today(), null, List.of(s1Line())))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"FORBIDDEN\"}", true));
    }

    @Test
    void adminCanIssue() throws Exception {
        fx.issue(fx.sessionFor("ADMIN"), body(series, client, today(), null, List.of(s1Line()))).andExpect(status().isCreated());
    }

    @Test
    void previewCalculatesWithoutIssuing() throws Exception {
        fx.preview(session, body(series, client, today(), null,
                        List.of(line("1", "14.50", "0", "S21"), line("-1", "1.70", "0", "S21"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[1].grossAmount").value(-1.70))
                .andExpect(jsonPath("$.lines[1].netAmount").value(-1.40))
                .andExpect(jsonPath("$.lines[1].vatAmount").value(-0.30))
                .andExpect(jsonPath("$.vat[0].vatRateCode").value("S21"))
                .andExpect(jsonPath("$.vat[0].taxableAmount").value(10.58))
                .andExpect(jsonPath("$.vat[0].vatAmount").value(2.22))
                .andExpect(jsonPath("$.netTotal").value(10.58))
                .andExpect(jsonPath("$.vatTotal").value(2.22))
                .andExpect(jsonPath("$.total").value(12.80))
                .andExpect(jsonPath("$.legalNotes[0]").value(ART_319));
        assertThat(fx.counter(series)).isZero();
    }

    @Test
    void previewReportsTheBrCo17Refusal() throws Exception {
        fx.preview(session, body(series, client, today(), null, Collections.nCopies(200, line("1", "1.70", "0", "S21"))))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"VAT_ROUNDING_TOLERANCE\",\"vatRateCode\":\"S21\"}", true));
    }

    @Test
    void theFormDataListsOnlyCounterInvoiceSeriesAndTheRates() throws Exception {
        mvc.perform(get("/api/invoice-form").session(fx.sessionFor("CONTABIL")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/invoice-form").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.series[?(@.name == 'Aa')]").exists())
                .andExpect(jsonPath("$.series[?(@.name == 'Bolt')]").doesNotExist())
                .andExpect(jsonPath("$.vatRates.length()").value(4))
                .andExpect(jsonPath("$.vatRates[?(@.code == 'S21')].percent").value(21.0))
                .andExpect(jsonPath("$.today").value(today().toString()))
                .andExpect(jsonPath("$.defaultUnit").value("buc"));
    }
}
