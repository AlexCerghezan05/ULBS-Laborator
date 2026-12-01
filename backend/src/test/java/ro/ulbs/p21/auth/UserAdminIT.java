package ro.ulbs.p21.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.auth.AuthFixtures.PASSWORD;
import static ro.ulbs.p21.auth.AuthFixtures.login;
import static ro.ulbs.p21.auth.AuthFixtures.session;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ecranul Utilizatori (D-066, D-067, D-065, C-001): crearea, numele duplicat, regula de parolă,
 * dezactivarea și reactivarea, rolul, deblocarea, ultimul Admin, drepturile și CSRF.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserAdminIT {

    private static final String GOOD_PW = "parola-noua-12";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private AuthFixtures fx;
    private String admin;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        fx = new AuthFixtures(jdbc);
        admin = fx.user("ADMIN");
        adminSession = session(mvc, admin);
    }

    private static String newUser(String username, String fullName, String role, String password) {
        return "{\"username\":\"" + username + "\",\"fullName\":\"" + fullName + "\",\"role\":\"" + role
                + "\",\"password\":\"" + password + "\"}";
    }

    private static String unique() {
        return "u." + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/api/users").session(adminSession).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long id(String username) {
        return jdbc.queryForObject("select id from app_user where username = ?", Long.class, username);
    }

    private ResultActions action(String username, String what) throws Exception {
        return mvc.perform(post("/api/users/" + id(username) + "/" + what).session(adminSession).with(csrf()));
    }

    private ResultActions role(String username, String role) throws Exception {
        return mvc.perform(put("/api/users/" + id(username) + "/role").session(adminSession).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"" + role + "\"}"));
    }

    /** Lasă un singur Admin activ: cel din test. */
    private void onlyThisAdmin() {
        jdbc.update("update app_user set active = false where role = 'ADMIN' and username <> ?", admin);
    }

    @Test
    void createsAnAccountWithABcryptHashAndNeverReturnsThePassword() throws Exception {
        String u = unique();
        create(newUser(u, "Elena Vasile", "CONTABIL", GOOD_PW))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/users/" + id(u)))
                .andExpect(jsonPath("$.username").value(u))
                .andExpect(jsonPath("$.fullName").value("Elena Vasile"))
                .andExpect(jsonPath("$.role").value("CONTABIL"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.lastLoginAt").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        String hash = jdbc.queryForObject("select password_hash from app_user where username = ?", String.class, u);
        assertThat(hash).startsWith("$2").isNotEqualTo(GOOD_PW);
        assertThat(new BCryptPasswordEncoder().matches(GOOD_PW, hash)).isTrue();
        login(mvc, u, GOOD_PW).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CONTABIL"));
    }

    @Test
    void theListShowsTheAccountsWithoutPasswords() throws Exception {
        mvc.perform(get("/api/users").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.username == '" + admin + "')].role").value("ADMIN"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("$2"))));
    }

    @Test
    void aSuccessfulLoginRecordsTheLastLogin() throws Exception {
        String u = fx.user("OPERATOR");
        login(mvc, u, "gresita").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select last_login_at from app_user where username = ?", Object.class, u)).isNull();
        login(mvc, u, PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select last_login_at is not null from app_user where username = ?", Boolean.class, u)).isTrue();
        mvc.perform(get("/api/users").session(adminSession))
                .andExpect(jsonPath("$[?(@.username == '" + u + "')].lastLoginAt").isNotEmpty());
    }

    @Test
    void aDuplicateUsernameIsRefusedIgnoringCase() throws Exception {
        String u = unique();
        create(newUser(u, "Unu", "OPERATOR", GOOD_PW)).andExpect(status().isCreated());
        create(newUser(u, "Doi", "OPERATOR", GOOD_PW))
                .andExpect(status().isConflict()).andExpect(content().json("{\"error\":\"USERNAME_TAKEN\"}", true));
        create(newUser(u.toUpperCase(), "Trei", "OPERATOR", GOOD_PW))
                .andExpect(status().isConflict()).andExpect(content().json("{\"error\":\"USERNAME_TAKEN\"}", true));
    }

    @Test
    void aPasswordShorterThan12CharactersIsRefused() throws Exception {
        create(newUser(unique(), "Scurt", "OPERATOR", "12345678901"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"password\"}", true));
        create(newUser(unique(), "Exact", "OPERATOR", "123456789012")).andExpect(status().isCreated());
    }

    @Test
    void aPasswordLongerThan72BytesIsRefused() throws Exception {
        create(newUser(unique(), "Lung", "OPERATOR", "ă".repeat(37)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"password\"}", true));
        create(newUser(unique(), "Lung", "OPERATOR", "a".repeat(72))).andExpect(status().isCreated());
    }

    @Test
    void invalidFieldsAreNamed() throws Exception {
        create(newUser("cu spatiu", "X", "OPERATOR", GOOD_PW))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"username\"}", true));
        create(newUser(unique(), " ", "OPERATOR", GOOD_PW))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"fullName\"}", true));
        create(newUser(unique(), "X", "SEF", GOOD_PW))
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"role\"}", true));
    }

    @Test
    void aDeactivatedAccountCannotLogInAndLosesItsSession() throws Exception {
        String u = fx.user("OPERATOR");
        MockHttpSession userSession = session(mvc, u);
        action(u, "deactivate").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/me").session(userSession)).andExpect(status().isUnauthorized());
        login(mvc, u, PASSWORD).andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"ACCOUNT_DISABLED\"}", true));
        action(u, "activate").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        login(mvc, u, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void theAdminCannotDeactivateOrChangeTheRoleOfTheirOwnAccount() throws Exception {
        action(admin, "deactivate").andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"SELF_CHANGE\"}", true));
        role(admin, "OPERATOR").andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"SELF_CHANGE\"}", true));
    }

    @Test
    void theLastActiveAdminIsProtected() throws Exception {
        String other = fx.user("ADMIN");
        onlyThisAdmin();
        // Celălalt Admin e inactiv: singurul Admin activ e cel din test. Facem activ doar pe „other”
        // și scoatem drepturile celui din test direct în bază (sesiunea lui rămâne Admin, D-042).
        jdbc.update("update app_user set active = true where username = ?", other);
        jdbc.update("update app_user set role = 'OPERATOR' where username = ?", admin);
        action(other, "deactivate").andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"LAST_ADMIN\"}", true));
        role(other, "CONTABIL").andExpect(status().isConflict())
                .andExpect(content().json("{\"error\":\"LAST_ADMIN\"}", true));
        assertThat(jdbc.queryForObject("select active and role = 'ADMIN' from app_user where username = ?", Boolean.class, other)).isTrue();
    }

    @Test
    void anotherAdminCanBeDeactivatedWhileOneRemains() throws Exception {
        String other = fx.user("ADMIN");
        onlyThisAdmin();
        jdbc.update("update app_user set active = true where username = ?", other);
        action(other, "deactivate").andExpect(status().isOk());
        role(other, "OPERATOR").andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    void aRoleChangeAppliesAtTheNextLogin() throws Exception {
        String u = fx.user("OPERATOR");
        MockHttpSession open = session(mvc, u);
        role(u, "CONTABIL").andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CONTABIL"));
        mvc.perform(get("/api/me").session(open)).andExpect(jsonPath("$.role").value("OPERATOR"));
        login(mvc, u, PASSWORD).andExpect(jsonPath("$.role").value("CONTABIL"));
        role(u, "SEF").andExpect(status().isUnprocessableContent())
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"role\"}", true));
    }

    @Test
    void aNewAccountIsLockedAfterFiveWrongAttemptsAndTheAdminCanUnlockIt() throws Exception {
        String u = unique();
        create(newUser(u, "Nou", "OPERATOR", GOOD_PW)).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            login(mvc, u, "gresita").andExpect(status().isUnauthorized());
        }
        login(mvc, u, GOOD_PW).andExpect(status().isTooManyRequests());
        mvc.perform(get("/api/users").session(adminSession))
                .andExpect(jsonPath("$[?(@.username == '" + u + "')].lockedUntil").isNotEmpty());
        action(u, "unlock").andExpect(status().isOk()).andExpect(jsonPath("$.lockedUntil").doesNotExist());
        login(mvc, u, GOOD_PW).andExpect(status().isOk());
    }

    @Test
    void anUnknownAccountIs404() throws Exception {
        mvc.perform(post("/api/users/999999999/deactivate").session(adminSession).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(content().json("{\"error\":\"NOT_FOUND\"}", true));
    }

    @Test
    void onlyTheAdminCanUseTheUserRoutes() throws Exception {
        long target = id(fx.user("OPERATOR"));
        for (String r : new String[] {"OPERATOR", "CONTABIL"}) {
            MockHttpSession s = session(mvc, fx.user(r));
            mvc.perform(get("/api/users").session(s)).andExpect(status().isForbidden())
                    .andExpect(content().json("{\"error\":\"FORBIDDEN\"}", true));
            mvc.perform(post("/api/users").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(newUser(unique(), "X", "ADMIN", GOOD_PW))).andExpect(status().isForbidden());
            for (String a : new String[] {"deactivate", "activate", "unlock"}) {
                mvc.perform(post("/api/users/" + target + "/" + a).session(s).with(csrf())).andExpect(status().isForbidden());
            }
            mvc.perform(put("/api/users/" + target + "/role").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"role\":\"ADMIN\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void writesWithoutCsrfAreRefused() throws Exception {
        String u = fx.user("OPERATOR");
        mvc.perform(post("/api/users").session(adminSession).contentType(MediaType.APPLICATION_JSON)
                        .content(newUser(unique(), "X", "OPERATOR", GOOD_PW)))
                .andExpect(status().isForbidden()).andExpect(content().json("{\"error\":\"CSRF\"}", true));
        mvc.perform(post("/api/users/" + id(u) + "/deactivate").session(adminSession))
                .andExpect(status().isForbidden()).andExpect(content().json("{\"error\":\"CSRF\"}", true));
        mvc.perform(put("/api/users/" + id(u) + "/role").session(adminSession).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CONTABIL\"}"))
                .andExpect(status().isForbidden()).andExpect(content().json("{\"error\":\"CSRF\"}", true));
    }
}
