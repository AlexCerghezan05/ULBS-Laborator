package ro.ulbs.p21.invoices;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clienții și produsele pentru formularul de factură (C-002): căutare și creare simplă. Clienți
 * doar din România (D-010), CNP opțional la persoana fizică (D-019), email opțional (D-022),
 * județul în cod ISO (D-032); prețul din catalog e cu TVA (D-055). Roluri după D-012.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ClientProductApiIT {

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

    private ResultActions postJson(String path, MockHttpSession session, String body) throws Exception {
        return mvc.perform(post(path).session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String pj(String name, String cif) {
        return """
                {"clientType":"PJ","name":"%s","cif":"%s","regCom":"J32/1/2020","address":"Str. Exemplului, Nr.1",\
                "city":"Sibiu","countyCode":"RO-SB","email":"contabil@example.com"}""".formatted(name, cif);
    }

    @Test
    void aClientIsCreatedAndFoundByNameOrCif() throws Exception {
        String name = InvoiceApiFixtures.unique("CLIENT NOU ");
        postJson("/api/clients", operator, pj(name, " ro 12345674 "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.cif").value("RO12345674"))
                .andExpect(jsonPath("$.type").value("PJ"));

        mvc.perform(get("/api/clients").param("q", name.substring(10).toLowerCase()).session(fx.sessionFor("CONTABIL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value(name))
                .andExpect(jsonPath("$[0].countyCode").value("RO-SB"));
        mvc.perform(get("/api/clients").param("q", "76543210").session(operator))
                .andExpect(jsonPath("$[?(@.cif == '76543210')]").exists());
    }

    @Test
    void aPersonWithoutCnpIsCreated() throws Exception {
        postJson("/api/clients", operator, """
                {"clientType":"PF","name":"Pasager Nou","address":"Str. A","city":"SECTOR1","countyCode":"RO-B"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cif").doesNotExist())
                .andExpect(jsonPath("$.cnp").doesNotExist());
    }

    /** D-060 (Q-052): în București localitatea e un sector, SECTOR1–SECTOR6 (BR-RO-100). */
    @Test
    void aBucharestClientNeedsASectorAsTheCity() throws Exception {
        String bucharest = """
                {"clientType":"PF","name":"Pasager Sector","address":"Str. A","city":"%s","countyCode":"RO-B"}""";
        for (String city : new String[] {"Bucuresti", "București", "SECTOR7", "SECTOR0", "Sector"}) {
            postJson("/api/clients", operator, bucharest.formatted(city))
                    .andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"city\"}", true));
        }
        postJson("/api/clients", operator, bucharest.formatted("SECTOR6")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value("SECTOR6"));
        postJson("/api/clients", operator, bucharest.formatted(" sector 3 ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value("SECTOR3"));
        postJson("/api/clients", operator, pj("X", "RO12345674").replace("Sibiu", "SECTOR1")).andExpect(status().isCreated());
    }

    @Test
    void invalidClientsNameTheField() throws Exception {
        String[][] cases = {
                {pj("", "RO12345674"), "name"},
                {pj("X", "12A"), "cif"},
                {pj("X", ""), "cif"},
                {pj("X", "RO12345674").replace("RO-SB", "SB"), "countyCode"},
                {pj("X", "RO12345674").replace("contabil@example.com", "fara-arond"), "email"},
                {pj("X", "RO12345674").replace("\"PJ\"", "\"SRL\""), "clientType"},
                {"""
                        {"clientType":"PF","name":"X","cif":"12345674","address":"A","city":"B","countyCode":"RO-B"}""", "cif"},
                {"""
                        {"clientType":"PF","name":"X","cnp":"123","address":"A","city":"B","countyCode":"RO-B"}""", "cnp"},
                {"""
                        {"clientType":"PFA","name":"X","cif":"12345674","cnp":"1234567890123","address":"A","city":"B","countyCode":"RO-B"}""", "cnp"},
                {pj("X", "RO12345674").replace("Str. Exemplului, Nr.1", " "), "address"},
        };
        for (String[] c : cases) {
            postJson("/api/clients", operator, c[0])
                    .andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
    }

    @Test
    void contabilCannotCreate() throws Exception {
        MockHttpSession contabil = fx.sessionFor("CONTABIL");
        postJson("/api/clients", contabil, pj("X", "RO12345674")).andExpect(status().isForbidden());
        postJson("/api/products", contabil, "{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void aProductIsCreatedWithItsGrossPriceAndFound() throws Exception {
        String name = InvoiceApiFixtures.unique("Inchiriere masina ");
        postJson("/api/products", operator, """
                {"name":"%s","unit":"zi","grossUnitPrice":"51.4286","vatRateCode":"S21"}""".formatted(name))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grossUnitPrice").value(51.4286))
                .andExpect(jsonPath("$.vatRateCode").value("S21"));

        mvc.perform(get("/api/products").param("q", name.substring(18)).session(operator))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value(name))
                .andExpect(jsonPath("$[0].unit").value("zi"));
    }

    @Test
    void invalidProductsNameTheField() throws Exception {
        String[][] cases = {
                {"{\"name\":\" \",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\"}", "name"},
                {"{\"name\":\"P\",\"unit\":\"\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\"}", "unit"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"-1\",\"vatRateCode\":\"S21\"}", "grossUnitPrice"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1.00001\",\"vatRateCode\":\"S21\"}", "grossUnitPrice"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S19\"}", "vatRateCode"},
        };
        for (String[] c : cases) {
            postJson("/api/products", operator, c[0])
                    .andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
    }

    @Test
    void malformedJsonIsABadRequest() throws Exception {
        postJson("/api/clients", operator, "{nu e json")
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"BAD_REQUEST\"}", true));
    }
}
