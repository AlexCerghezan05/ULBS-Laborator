package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Twist-ul (D-047, D-057): XML-ul e-Factura al fiecărei facturi reale S1–S5, descărcat prin API,
 * trece de schema UBL 2.1, de CIUS-RO 1.0.9 și de EN 16931 1.3.17 fără nicio eroare fatală.
 * Rapoartele se scriu în {@code target/validation/S1.txt … S5.txt} (copiate în docs/validation/).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EFacturaSamplesIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private MockHttpSession contabil;

    @BeforeEach
    void setUp() throws Exception {
        contabil = new InvoiceApiFixtures(jdbc, mvc).sessionFor("CONTABIL");
    }

    static long sampleId(JdbcTemplate jdbc, String series, int number) {
        return jdbc.queryForObject("""
                select i.id from invoice i join series s on s.id = i.series_id
                where s.name = ? and s.doc_type = 'FACTURA' and i.number = ?""", Long.class, series, number);
    }

    static byte[] xml(MockMvc mvc, MockHttpSession session, long id) throws Exception {
        return mvc.perform(get("/api/invoices/" + id + "/xml").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    @ParameterizedTest(name = "{0} ({1}{2})")
    @CsvSource({"S1, Aa, 60", "S2, Aa, 56", "S3, Aa, 67", "S4, Aa, 68", "S5, Bolt, 88772"})
    void everyRealInvoiceProducesAValidXml(String sample, String series, int number) throws Exception {
        byte[] xml = xml(mvc, contabil, sampleId(jdbc, series, number));
        EFacturaValidator.Result result = EFacturaValidator.validate(xml);

        Path dir = Path.of("target", "validation");
        Files.createDirectories(dir);
        Files.write(dir.resolve(sample + ".xml"), xml);
        Files.writeString(dir.resolve(sample + ".txt"),
                result.report(sample + " · factura " + series + " " + number + " · XML generat de aplicație"), StandardCharsets.UTF_8);

        assertThat(result.fatal()).as(result.report(sample)).isEmpty();
    }

    /** Validatorul chiar prinde erorile: județul ca text liber (în loc de RO-SB) pică BR-RO-110. */
    @Test
    void theValidatorRejectsAnInvalidXml() throws Exception {
        String good = new String(xml(mvc, contabil, sampleId(jdbc, "Aa", 60)), StandardCharsets.UTF_8);
        String bad = good.replaceFirst("<cbc:CountrySubentity>RO-SB</cbc:CountrySubentity>",
                "<cbc:CountrySubentity>Sibiu</cbc:CountrySubentity>");
        assertThat(bad).isNotEqualTo(good);

        EFacturaValidator.Result result = EFacturaValidator.validate(bad.getBytes(StandardCharsets.UTF_8));

        assertThat(result.fatal()).extracting(EFacturaValidator.Finding::id).contains("BR-RO-110");
    }
}
