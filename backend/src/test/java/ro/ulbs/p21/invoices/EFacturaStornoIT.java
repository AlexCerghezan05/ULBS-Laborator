package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.sampleId;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.xml;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.createdId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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
 * XML-ul storno (D-059): Invoice 380 cu cantități și sume negative și BillingReference spre
 * factura originală (BT-25, BT-26), valid cu aceleași validări ca S1–S5 (D-057). Rapoartele
 * ajung în target/validation, ca ale facturilor reale.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EFacturaStornoIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
    }

    private static void report(String name, String title, byte[] xml, EFacturaValidator.Result result) throws Exception {
        Path dir = Path.of("target", "validation");
        Files.createDirectories(dir);
        Files.write(dir.resolve(name + ".xml"), xml);
        Files.writeString(dir.resolve(name + ".txt"), result.report(title), StandardCharsets.UTF_8);
    }

    @Test
    void aTotalStornoOfS1IsValidAndReferencesTheOriginal() throws Exception {
        long s1 = sampleId(jdbc, "Aa", 60);
        long storno = createdId(fx.storno(operator, s1, stornoBody(today(), new long[][] {{fx.lineIds(s1).get(0), 1}}))
                .andExpect(status().isCreated()));

        byte[] xml = xml(mvc, operator, storno);
        EFacturaValidator.Result result = EFacturaValidator.validate(xml);
        report("STORNO-S1", "Storno total al facturii Aa0060 (S1) · XML generat de aplicație", xml, result);

        assertThat(result.fatal()).as(result.report("Storno S1")).isEmpty();
        String s = new String(xml, StandardCharsets.UTF_8).replaceAll(">\\s+<", "><");
        assertThat(s).contains("<cbc:InvoiceTypeCode>380</cbc:InvoiceTypeCode>")
                .contains("<cac:BillingReference><cac:InvoiceDocumentReference><cbc:ID>Aa0060</cbc:ID>"
                        + "<cbc:IssueDate>2026-11-10</cbc:IssueDate></cac:InvoiceDocumentReference></cac:BillingReference>")
                .contains("unitCode=\"H87\">-1</cbc:InvoicedQuantity>")
                .contains("<cbc:PayableAmount currencyID=\"RON\">-360.00</cbc:PayableAmount>");
    }

    @Test
    void aPartialStornoWithDiscountAndReductionIsValid() throws Exception {
        long series = fx.series();
        long original = fx.issued(operator, body(series, fx.client("CLIENT TEST STORNO"), today(), null, List.of(
                line("3", "120.00", "10", "S21"),
                line("2", "55.50", "0", "S11"),
                line("-1", "20.00", "0", "S21").replace("Inchiriere masina 7 zile", "Reducere"))));
        List<Long> lines = fx.lineIds(original);
        long storno = createdId(fx.storno(operator, original,
                        stornoBody(today(), new long[][] {{lines.get(0), 1}, {lines.get(1), 2}, {lines.get(2), 1}}))
                .andExpect(status().isCreated()));

        byte[] xml = xml(mvc, operator, storno);
        EFacturaValidator.Result result = EFacturaValidator.validate(xml);
        report("STORNO-TEST", "Storno parțial al unei facturi de test (discount, două cote, reducere) · XML generat de aplicație",
                xml, result);

        assertThat(result.fatal()).as(result.report("Storno parțial")).isEmpty();
        assertThat(new String(xml, StandardCharsets.UTF_8).replaceAll(">\\s+<", "><"))
                .contains("<cbc:ID>" + fx.seriesName(series) + "0001</cbc:ID><cbc:IssueDate>");
    }

    @Test
    void theZipHoldsTheStornoToo() throws Exception {
        long series = fx.series();
        String client = InvoiceApiFixtures.unique("CLIENT ZIP STORNO ");
        long original = fx.issued(operator, body(series, fx.client(client), today(), null, List.of(line("1", "360.00", "0", "S21"))));
        fx.storno(operator, original, stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}})).andExpect(status().isCreated());

        byte[] zip = mvc.perform(get("/api/invoices/xml").param("q", client.toLowerCase())
                        .param("from", today().toString()).param("to", today().toString()).session(operator))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                names.add(e.getName());
            }
        }
        String name = fx.seriesName(series);
        assertThat(names).containsExactly(name + "0001.xml", name + "0002.xml");
    }
}
