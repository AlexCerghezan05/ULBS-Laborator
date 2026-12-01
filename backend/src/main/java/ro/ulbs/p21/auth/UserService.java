package ro.ulbs.p21.auth;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Conturile, gestionate de Admin (D-066): creare, dezactivare și reactivare, rol, deblocare (D-065),
 * plus schimbarea propriei parole (D-067). Conturile nu se șterg. Regula „cel puțin un Admin activ”
 * se verifică sub lock pe rândurile Admin-ilor activi, ca două schimbări simultane să nu o ocolească.
 */
@Service
class UserService {

    /** Un rând din GET /api/users. lockedUntil doar cât blocarea e în vigoare; parola nu apare. */
    record UserRow(long id, String username, String fullName, String role, boolean active,
                   OffsetDateTime lastLoginAt, OffsetDateTime lockedUntil) {
    }

    /** Același format ca în D-046 (conturile din producție). */
    static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    static final Set<String> ROLES = Set.of("ADMIN", "OPERATOR", "CONTABIL");

    private static final String SELECT = """
            select id, username, full_name, role, active, last_login_at,
                   case when locked_until > now() then locked_until end as locked_until
            from app_user""";

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    UserService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    List<UserRow> list() {
        return jdbc.query(SELECT + " order by lower(username), id", new DataClassRowMapper<>(UserRow.class));
    }

    UserRow get(long id) {
        return jdbc.query(SELECT + " where id = ?", new DataClassRowMapper<>(UserRow.class), id).stream()
                .findFirst().orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    @Transactional
    UserRow create(String username, String fullName, String role, String password) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw ApiException.invalid("username");
        }
        String name = Check.text(fullName, 200, "fullName");
        String r = role(role);
        String hash = encoder.encode(PasswordRule.check(password, "password"));
        Boolean taken = jdbc.queryForObject("select exists (select 1 from app_user where lower(username) = lower(?))",
                Boolean.class, username);
        if (Boolean.TRUE.equals(taken)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN");
        }
        try {
            Long id = jdbc.queryForObject("insert into app_user (username, full_name, password_hash, role) values (?, ?, ?, ?) returning id",
                    Long.class, username, name, hash, r);
            return get(id);
        } catch (DuplicateKeyException e) {
            // Două creări simultane cu același nume: indexul unic pe lower(username) (V14) decide.
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN");
        }
    }

    @Transactional
    UserRow deactivate(long id, long currentUserId) {
        if (id == currentUserId) {
            throw new ApiException(HttpStatus.CONFLICT, "SELF_CHANGE");
        }
        List<Long> admins = lockActiveAdmins();
        lockExisting(id);
        if (admins.contains(id) && admins.size() == 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN");
        }
        jdbc.update("update app_user set active = false where id = ?", id);
        return get(id);
    }

    @Transactional
    UserRow activate(long id) {
        lockExisting(id);
        jdbc.update("update app_user set active = true where id = ?", id);
        return get(id);
    }

    @Transactional
    UserRow changeRole(long id, String role, long currentUserId) {
        String r = role(role);
        if (id == currentUserId) {
            throw new ApiException(HttpStatus.CONFLICT, "SELF_CHANGE");
        }
        List<Long> admins = lockActiveAdmins();
        lockExisting(id);
        if (!r.equals("ADMIN") && admins.contains(id) && admins.size() == 1) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN");
        }
        jdbc.update("update app_user set role = ? where id = ?", r, id);
        return get(id);
    }

    /** D-065: Admin-ul ridică blocarea; numărătoarea începe de la zero. */
    @Transactional
    UserRow unlock(long id) {
        lockExisting(id);
        jdbc.update("update app_user set locked_until = null, failed_login_count = 0 where id = ?", id);
        return get(id);
    }

    /** D-067: parola actuală întâi, apoi regula pentru cea nouă; se salvează doar hash-ul. */
    @Transactional
    void changeOwnPassword(long userId, String currentPassword, String newPassword) {
        String hash = jdbc.queryForList("select password_hash from app_user where id = ? for update", String.class, userId)
                .stream().findFirst().orElse(null);
        if (hash == null || currentPassword == null || !encoder.matches(currentPassword, hash)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WRONG_PASSWORD", "field", "currentPassword");
        }
        String next = PasswordRule.check(newPassword, "newPassword");
        jdbc.update("update app_user set password_hash = ? where id = ?", encoder.encode(next), userId);
    }

    private static String role(String role) {
        if (role == null || !ROLES.contains(role)) {
            throw ApiException.invalid("role");
        }
        return role;
    }

    /** Rândurile Admin-ilor activi, blocate până la commit (D-066), în ordinea id-ului. */
    private List<Long> lockActiveAdmins() {
        return jdbc.queryForList("select id from app_user where role = 'ADMIN' and active order by id for update", Long.class);
    }

    private void lockExisting(long id) {
        if (jdbc.queryForList("select id from app_user where id = ? for update", Long.class, id).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }
}
