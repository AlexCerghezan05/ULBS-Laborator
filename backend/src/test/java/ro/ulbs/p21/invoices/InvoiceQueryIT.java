package ro.ulbs.p21.invoices;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.util.List;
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
 * Lista facturilor (DS-p21-invoice-list) și factura emisă (DS-p21-invoice-view), C-002: ordinea,
 * filtrele de bază, paginarea, datele copiate la emitere și citirea pentru toate rolurile (D-012).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoiceQueryIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;
    private long series;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
        series = fx.series();
    }

    private long issue(long client, List<String> lines) throws Exception {
        String location = fx.issue(operator, body(series, client, today(), null, lines))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    @Test
    void theSeedInvoicesAreListedNewestFirstWithTheirNumbers() throws Exception {
        mvc.perform(get("/api/invoices").param("from", "2026-11-09").param("to", "2026-11-28").session(operator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.pageSize").value(50))
                .andExpect(jsonPath("$.items[*].number").value(org.hamcrest.Matchers.contains(
                        "Bolt88772", "Aa0068", "Aa0067", "Aa0060", "Aa0056")))
                .andExpect(jsonPath("$.items[0].issueDate").value("2026-11-28"))
                .andExpect(jsonPath("$.items[0].clientName").value("Pasager Exemplu"))
                .andExpect(jsonPath("$.items[0].total").value(12.80))
                .andExpect(jsonPath("$.items[0].currency").value("RON"));
    }

    @Test
    void theClientFilterSearchesTheNameAndTheCif() throws Exception {
        String name = InvoiceApiFixtures.unique("CLIENT FILTRU ");
        long client = fx.client(name);
        issue(client, List.of(s1Line()));
        issue(fx.client("Alt client"), List.of(s1Line()));

        mvc.perform(get("/api/invoices").param("q", name.substring(7).toLowerCase()).session(operator))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].clientName").value(name));
        mvc.perform(get("/api/invoices").param("q", "76543210").param("from", "2026-11-10").param("to", "2026-11-10")
                        .session(operator))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].number").value("Aa0060"));
    }

    @Test
    void theListIsPagedBy50() throws Exception {
        long client = fx.client(InvoiceApiFixtures.unique("CLIENT PAGINI "));
        for (int i = 0; i < 51; i++) {
            issue(client, List.of(s1Line()));
        }
        String q = jdbc.queryForObject("select name from client where id = ?", String.class, client);
        String prefix = fx.seriesName(series);

        mvc.perform(get("/api/invoices").param("q", q).session(operator))
                .andExpect(jsonPath("$.total").value(51))
                .andExpect(jsonPath("$.items.length()").value(50))
                .andExpect(jsonPath("$.items[0].number").value(prefix + "0051"));
        mvc.perform(get("/api/invoices").param("q", q).param("page", "1").session(operator))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(prefix + "0001"));
    }

    @Test
    void theInvoiceViewShowsTheIssuedCopy() throws Exception {
        long client = fx.client("CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA");
        long id = issue(client, List.of(line("1", "14.50", "0", "S21"), line("-1", "1.70", "0", "S21")));

        mvc.perform(get("/api/invoices/" + id).session(fx.sessionFor("CONTABIL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.docType").value("FACTURA"))
                .andExpect(jsonPath("$.number").value(fx.seriesName(series) + "0001"))
                .andExpect(jsonPath("$.issueDate").value(today().toString()))
                .andExpect(jsonPath("$.dueDate").value(today().toString()))
                .andExpect(jsonPath("$.currency").value("RON"))
                .andExpect(jsonPath("$.client.type").value("PFA"))
                .andExpect(jsonPath("$.client.cif").value("76543210"))
                .andExpect(jsonPath("$.client.regCom").value("F32/123/2020"))
                .andExpect(jsonPath("$.client.countyCode").value("RO-SB"))
                .andExpect(jsonPath("$.supplier.name").value("FURNIZOR EXEMPLU S.R.L."))
                .andExpect(jsonPath("$.supplier.cif").value("RO12345674"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[1].position").value(2))
                .andExpect(jsonPath("$.lines[1].quantity").value(-1))
                .andExpect(jsonPath("$.lines[1].unitPrice").value(1.40))
                .andExpect(jsonPath("$.lines[1].grossUnitPrice").value(1.70))
                .andExpect(jsonPath("$.lines[1].netAmount").value(-1.40))
                .andExpect(jsonPath("$.lines[1].vatAmount").value(-0.30))
                .andExpect(jsonPath("$.lines[1].vatPercent").value(21.0))
                .andExpect(jsonPath("$.vatSummary[0].taxableAmount").value(10.58))
                .andExpect(jsonPath("$.vatSummary[0].vatAmount").value(2.22))
                .andExpect(jsonPath("$.netTotal").value(10.58))
                .andExpect(jsonPath("$.vatTotal").value(2.22))
                .andExpect(jsonPath("$.total").value(12.80))
                .andExpect(jsonPath("$.legalNotes[0]").value(InvoiceApiFixtures.ART_319))
                .andExpect(jsonPath("$.issuedBy").value("Test OPERATOR"));
    }

    @Test
    void anUnknownInvoiceIs404() throws Exception {
        mvc.perform(get("/api/invoices/999999999").session(operator))
                .andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"NOT_FOUND\"}", true));
    }

    @Test
    void theListNeedsASession() throws Exception {
        mvc.perform(get("/api/invoices")).andExpect(status().isUnauthorized());
    }

    @Test
    void aBadFilterIsAValidationError() throws Exception {
        mvc.perform(get("/api/invoices").param("from", "30.11.2026").session(operator))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"from\"}", true));
    }
}
