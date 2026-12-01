package ro.ulbs.p21.auth;

import java.nio.charset.StandardCharsets;
import ro.ulbs.p21.web.ApiException;

/**
 * D-067: o parolă setată din aplicație are cel puțin 12 caractere și cel mult 72 de octeți în UTF-8
 * (BCrypt nu folosește mai mult). Aceeași regulă e în frontend (users.ts).
 */
final class PasswordRule {

    static final int MIN_CHARS = 12;
    static final int MAX_BYTES = 72;

    private PasswordRule() {
    }

    /** Întoarce parola dacă respectă regula; altfel 422 VALIDATION cu câmpul dat. */
    static String check(String password, String field) {
        if (password == null
                || password.codePointCount(0, password.length()) < MIN_CHARS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw ApiException.invalid(field);
        }
        return password;
    }
}
