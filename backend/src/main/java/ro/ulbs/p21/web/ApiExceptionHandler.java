package ro.ulbs.p21.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ro.ulbs.p21.auth.ApiError;

/** Erorile din controllere în forma {"error":"COD"} (PATTERN-005, C-002). */
@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException e) {
        return e.key() == null
                ? ApiError.response(e.status(), e.code())
                : ApiError.response(e.status(), e.code(), e.key(), e.value());
    }

    /** JSON stricat sau o valoare de tip greșit în corp (de ex. o dată care nu e AAAA-LL-ZZ). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException e) {
        return ApiError.response(HttpStatus.BAD_REQUEST, "BAD_REQUEST");
    }

    /** Un parametru de tip greșit în adresă (de ex. from=30.11.2026): numele parametrului e câmpul. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> mismatch(MethodArgumentTypeMismatchException e) {
        return ApiError.response(HttpStatus.UNPROCESSABLE_CONTENT, "VALIDATION", "field", e.getName());
    }
}
