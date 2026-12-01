package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ecranele Clienți și Produse (C-002, DS-p21-clients, DS-p21-products): lista cu paginare și
 * clienții inactivi, detaliul, editarea cu aceleași validări ca la creare (plus cifra de control a
 * CIF-ului și a CNP-ului), dublurile (409), dezactivarea (dispare din căutarea din factură),
 * drepturile după D-012, CSRF și faptul că o factură emisă nu se schimbă la editare (D-027).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ClientProductManageIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;
    private MockHttpSession contabil;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
        contabil = fx.sessionFor("CONTABIL");
    }

    /** Un CIF valid (cifra de control, cheia 753217532), nefolosit în baza de test. */
    private String freshCif() {
        while (true) {
            String base = String.valueOf(ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L));
            String padded = "0".repeat(9 - base.length()) + base;
            String key = "753217532";
            int sum = 0;
            for (int i = 0; i < 9; i++) {
                sum += (padded.charAt(i) - '0') * (key.charAt(i) - '0');
            }
            int c = sum * 10 % 11 % 10;
            String cif = base + c;
            if (jdbc.queryForObject("select count(*) from client where regexp_replace(cif, '^RO', '') = ?", Integer.class, cif) == 0) {
                return cif;
            }
        }
    }

    /** Un CNP valid (cheia 279146358279), nefolosit în baza de test. */
    private String freshCnp() {
        while (true) {
            String base = "1" + String.valueOf(ThreadLocalRandom.current().nextLong(10_000_000_000L, 99_999_999_999L));
            String key = "279146358279";
            int sum = 0;
            for (int i = 0; i < 12; i++) {
                sum += (base.charAt(i) - '0') * (key.charAt(i) - '0');
            }
            int c = sum % 11 == 10 ? 1 : sum % 11;
            String cnp = base + c;
            if (jdbc.queryForObject("select count(*) from client where cnp = ?", Integer.class, cnp) == 0) {
                return cnp;
            }
        }
    }

    private static String pj(String name, String cif) {
        return """
                {"clientType":"PJ","name":"%s","cif":"%s","regCom":"J32/1/2020","address":"Str. Exemplului, Nr.1",\
                "city":"Sibiu","countyCode":"RO-SB","email":"contabil@example.com"}""".formatted(name, cif);
    }

    private static String pf(String name, String cnp) {
        return """
                {"clientType":"PF","name":"%s",%s"address":"Str. A","city":"Medias","countyCode":"RO-SB"}"""
                .formatted(name, cnp == null ? "" : "\"cnp\":\"" + cnp + "\",");
    }

    private static String product(String name, String price, Boolean active) {
        return """
                {"name":"%s","unit":"buc","grossUnitPrice":"%s","vatRateCode":"S21"%s}""".formatted(name, price,
                active == null ? "" : ",\"active\":" + active);
    }

    private ResultActions send(MockHttpServletRequestBuilder req, MockHttpSession session, String body) throws Exception {
        req = req.session(session).with(csrf());
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req);
    }

    private long createClient(String body) throws Exception {
        String json = send(post("/api/clients"), operator, body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(json).get("id").asLong();
    }

    private long createProduct(String body) throws Exception {
        String json = send(post("/api/products"), operator, body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(json).get("id").asLong();
    }

    private JsonNode read(MockHttpServletRequestBuilder req, MockHttpSession session) throws Exception {
        return JSON.readTree(mvc.perform(req.session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    // ---------- Clienți ----------

    @Test
    void aClientIsEditedAndReadBack() throws Exception {
        String name = InvoiceApiFixtures.unique("CLIENT EDIT ");
        long id = createClient(pj(name, "RO" + freshCif()));
        String cif = freshCif();
        send(put("/api/clients/" + id), operator, pj(name + " NOU", " ro " + cif).replace("Sibiu", "Cisnadie"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value(name + " NOU"))
                .andExpect(jsonPath("$.cif").value("RO" + cif))
                .andExpect(jsonPath("$.city").value("Cisnadie"))
                .andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/clients/" + id).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name + " NOU"))
                .andExpect(jsonPath("$.regCom").value("J32/1/2020"))
                .andExpect(jsonPath("$.email").value("contabil@example.com"));
    }

    @Test
    void aClientCanChangeItsTypeOnEdit() throws Exception {
        long id = createClient(pj(InvoiceApiFixtures.unique("CLIENT TIP "), freshCif()));
        String cnp = freshCnp();
        send(put("/api/clients/" + id), operator, pf("Ion Popescu", cnp))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("PF"))
                .andExpect(jsonPath("$.cif").doesNotExist())
                .andExpect(jsonPath("$.regCom").doesNotExist())
                .andExpect(jsonPath("$.cnp").value(cnp));
    }

    @Test
    void anUnknownClientIs404() throws Exception {
        mvc.perform(get("/api/clients/999999999").session(operator)).andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"NOT_FOUND\"}", true));
        send(put("/api/clients/999999999"), operator, pj("X", freshCif())).andExpect(status().isNotFound());
        send(post("/api/clients/999999999/deactivate"), operator, null).andExpect(status().isNotFound());
    }

    /** Cifra de control: același câmp greșit la creare și la editare, ca înainte (PATTERN-009). */
    @Test
    void aWrongCifOrCnpControlDigitIsRejectedOnCreateAndEdit() throws Exception {
        long id = createClient(pj(InvoiceApiFixtures.unique("CLIENT CTRL "), freshCif()));
        String[][] cases = {
                {pj("X", "12345678"), "cif"},
                {pj("X", "RO12345675"), "cif"},
                {pf("X", "1850101320014"), "cnp"},
                {pf("X", "0000000000001"), "cnp"},
        };
        for (String[] c : cases) {
            send(post("/api/clients"), operator, c[0]).andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
            send(put("/api/clients/" + id), operator, c[0]).andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
    }

    /** Validările existente valorează și la editare: București fără sector, județ, email. */
    @Test
    void theEditUsesTheSameValidationAsCreate() throws Exception {
        long id = createClient(pj(InvoiceApiFixtures.unique("CLIENT VALID "), freshCif()));
        String[][] cases = {
                {pj("", freshCif()), "name"},
                {pj("X", freshCif()).replace("RO-SB", "SB"), "countyCode"},
                {pj("X", freshCif()).replace("RO-SB", "RO-B"), "city"},
                {pj("X", freshCif()).replace("contabil@example.com", "fara-arond"), "email"},
                {pj("X", freshCif()).replace("\"PJ\"", "\"SRL\""), "clientType"},
        };
        for (String[] c : cases) {
            send(put("/api/clients/" + id), operator, c[0]).andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
    }

    /** Dublura: același CIF fără RO (și la un client inactiv) sau același CNP; 409 cu clientul existent. */
    @Test
    void aDuplicateCifOrCnpIs409WithTheExistingClient() throws Exception {
        String cif = freshCif();
        long first = createClient(pj(InvoiceApiFixtures.unique("CLIENT DUP "), cif));
        send(post("/api/clients/" + first + "/deactivate"), operator, null).andExpect(status().isOk());

        send(post("/api/clients"), operator, pj("Alt nume", "RO" + cif))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"CLIENT_DUPLICATE\",\"clientId\":\"" + first + "\"}", true));

        long other = createClient(pj(InvoiceApiFixtures.unique("CLIENT DUP2 "), freshCif()));
        send(put("/api/clients/" + other), operator, pj("Alt nume", cif))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CLIENT_DUPLICATE"));

        String cnp = freshCnp();
        long person = createClient(pf("Ion Popescu", cnp));
        send(post("/api/clients"), operator, pf("Ion Popescu Dublu", cnp))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"CLIENT_DUPLICATE\",\"clientId\":\"" + person + "\"}", true));
        // Persoanele fizice fără CNP nu sunt dubluri între ele.
        createClient(pf("Pasager", null));
        createClient(pf("Pasager", null));
        // Editarea propriului client, cu același CIF, nu e o dublură.
        send(put("/api/clients/" + first), operator, pj("CLIENT DUP REDENUMIT", "RO" + cif)).andExpect(status().isOk());
    }

    /**
     * D-069: CNP-ul 0000000000000 (convenția ANAF pentru persoana fizică fără CNP, D-019) e acceptat la
     * „Client nou” și la editare și nu e o dublură între persoane. Clientul S5 (Pasager Exemplu, din seed)
     * rămâne editabil, cu CNP gol sau cu 13 zerouri.
     */
    @Test
    void thirteenZerosIsAcceptedAsNoCnpAndIsNeverADuplicate() throws Exception {
        String zeros = "0000000000000";
        createClient(pf("Pasager Bolt", zeros));
        send(post("/api/clients"), operator, pf("Alt pasager Bolt", zeros))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cnp").value(zeros));

        long s5 = jdbc.queryForObject("select id from client where client_type = 'PF' and name = 'Pasager Exemplu' order by id limit 1",
                Long.class);
        String s5Body = """
                {"clientType":"PF","name":"Pasager Exemplu",%s"address":"Bucuresti","city":"SECTOR1","countyCode":"RO-B"}""";
        send(put("/api/clients/" + s5), operator, s5Body.formatted("")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cnp").doesNotExist());
        send(put("/api/clients/" + s5), operator, s5Body.formatted("\"cnp\":\"" + zeros + "\",")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cnp").value(zeros));
    }

    @Test
    void aDeactivatedClientLeavesTheInvoiceSearchAndCannotBeInvoiced() throws Exception {
        String name = InvoiceApiFixtures.unique("CLIENT INACTIV ");
        long id = createClient(pj(name, freshCif()));
        mvc.perform(get("/api/clients").param("q", name).session(operator)).andExpect(jsonPath("$.length()").value(1));

        send(post("/api/clients/" + id + "/deactivate"), operator, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/clients").param("q", name).session(operator)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/clients/list").param("q", name).session(operator))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/clients/list").param("q", name).param("inactive", "true").session(operator))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].active").value(false));
        fx.issue(operator, body(fx.series(), id, today(), null, List.of(InvoiceApiFixtures.s1Line())))
                .andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"clientId\"}", true));

        send(post("/api/clients/" + id + "/activate"), operator, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/clients").param("q", name).session(operator)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void theClientListSearchesByNameCifOrCnpAndPages() throws Exception {
        String tag = InvoiceApiFixtures.unique("LISTA ");
        String cif = freshCif();
        String cnp = freshCnp();
        createClient(pj(tag + " B", "RO" + cif));
        createClient(pf(tag + " A", cnp));
        for (int i = 0; i < 51; i++) {
            createClient(pf(tag + " P" + String.format("%02d", i), null));
        }
        mvc.perform(get("/api/clients/list").param("q", cif).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value(tag + " B"));
        mvc.perform(get("/api/clients/list").param("q", "ro " + cif).session(contabil)).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/clients/list").param("q", cnp).session(contabil))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].cnp").value(cnp));
        mvc.perform(get("/api/clients/list").param("q", tag.toLowerCase()).session(contabil))
                .andExpect(jsonPath("$.total").value(53))
                .andExpect(jsonPath("$.pageSize").value(50))
                .andExpect(jsonPath("$.items.length()").value(50))
                .andExpect(jsonPath("$.items[0].name").value(tag + " A"));
        mvc.perform(get("/api/clients/list").param("q", tag).param("page", "1").session(contabil))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items.length()").value(3));
        mvc.perform(get("/api/clients/list").param("page", "-1").session(contabil)).andExpect(status().is(422))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"page\"}", true));
    }

    /** Detaliile clientului: facturile lui și soldul, din rutele existente cu clientId. */
    @Test
    void invoicesAndBalanceFilterByClientId() throws Exception {
        long series = fx.series();
        long a = createClient(pj(InvoiceApiFixtures.unique("CLIENT A "), freshCif()));
        long b = createClient(pj(InvoiceApiFixtures.unique("CLIENT B "), freshCif()));
        long invA = fx.issued(operator, body(series, a, today(), null, List.of(InvoiceApiFixtures.s1Line())));
        fx.issued(operator, body(series, b, today(), null, List.of(InvoiceApiFixtures.s1Line())));

        mvc.perform(get("/api/invoices").param("clientId", String.valueOf(a)).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(invA));
        mvc.perform(get("/api/clients/balances").param("clientId", String.valueOf(a)).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].clientId").value(a))
                .andExpect(jsonPath("$[0].balance").value(360.00));
    }

    // ---------- Produse ----------

    @Test
    void aProductIsEditedDeactivatedAndListed() throws Exception {
        String name = InvoiceApiFixtures.unique("Produs edit ");
        long id = createProduct(product(name, "100", null));
        mvc.perform(get("/api/products/list").param("q", name).session(contabil))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].vatPercent").value(21.0));

        send(put("/api/products/" + id), operator, product(name + " v2", "121.5", false).replace("\"buc\"", "\"ora\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name + " v2"))
                .andExpect(jsonPath("$.unit").value("ora"))
                .andExpect(jsonPath("$.grossUnitPrice").value(121.5))
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/products").param("q", name).session(operator)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/products/list").param("q", name).session(operator)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/products/list").param("q", name).param("inactive", "true").session(operator))
                .andExpect(jsonPath("$.total").value(1));

        send(put("/api/products/" + id), operator, product(name + " v2", "121.5", true)).andExpect(status().isOk());
        mvc.perform(get("/api/products").param("q", name).session(operator)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void productEditValidatesLikeCreate() throws Exception {
        long id = createProduct(product(InvoiceApiFixtures.unique("Produs valid "), "1", null));
        String[][] cases = {
                {"{\"name\":\" \",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\",\"active\":true}", "name"},
                {"{\"name\":\"P\",\"unit\":\"\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\",\"active\":true}", "unit"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"-1\",\"vatRateCode\":\"S21\",\"active\":true}", "grossUnitPrice"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1.00001\",\"vatRateCode\":\"S21\",\"active\":true}", "grossUnitPrice"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S19\",\"active\":true}", "vatRateCode"},
                {"{\"name\":\"P\",\"unit\":\"buc\",\"grossUnitPrice\":\"1\",\"vatRateCode\":\"S21\"}", "active"},
        };
        for (String[] c : cases) {
            send(put("/api/products/" + id), operator, c[0]).andExpect(status().is(422))
                    .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"" + c[1] + "\"}", true));
        }
        send(put("/api/products/999999999"), operator, product("P", "1", true)).andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"NOT_FOUND\"}", true));
    }

    /** Dublura: aceeași denumire, fără majuscule și spațiile de la capete, și la un produs inactiv. */
    @Test
    void aDuplicateProductNameIs409() throws Exception {
        String name = InvoiceApiFixtures.unique("Produs Dublu ");
        long first = createProduct(product(name, "1", null));
        send(put("/api/products/" + first), operator, product(name, "2", false)).andExpect(status().isOk());
        send(post("/api/products"), operator, product("  " + name.toUpperCase() + " ", "1", null))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"PRODUCT_DUPLICATE\"}", true));
        long other = createProduct(product(InvoiceApiFixtures.unique("Produs Altul "), "1", null));
        send(put("/api/products/" + other), operator, product(name.toLowerCase(), "1", true))
                .andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"PRODUCT_DUPLICATE\"}", true));
    }

    // ---------- Factura emisă rămâne neschimbată (D-027) ----------

    @Test
    void anIssuedInvoiceIsUnchangedAfterEditingItsClientAndProduct() throws Exception {
        long series = fx.series();
        String clientName = InvoiceApiFixtures.unique("CLIENT EMIS ");
        long client = createClient(pj(clientName, "RO" + freshCif()));
        String productName = InvoiceApiFixtures.unique("Produs emis ");
        long product = createProduct(product(productName, "360.00", null));
        String line = """
                {"productId":%d,"name":"%s","unit":"buc","quantity":"1","grossUnitPrice":"360.00","discountPercent":"0","vatRateCode":"S21"}"""
                .formatted(product, productName);
        long invoice = fx.issued(operator, body(series, client, today(), null, List.of(line)));

        JsonNode before = read(get("/api/invoices/" + invoice), operator);
        byte[] xmlBefore = mvc.perform(get("/api/invoices/" + invoice + "/xml").session(operator)).andReturn().getResponse().getContentAsByteArray();

        send(put("/api/clients/" + client), operator, pj("ALT NUME S.R.L.", freshCif()).replace("Sibiu", "Brasov").replace("RO-SB", "RO-BV"))
                .andExpect(status().isOk());
        send(put("/api/products/" + product), operator, product("Alt produs " + productName, "999.99", false)).andExpect(status().isOk());
        send(post("/api/clients/" + client + "/deactivate"), operator, null).andExpect(status().isOk());

        JsonNode after = read(get("/api/invoices/" + invoice), operator);
        byte[] xmlAfter = mvc.perform(get("/api/invoices/" + invoice + "/xml").session(operator)).andReturn().getResponse().getContentAsByteArray();
        assertThat(after).isEqualTo(before);
        assertThat(after.at("/client/name").asString()).isEqualTo(clientName);
        assertThat(after.at("/lines/0/name").asString()).isEqualTo(productName);
        assertThat(xmlAfter).isEqualTo(xmlBefore);
    }

    // ---------- Drepturi (D-012) și CSRF (D-039) ----------

    @Test
    void contabilReadsButCannotWrite() throws Exception {
        long client = createClient(pj(InvoiceApiFixtures.unique("CLIENT DREPT "), freshCif()));
        long product = createProduct(product(InvoiceApiFixtures.unique("Produs drept "), "1", null));
        mvc.perform(get("/api/clients/list").session(contabil)).andExpect(status().isOk());
        mvc.perform(get("/api/clients/" + client).session(contabil)).andExpect(status().isOk());
        mvc.perform(get("/api/products/list").session(contabil)).andExpect(status().isOk());

        String forbidden = "{\"error\":\"FORBIDDEN\"}";
        send(put("/api/clients/" + client), contabil, pj("X", freshCif())).andExpect(status().isForbidden())
                .andExpect(content().json(forbidden, true));
        send(post("/api/clients/" + client + "/deactivate"), contabil, null).andExpect(status().isForbidden());
        send(post("/api/clients/" + client + "/activate"), contabil, null).andExpect(status().isForbidden());
        send(put("/api/products/" + product), contabil, product("X", "1", true)).andExpect(status().isForbidden())
                .andExpect(content().json(forbidden, true));
        assertThat(jdbc.queryForObject("select active from client where id = ?", Boolean.class, client)).isTrue();
    }

    @Test
    void adminCanWrite() throws Exception {
        MockHttpSession admin = fx.sessionFor("ADMIN");
        long client = createClient(pj(InvoiceApiFixtures.unique("CLIENT ADMIN "), freshCif()));
        send(post("/api/clients/" + client + "/deactivate"), admin, null).andExpect(status().isOk());
        long product = createProduct(product(InvoiceApiFixtures.unique("Produs admin "), "1", null));
        send(put("/api/products/" + product), admin, product(InvoiceApiFixtures.unique("Produs admin "), "2", true)).andExpect(status().isOk());
    }

    @Test
    void withoutSessionTheRoutesAre401() throws Exception {
        for (String path : new String[] {"/api/clients/list", "/api/clients/1", "/api/products/list"}) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void writesWithoutCsrfAre403() throws Exception {
        long client = createClient(pj(InvoiceApiFixtures.unique("CLIENT CSRF "), freshCif()));
        long product = createProduct(product(InvoiceApiFixtures.unique("Produs csrf "), "1", null));
        String csrfError = "{\"error\":\"CSRF\"}";
        mvc.perform(put("/api/clients/" + client).session(operator).contentType(MediaType.APPLICATION_JSON).content(pj("X", freshCif())))
                .andExpect(status().isForbidden()).andExpect(content().json(csrfError, true));
        mvc.perform(post("/api/clients/" + client + "/deactivate").session(operator))
                .andExpect(status().isForbidden()).andExpect(content().json(csrfError, true));
        mvc.perform(put("/api/products/" + product).session(operator).contentType(MediaType.APPLICATION_JSON).content(product("X", "1", true)))
                .andExpect(status().isForbidden()).andExpect(content().json(csrfError, true));
        assertThat(jdbc.queryForObject("select active from client where id = ?", Boolean.class, client)).isTrue();
    }
}
