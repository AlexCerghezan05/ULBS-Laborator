package ro.ulbs.p21.invoices;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Date de test pentru API-ul de facturare (C-002): utilizatori logați, o serie CONTOR proprie
 * (contorul seriei Aa din seed nu se atinge) și un client. Parola se generează la fiecare rulare.
 */
final class InvoiceApiFixtures {

    static final String PASSWORD = UUID.randomUUID().toString();
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);
    static final String ART_319 =
            "Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.";

    private final JdbcTemplate jdbc;
    private final MockMvc mvc;

    InvoiceApiFixtures(JdbcTemplate jdbc, MockMvc mvc) {
        this.jdbc = jdbc;
        this.mvc = mvc;
    }

    static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Data de azi a firmei (Europe/Bucharest), ca în aplicație. */
    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Europe/Bucharest"));
    }

    String username(String role) {
        String username = unique("t-inv-" + role.toLowerCase() + "-");
        jdbc.update("insert into app_user (username, full_name, password_hash, role, active) values (?, ?, ?, ?, true)",
                username, "Test " + role, HASH, role);
        return username;
    }

    MockHttpSession session(String username) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getRequest().getSession(false);
    }

    MockHttpSession sessionFor(String role) throws Exception {
        return session(username(role));
    }

    long series() {
        return jdbc.queryForObject("insert into series (name, doc_type) values (?, 'FACTURA') returning id",
                Long.class, unique("T"));
    }

    String seriesName(long seriesId) {
        return jdbc.queryForObject("select name from series where id = ?", String.class, seriesId);
    }

    long client(String name) {
        return jdbc.queryForObject("""
                insert into client (client_type, name, cif, reg_com, address, city, county_code)
                values ('PFA', ?, '76543210', 'F32/123/2020', 'Str. Fictiva, Nr.2', 'Sibiu', 'RO-SB') returning id""",
                Long.class, name);
    }

    static String line(String quantity, String grossUnitPrice, String discount, String vatRateCode) {
        return """
                {"name":"Inchiriere masina 7 zile","unit":"1","quantity":"%s","grossUnitPrice":"%s",\
                "discountPercent":"%s","vatRateCode":"%s"}""".formatted(quantity, grossUnitPrice, discount, vatRateCode);
    }

    static String s1Line() {
        return line("1", "360.00", "0", "S21");
    }

    static String body(long seriesId, long clientId, LocalDate issueDate, LocalDate dueDate, List<String> lines) {
        return """
                {"seriesId":%d,"clientId":%d,"issueDate":"%s",%s"lines":[%s]}""".formatted(
                seriesId, clientId, issueDate, dueDate == null ? "" : "\"dueDate\":\"" + dueDate + "\",",
                lines.stream().collect(Collectors.joining(",")));
    }

    ResultActions issue(MockHttpSession session, String body) throws Exception {
        return mvc.perform(post("/api/invoices").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions preview(MockHttpSession session, String body) throws Exception {
        return mvc.perform(post("/api/invoices/preview").session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    int counter(long seriesId) {
        return jdbc.queryForObject("select coalesce(max(last_number), 0) from series_counter where series_id = ?",
                Integer.class, seriesId);
    }

    /** Curățenie după testele care fac commit: doar un superuser ocolește trigger-ele (PATTERN-002). */
    static void dropSeries(TransactionTemplate tx, JdbcTemplate jdbc, long seriesId) {
        tx.executeWithoutResult(s -> {
            jdbc.execute("set local session_replication_role = replica");
            String ids = "(select id from invoice where series_id = " + seriesId + ")";
            jdbc.update("delete from invoice_legal_note where invoice_id in " + ids);
            jdbc.update("delete from invoice_vat_summary where invoice_id in " + ids);
            jdbc.update("delete from invoice_line where invoice_id in " + ids);
            jdbc.update("delete from invoice where series_id = ?", seriesId);
            jdbc.update("delete from series_counter where series_id = ?", seriesId);
            jdbc.update("delete from series where id = ?", seriesId);
        });
    }
}
