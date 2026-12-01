package ro.ulbs.p21.invoices;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

/**
 * Rapoartele ca XLSX (D-073), cu fastexcel (scris în stream): câte o foaie pe {@link ReportTable}. Antetul
 * e îngroșat și înghețat; lățimea coloanelor urmează textul; datele sunt celule de tip dată ZZ.LL.AAAA;
 * sumele, numere cu 2 zecimale și separator de mii (și cele negative). Textul e mereu șir, niciodată
 * formulă: formulele sunt doar totalurile, SUMIF pe monedă și SUM pentru totalul general în Lei.
 */
final class Xlsx {

    private static final String AMOUNT = "#,##0.00";
    private static final String DATE = "dd.mm.yyyy";
    private static final int MAX_WIDTH = 60;

    private Xlsx() {
    }

    /** Foile în ordinea dată (nume → tabel). */
    static byte[] write(Map<String, ReportTable> sheets) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            Workbook wb = new Workbook(out, "P21", "1.0");
            for (Map.Entry<String, ReportTable> e : sheets.entrySet()) {
                sheet(wb.newWorksheet(e.getKey()), e.getValue());
            }
            wb.finish();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static void sheet(Worksheet ws, ReportTable t) {
        int[] width = new int[t.head().size()];
        for (int c = 0; c < t.head().size(); c++) {
            ws.value(0, c, t.head().get(c));
            width[c] = t.head().get(c).length();
        }
        ws.range(0, 0, 0, t.head().size() - 1).style().bold().set();
        ws.freezePane(0, 1);

        int r = 1;
        for (List<Object> row : t.rows()) {
            for (int c = 0; c < row.size(); c++) {
                width[c] = Math.max(width[c], cell(ws, r, c, row.get(c)));
            }
            r++;
        }

        int first = 2;
        int last = t.rows().size() + 1;
        for (List<Object> total : t.computedTotals()) {
            String label = (String) total.get(0);
            for (int c = 0; c < total.size(); c++) {
                Object v = total.get(c);
                if (t.rows().isEmpty() || !(v instanceof BigDecimal)) {
                    width[c] = Math.max(width[c], cell(ws, r, c, v));
                } else {
                    // Lățimea ține cont de rezultatul formulei (aceeași sumă ca în CSV).
                    width[c] = Math.max(width[c], shown((BigDecimal) v));
                    if (label.equals(ReportTable.GENERAL)) {
                        formula(ws, r, c, "SUM(" + col(c) + first + ":" + col(c) + last + ")");
                    } else {
                        String currency = col(t.currencyCol());
                        formula(ws, r, c, "SUMIF($" + currency + "$" + first + ":$" + currency + "$" + last + ",\""
                                + total.get(t.currencyCol()) + "\"," + col(c) + first + ":" + col(c) + last + ")");
                    }
                }
            }
            r++;
        }
        for (int c = 0; c < width.length; c++) {
            ws.width(c, Math.min(width[c], MAX_WIDTH) + 2);
        }
    }

    /** Scrie o celulă de date și întoarce câte caractere are pe ecran. */
    private static int cell(Worksheet ws, int r, int c, Object v) {
        if (v instanceof BigDecimal n) {
            ws.value(r, c, n.setScale(2, RoundingMode.HALF_UP));
            ws.style(r, c).format(AMOUNT).set();
            return shown(n);
        }
        if (v instanceof LocalDate d) {
            ws.value(r, c, d);
            ws.style(r, c).format(DATE).set();
            return DATE.length();
        }
        if (v == null || v.toString().isEmpty()) {
            return 0;
        }
        ws.value(r, c, v.toString());
        return v.toString().length();
    }

    /** Câte caractere are suma pe ecran, cu separatorul de mii (-12.345,67 → 10). */
    private static int shown(BigDecimal n) {
        BigDecimal amount = n.setScale(2, RoundingMode.HALF_UP);
        String digits = amount.abs().toBigInteger().toString();
        return amount.toPlainString().length() + (digits.length() - 1) / 3;
    }

    private static void formula(Worksheet ws, int r, int c, String expression) {
        ws.formula(r, c, expression);
        ws.style(r, c).format(AMOUNT).set();
    }

    /** Litera coloanei (0 → A, 26 → AA). */
    static String col(int c) {
        StringBuilder s = new StringBuilder();
        for (int n = c + 1; n > 0; n = (n - 1) / 26) {
            s.insert(0, (char) ('A' + (n - 1) % 26));
        }
        return s.toString();
    }
}
