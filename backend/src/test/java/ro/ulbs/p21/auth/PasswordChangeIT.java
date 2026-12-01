package ro.ulbs.p21.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.auth.AuthFixtures.PASSWORD;
import static ro.ulbs.p21.auth.AuthFixtures.login;
import static ro.ulbs.p21.auth.AuthFixtures.session;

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

/** Schimbarea propriei parole (D-066, D-067, C-001), pentru oricare rol. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordChangeIT {

    private static final String NEW_PW = "parola-noua-de-test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions change(MockHttpSession s, String current, String next) throws Exception {
        return mvc.perform(post("/api/me/password").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    @Test
    void everyRoleCanChangeItsOwnPassword() throws Exception {
        for (String role : new String[] {"ADMIN", "OPERATOR", "CONTABIL"}) {
            String u = new AuthFixtures(jdbc).user(role);
            MockHttpSession s = session(mvc, u);
            change(s, PASSWORD, NEW_PW).andExpect(status().isNoContent());
            login(mvc, u, PASSWORD).andExpect(status().isUnauthorized());
            login(mvc, u, NEW_PW).andExpect(status().isOk());
        }
    }

    @Test
    void aWrongCurrentPasswordIsRefused() throws Exception {
        String u = new AuthFixtures(jdbc).user("OPERATOR");
        change(session(mvc, u), "gresita", NEW_PW).andExpect(status().isUnprocessableContent())
                .andExpect(content().json("{\"error\":\"WRONG_PASSWORD\",\"field\":\"currentPassword\"}", true));
        login(mvc, u, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aShortNewPasswordIsRefused() throws Exception {
        String u = new AuthFixtures(jdbc).user("CONTABIL");
        change(session(mvc, u), PASSWORD, "scurta").andExpect(status().isUnprocessableContent())
                .andExpect(content().json("{\"error\":\"VALIDATION\",\"field\":\"newPassword\"}", true));
        login(mvc, u, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void withoutSessionOrCsrfItIsRefused() throws Exception {
        mvc.perform(post("/api/me/password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"a\",\"newPassword\":\"" + NEW_PW + "\"}")).andExpect(status().isUnauthorized());
        String u = new AuthFixtures(jdbc).user("OPERATOR");
        mvc.perform(post("/api/me/password").session(session(mvc, u)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW_PW + "\"}"))
                .andExpect(status().isForbidden()).andExpect(content().json("{\"error\":\"CSRF\"}", true));
    }
}
