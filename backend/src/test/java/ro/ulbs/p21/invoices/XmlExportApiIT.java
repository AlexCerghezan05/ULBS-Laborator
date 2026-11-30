package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.sampleId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.io.ByteArrayInputStream;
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
 * Exportul XML e-Factura prin API (C-002, D-009): per factură și în lot (ZIP), citire pentru
 * Admin, Operator și Contabil (D-012).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class XmlExportApiIT {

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

    private static List<String> entries(byte[] zip) throws Exception {
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                names.add(e.getName());
                assertThat(new String(in.readAllBytes())).as(e.getName()).contains("<cbc:CustomizationID>");
            }
        }
        return names;
    }

    @Test
    void oneInvoiceDownloadsAsAnXmlAttachmentForEveryRole() throws Exception {
        long s1 = sampleId(jdbc, "Aa", 60);
        for (String role : List.of("ADMIN", "OPERATOR", "CONTABIL")) {
            byte[] xml = mvc.perform(get("/api/invoices/" + s1 + "/xml").session(fx.sessionFor(role)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("application/xml")))
                    .andExpect(header().string("Content-Disposition", "attachment; filename=\"Aa0060.xml\""))
                    .andReturn().getResponse().getContentAsByteArray();
            assertThat(new String(xml)).as(role).contains("<cbc:ID>Aa0060</cbc:ID>");
        }
    }

    @Test
    void theExternalSeriesFileKeepsTheSeriesNameButTheXmlHasThePrintedNumber() throws Exception {
        mvc.perform(get("/api/invoices/" + sampleId(jdbc, "Bolt", 88772) + "/xml").session(operator))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"Bolt88772.xml\""));
    }

    @Test
    void anUnknownInvoiceIs404AndWithoutSessionIs401() throws Exception {
        mvc.perform(get("/api/invoices/999999999/xml").session(operator))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        mvc.perform(get("/api/invoices/" + sampleId(jdbc, "Aa", 60) + "/xml"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/invoices/xml").param("from", "2026-11-01").param("to", "2026-11-30"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theZipHoldsOneXmlPerInvoiceInThePeriod() throws Exception {
        for (String role : List.of("ADMIN", "OPERATOR", "CONTABIL")) {
            byte[] zip = mvc.perform(get("/api/invoices/xml").param("from", "2026-11-09").param("to", "2026-11-28")
                            .session(fx.sessionFor(role)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "application/zip"))
                    .andExpect(header().string("Content-Disposition",
                            "attachment; filename=\"facturi_2026-11-09_2026-11-28.zip\""))
                    .andReturn().getResponse().getContentAsByteArray();
            assertThat(entries(zip)).as(role)
                    .containsExactlyInAnyOrder("Aa0056.xml", "Aa0060.xml", "Aa0067.xml", "Aa0068.xml", "Bolt88772.xml");
        }
    }

    @Test
    void theZipFollowsTheClientFilterOfTheList() throws Exception {
        long series = fx.series();
        String name = InvoiceApiFixtures.unique("CLIENT ZIP ");
        long client = fx.client(name);
        fx.issue(operator, body(series, client, today(), null, List.of(s1Line()))).andExpect(status().isCreated());
        fx.issue(operator, body(series, client, today(), null, List.of(s1Line()))).andExpect(status().isCreated());
        fx.issue(operator, body(series, fx.client("Alt client"), today(), null, List.of(s1Line()))).andExpect(status().isCreated());
        String prefix = fx.seriesName(series);

        byte[] zip = mvc.perform(get("/api/invoices/xml").param("q", name.toLowerCase())
                        .param("from", today().toString()).param("to", today().toString()).session(operator))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();

        assertThat(entries(zip)).containsExactlyInAnyOrder(prefix + "0001.xml", prefix + "0002.xml");
    }

    @Test
    void theZipNeedsThePeriodAndAtLeastOneInvoice() throws Exception {
        mvc.perform(get("/api/invoices/xml").param("to", "2026-11-30").session(operator))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("VALIDATION"))
                .andExpect(jsonPath("$.field").value("from"));
        mvc.perform(get("/api/invoices/xml").param("from", "2026-11-01").session(operator))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("to"));
        mvc.perform(get("/api/invoices/xml").param("from", "2020-01-01").param("to", "2020-01-31").session(operator))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }
}
