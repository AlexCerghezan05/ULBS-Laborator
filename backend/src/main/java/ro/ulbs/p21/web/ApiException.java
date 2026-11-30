package ro.ulbs.p21.web;

import org.springframework.http.HttpStatus;

/**
 * O eroare pe care frontend-ul o tratează după cod (PATTERN-005, C-002). Opțional cu un câmp în
 * plus: „field” la VALIDATION (calea câmpului, de ex. lines[0].quantity), „vatRateCode” la
 * VAT_ROUNDING_TOLERANCE.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String key;
    private final String value;

    public ApiException(HttpStatus status, String code, String key, String value) {
        super(code + (key == null ? "" : " " + key + "=" + value));
        this.status = status;
        this.code = code;
        this.key = key;
        this.value = value;
    }

    public ApiException(HttpStatus status, String code) {
        this(status, code, null, null);
    }

    /** 422 {"error":"VALIDATION","field":"<câmp>"}. */
    public static ApiException invalid(String field) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VALIDATION", "field", field);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String key() {
        return key;
    }

    public String value() {
        return value;
    }
}
