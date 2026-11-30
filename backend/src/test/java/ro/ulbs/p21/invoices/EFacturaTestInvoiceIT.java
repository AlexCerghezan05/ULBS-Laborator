package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Factură de test (nu reală, D-047): emisă prin API cu ce S1–S5 nu acoperă (discount procentual,
 * două cote, cantitate cu zecimale, U.M. din afara listei), XML-ul ei trece aceleași validări (D-057).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EFacturaTestInvoiceIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aTestInvoiceWithDiscountAndTwoVatRatesProducesAValidXml() throws Exception {
        InvoiceApiFixtures fx = new InvoiceApiFixtures(jdbc, mvc);
        MockHttpSession operator = fx.sessionFor("OPERATOR");
        long series = fx.series();
        String location = fx.issue(operator, body(series, fx.client("CLIENT TEST XML"), today(), null, List.of(
                        line("1", "360.00", "10", "S21"),
                        line("3", "55.50", "0", "S11"),
                        line("2.5", "100.00", "12.5", "S21").replace("\"unit\":\"1\"", "\"unit\":\"ora\""))))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

        byte[] xml = EFacturaSamplesIT.xml(mvc, operator, id);
        EFacturaValidator.Result result = EFacturaValidator.validate(xml);

        assertThat(result.fatal()).as(result.report("Factură de test")).isEmpty();
        assertThat(new String(xml)).contains("unitCode=\"C62\"").contains("<cbc:ID>S</cbc:ID>");
    }
}
