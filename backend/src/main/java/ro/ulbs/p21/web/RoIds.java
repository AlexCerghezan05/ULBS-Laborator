package ro.ulbs.p21.web;

import java.util.regex.Pattern;

/**
 * Cifra de control a identificatorilor românești (D-069): CIF-ul (2–10 cifre, cu sau fără RO,
 * cheia 753217532) și CNP-ul (13 cifre, cheia 279146358279). Aceeași regulă e în frontend
 * (frontend/src/clients.ts).
 */
public final class RoIds {

    private static final Pattern CIF = Pattern.compile("^(RO)?[0-9]{2,10}$");
    private static final Pattern CNP = Pattern.compile("^[0-9]{13}$");
    private static final String CIF_KEY = "753217532";
    private static final String CNP_KEY = "279146358279";
    /** Convenția ANAF pentru persoana fizică fără CNP (D-019); acceptată explicit (D-069). */
    public static final String NO_CNP = "0000000000000";

    private RoIds() {
    }

    /** CIF-ul deja normalizat (fără spații, RO cu majuscule). */
    public static boolean validCif(String cif) {
        if (cif == null || !CIF.matcher(cif).matches()) {
            return false;
        }
        String digits = cif.startsWith("RO") ? cif.substring(2) : cif;
        String base = "0".repeat(10 - digits.length()) + digits.substring(0, digits.length() - 1);
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += (base.charAt(i) - '0') * (CIF_KEY.charAt(i) - '0');
        }
        return sum * 10 % 11 % 10 == digits.charAt(digits.length() - 1) - '0';
    }

    public static boolean validCnp(String cnp) {
        if (cnp == null || !CNP.matcher(cnp).matches()) {
            return false;
        }
        if (NO_CNP.equals(cnp)) {
            return true;
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (cnp.charAt(i) - '0') * (CNP_KEY.charAt(i) - '0');
        }
        int control = sum % 11 == 10 ? 1 : sum % 11;
        return control == cnp.charAt(12) - '0';
    }
}
