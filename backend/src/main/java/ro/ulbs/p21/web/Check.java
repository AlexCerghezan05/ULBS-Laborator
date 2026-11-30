package ro.ulbs.p21.web;

import java.math.BigDecimal;

/**
 * Verificările de intrare, cu numele câmpului în eroare (422 VALIDATION, C-002). Limitele vin
 * din schemă (lungimea coloanelor, D-031: zecimalele), ca baza să nu primească o valoare pe care
 * ar refuza-o cu o eroare fără câmp.
 */
public final class Check {

    private Check() {
    }

    /** Text obligatoriu, fără spațiile de la capete, de cel mult max caractere. */
    public static String text(String value, int max, String field) {
        String t = optionalText(value, max, field);
        if (t == null) {
            throw ApiException.invalid(field);
        }
        return t;
    }

    /** Text opțional: gol înseamnă null. */
    public static String optionalText(String value, int max, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String t = value.strip();
        if (t.length() > max) {
            throw ApiException.invalid(field);
        }
        return t;
    }

    /** Un număr obligatoriu cu cel mult scale zecimale (zerourile de la coadă nu contează). */
    public static BigDecimal decimal(BigDecimal value, int scale, String field) {
        if (value == null || value.stripTrailingZeros().scale() > scale || value.abs().compareTo(new BigDecimal("1e12")) >= 0) {
            throw ApiException.invalid(field);
        }
        BigDecimal s = value.stripTrailingZeros();
        return s.scale() < 0 ? s.setScale(0) : s;
    }
}
