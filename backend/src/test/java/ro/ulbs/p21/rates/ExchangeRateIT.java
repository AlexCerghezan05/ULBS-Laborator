package ro.ulbs.p21.rates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alegerea cursului pentru o factură (D-008, D-061) și rutele cursurilor (C-002): citire pentru
 * toate rolurile, importul manual doar pentru Admin. Sursa BNR e falsă: fără rețea.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExchangeRateIT {

    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ExchangeRateService rates;

    @MockitoBean
    private BnrSource source;

    @BeforeEach
    void noRates() {
        jdbc.update("delete from bnr_rate");
        jdbc.update("delete from bnr_import");
    }

    private void rate(String date, String currency, String value) {
        jdbc.update("insert into bnr_rate (rate_date, currency, rate) values (?::date, ?, ?::numeric)", date, currency, value);
    }

    private MockHttpSession session(String role) throws Exception {
        String username = "t-rates-" + role.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("insert into app_user (username, full_name, password_hash, role, active) values (?, ?, ?, ?, true)",
                username, "Test " + role, HASH, role);
        return (MockHttpSession) mvc.perform(post("/api/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void anInvoiceOnAHolidayUsesTheRateOfThePreviousBankDayWithoutFallback() {
        rate("2026-11-26", "EUR", "5.3431");
        rate("2026-11-27", "EUR", "5.3434");

        ExchangeRateService.Choice c = rates.choose("EUR", LocalDate.of(2026, 11, 30)).orElseThrow();
        assertThat(c.rate()).isEqualByComparingTo("5.3434");
        assertThat(c.rateDate()).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(c.expectedDate()).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(c.fallback()).isFalse();
        assertThat(rates.choose("EUR", LocalDate.of(2026, 12, 2)).orElseThrow().fallback()).isFalse();
    }

    @Test
    void neverTheRateOfTheIssueDayItself() {
        rate("2026-11-26", "USD", "4.8682");
        rate("2026-11-27", "USD", "4.8743");

        ExchangeRateService.Choice c = rates.choose("USD", LocalDate.of(2026, 11, 27)).orElseThrow();
        assertThat(c.rateDate()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(c.fallback()).isFalse();
    }

    @Test
    void whenThePreviousBankDayIsMissingTheOlderRateIsAFallback() {
        rate("2026-11-25", "EUR", "5.3428");

        ExchangeRateService.Choice c = rates.choose("EUR", LocalDate.of(2026, 11, 27)).orElseThrow();
        assertThat(c.rateDate()).isEqualTo(LocalDate.of(2026, 11, 25));
        assertThat(c.expectedDate()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(c.fallback()).isTrue();
    }

    @Test
    void noRateAtAll() {
        rate("2026-11-27", "EUR", "5.3434");
        assertThat(rates.choose("USD", LocalDate.of(2026, 11, 30))).isEmpty();
        assertThat(rates.choose("EUR", LocalDate.of(2026, 11, 27))).isEmpty();
    }

    @Test
    void everyRoleReadsTheRatesNewestFirstWithTheLastImport() throws Exception {
        rate("2026-11-26", "EUR", "5.3431");
        rate("2026-11-26", "USD", "4.8682");
        rate("2026-11-27", "EUR", "5.3434");
        rate("2026-11-27", "USD", "4.8743");
        jdbc.update("insert into bnr_import (trigger, status, imported, latest_date) values ('AUTO', 'OK', 0, '2026-11-27')");

        for (String role : new String[] {"ADMIN", "OPERATOR", "CONTABIL"}) {
            mvc.perform(get("/api/exchange-rates").session(session(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rates[0].date").value("2026-11-27"))
                    .andExpect(jsonPath("$.rates[0].EUR").value(5.3434))
                    .andExpect(jsonPath("$.rates[0].USD").value(4.8743))
                    .andExpect(jsonPath("$.rates[1].date").value("2026-11-26"))
                    .andExpect(jsonPath("$.lastImport.trigger").value("AUTO"))
                    .andExpect(jsonPath("$.lastImport.status").value("OK"))
                    .andExpect(jsonPath("$.lastImport.imported").value(0))
                    .andExpect(jsonPath("$.lastImport.latestDate").value("2026-11-27"));
        }
    }

    @Test
    void daysOutsideTheRangeIsAValidationError() throws Exception {
        mvc.perform(get("/api/exchange-rates?days=0").session(session("CONTABIL")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("days"));
        mvc.perform(get("/api/exchange-rates?days=367").session(session("CONTABIL")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("days"));
    }

    @Test
    void onlyTheAdminStartsTheImport() throws Exception {
        when(source.fetch()).thenAnswer(i -> BnrXmlTest.saved());

        for (String role : new String[] {"OPERATOR", "CONTABIL"}) {
            mvc.perform(post("/api/exchange-rates/import").session(session(role)).with(csrf()))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("FORBIDDEN"));
        }
        mvc.perform(post("/api/exchange-rates/import").session(session("ADMIN")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("CSRF"));
        mvc.perform(post("/api/exchange-rates/import").session(session("ADMIN")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(20))
                .andExpect(jsonPath("$.latestDate").value("2026-11-27"));
        mvc.perform(get("/api/exchange-rates").session(session("ADMIN")))
                .andExpect(jsonPath("$.lastImport.trigger").value("MANUAL"))
                .andExpect(jsonPath("$.lastImport.imported").value(20));
    }

    @Test
    void aFailedManualImportIs502() throws Exception {
        when(source.fetch()).thenThrow(new IOException("down"));

        mvc.perform(post("/api/exchange-rates/import").session(session("ADMIN")).with(csrf()))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.error").value("BNR_UNAVAILABLE"));
        mvc.perform(get("/api/exchange-rates").session(session("ADMIN")))
                .andExpect(jsonPath("$.lastImport.status").value("ERROR"))
                .andExpect(jsonPath("$.lastImport.message").value("BNR_UNAVAILABLE"));
    }
}
