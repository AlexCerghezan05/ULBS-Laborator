package ro.ulbs.p21.invoices;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Mențiunile legale, automate și needitabile (D-015). Art. 319 alin. 29 apare pe orice factură
 * din seria cu contor, ca pe S1–S4 (planul din 30.11.2026); textul e cel de pe S1. TVA la
 * încasare vine din setările firmei, taxarea inversă din cotele liniilor. Scutirea (cota E) nu se
 * emite până la Q-034. Cursul de rezervă (D-008): textul din macheta DS-p21-invoice-form.
 */
final class LegalNotes {

    static final String ART_319 =
            "Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.";
    static final String VAT_ON_COLLECTION = "TVA la încasare";
    static final String REVERSE_CHARGE = "Taxare inversă.";

    private LegalNotes() {
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    static String fallbackRate(LocalDate rateDate) {
        return "Curs de rezervă: cursul BNR din " + rateDate.format(DAY) + ".";
    }

    /** fallbackRateDate: data cursului de rezervă, sau null. */
    static List<String> of(boolean vatOnCollection, List<String> vatCategoryCodes, LocalDate fallbackRateDate) {
        List<String> notes = new ArrayList<>();
        notes.add(ART_319);
        if (vatOnCollection) {
            notes.add(VAT_ON_COLLECTION);
        }
        if (vatCategoryCodes.contains("AE")) {
            notes.add(REVERSE_CHARGE);
        }
        if (fallbackRateDate != null) {
            notes.add(fallbackRate(fallbackRateDate));
        }
        return notes;
    }
}
