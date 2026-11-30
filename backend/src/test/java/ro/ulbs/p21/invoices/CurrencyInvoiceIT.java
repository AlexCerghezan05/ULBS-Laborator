package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
import ro.ulbs.p21.rates.BankCalendar;

/**
 * Facturi de test în EUR și USD (D-006, D-008): calculul GROSS în moneda facturii (D-052), cursul
 * din ziua bancară precedentă (D-061), echivalentul în RON și TVA-ul în RON în XML (D-062), cursul
 * de rezervă cu mențiune (D-015). Raportul de validare al facturii în EUR: target/validation/EUR-TEST.*.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CurrencyInvoiceIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;
    private long series;
    private long client;
    private final LocalDate expected = BankCalendar.previousBankDay(today());

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
        series = fx.series();
        client = fx.client("CLIENT TEST VALUTA");
        jdbc.update("delete from bnr_rate");
    }

    private void rate(LocalDate date, String currency, String value) {
        jdbc.update("insert into bnr_rate (rate_date, currency, rate) values (?, ?, ?::numeric)", date, currency, value);
    }

    /** 3 × 60.00 EUR cu TVA, 21%: 148.76 + 31.24 = 180.00 EUR (D-052). */
    private String eurBody(String currency) {
        return body(series, client, today(), null, List.of(line("3", "60.00", "0", "S21")))
                .replace("{\"seriesId\"", "{\"currency\":\"" + currency + "\",\"seriesId\"");
    }

    @Test
    void aEurInvoiceKeepsTheGrossRuleInEurAndStoresTheRonEquivalent() throws Exception {
        rate(expected, "EUR", "5.3434");
        rate(expected.minusDays(7), "EUR", "5.0000");

        long id = fx.issued(operator, eurBody("EUR"));

        Map<String, Object> row = jdbc.queryForMap("""
                select currency, exchange_rate, exchange_rate_date, fallback_rate, net_total, vat_total, total,
                       net_total_ron, vat_total_ron, total_ron from invoice where id = ?""", id);
        assertThat(row.get("currency")).isEqualTo("EUR");
        assertThat((BigDecimal) row.get("exchange_rate")).isEqualByComparingTo("5.3434");
        assertThat(row.get("exchange_rate_date").toString()).isEqualTo(expected.toString());
        assertThat(row.get("fallback_rate")).isEqualTo(false);
        assertThat((BigDecimal) row.get("net_total")).isEqualByComparingTo("148.76");
        assertThat((BigDecimal) row.get("vat_total")).isEqualByComparingTo("31.24");
        assertThat((BigDecimal) row.get("total")).isEqualByComparingTo("180.00");
        // D-062: 148.76 × 5.3434 = 794.884… → 794.88; 31.24 × 5.3434 = 166.927… → 166.93.
        assertThat((BigDecimal) row.get("net_total_ron")).isEqualByComparingTo("794.88");
        assertThat((BigDecimal) row.get("vat_total_ron")).isEqualByComparingTo("166.93");
        assertThat((BigDecimal) row.get("total_ron")).isEqualByComparingTo("961.81");

        mvc.perform(get("/api/invoices/" + id).session(operator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.exchangeRate.currency").value("EUR"))
                .andExpect(jsonPath("$.exchangeRate.rate").value(5.3434))
                .andExpect(jsonPath("$.exchangeRate.rateDate").value(expected.toString()))
                .andExpect(jsonPath("$.exchangeRate.fallback").value(false))
                .andExpect(jsonPath("$.netTotalRon").value(794.88))
                .andExpect(jsonPath("$.vatTotalRon").value(166.93))
                .andExpect(jsonPath("$.totalRon").value(961.81))
                .andExpect(jsonPath("$.legalNotes.length()").value(1))
                .andExpect(jsonPath("$.stornoAllowed").value(false));
    }

    @Test
    void thePreviewShowsTheRateAndTheRonEquivalent() throws Exception {
        rate(expected, "EUR", "5.3434");

        fx.preview(operator, eurBody("EUR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(180.00))
                .andExpect(jsonPath("$.exchangeRate.rate").value(5.3434))
                .andExpect(jsonPath("$.exchangeRate.rateDate").value(expected.toString()))
                .andExpect(jsonPath("$.exchangeRate.expectedDate").value(expected.toString()))
                .andExpect(jsonPath("$.exchangeRate.fallback").value(false))
                .andExpect(jsonPath("$.totalRon").value(961.81));
        fx.preview(operator, body(series, client, today(), null, List.of(line("3", "60.00", "0", "S21"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exchangeRate").doesNotExist())
                .andExpect(jsonPath("$.totalRon").value(180.00));
    }

    @Test
    void anOlderRateIsAFallbackWithTheLegalNote() throws Exception {
        LocalDate older = BankCalendar.previousBankDay(expected);
        rate(older, "USD", "4.8682");

        long id = fx.issued(operator, eurBody("USD"));

        String note = "Curs de rezervă: cursul BNR din " + older.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) + ".";
        mvc.perform(get("/api/invoices/" + id).session(operator))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.exchangeRate.fallback").value(true))
                .andExpect(jsonPath("$.exchangeRate.rateDate").value(older.toString()))
                .andExpect(jsonPath("$.legalNotes[1]").value(note));
        assertThat(jdbc.queryForObject("select fallback_rate from invoice where id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    void withoutAnyRateTheInvoiceIsNotIssued() throws Exception {
        fx.issue(operator, eurBody("EUR"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("EXCHANGE_RATE_MISSING"));
        fx.preview(operator, eurBody("EUR"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("EXCHANGE_RATE_MISSING"));
        assertThat(fx.counter(series)).isZero();
    }

    @Test
    void anUnknownCurrencyIsAValidationError() throws Exception {
        fx.issue(operator, eurBody("GBP"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("currency"));
    }

    @Test
    void aRonInvoiceStaysWithoutRate() throws Exception {
        long id = fx.issued(operator, eurBody("RON"));
        mvc.perform(get("/api/invoices/" + id).session(operator))
                .andExpect(jsonPath("$.exchangeRate").doesNotExist())
                .andExpect(jsonPath("$.totalRon").value(180.00));
    }

    @Test
    void theEurXmlHasTheVatInRonAndIsValid() throws Exception {
        rate(expected, "EUR", "5.3434");
        long id = fx.issued(operator, eurBody("EUR"));

        byte[] xml = EFacturaSamplesIT.xml(mvc, operator, id);
        EFacturaValidator.Result result = EFacturaValidator.validate(xml);
        Path dir = Path.of("target", "validation");
        Files.createDirectories(dir);
        Files.write(dir.resolve("EUR-TEST.xml"), xml);
        Files.writeString(dir.resolve("EUR-TEST.txt"),
                result.report("Factură de test în EUR (curs BNR 5.3434, TVA în RON) · XML generat de aplicație"), StandardCharsets.UTF_8);

        assertThat(result.fatal()).as(result.report("Factură în EUR")).isEmpty();
        String s = new String(xml, StandardCharsets.UTF_8).replaceAll(">\\s+<", "><");
        assertThat(s).contains("<cbc:DocumentCurrencyCode>EUR</cbc:DocumentCurrencyCode><cbc:TaxCurrencyCode>RON</cbc:TaxCurrencyCode>")
                .contains("<cac:TaxTotal><cbc:TaxAmount currencyID=\"EUR\">31.24</cbc:TaxAmount>")
                .contains("<cac:TaxTotal><cbc:TaxAmount currencyID=\"RON\">166.93</cbc:TaxAmount></cac:TaxTotal>")
                .contains("<cbc:PayableAmount currencyID=\"EUR\">180.00</cbc:PayableAmount>");
    }
}
