package ro.ulbs.p21.invoices;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * CSV pentru Excel-ul românesc (D-064): UTF-8 cu BOM, „;”, CRLF, zecimale cu virgulă, date
 * ZZ.LL.AAAA. Câmpurile cu ; " sau rând nou merg între ghilimele. Apărarea contra formulelor
 * (apostroful în față) e doar pentru celulele de text; numerele, inclusiv cele negative, rămân numere.
 */
final class Csv {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final StringBuilder out = new StringBuilder();

    /** Celulele: String (text), BigDecimal (sumă cu două zecimale), LocalDate; null = celulă goală. */
    Csv row(Object... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                out.append(';');
            }
            out.append(cell(cells[i]));
        }
        out.append("\r\n");
        return this;
    }

    Csv row(List<?> cells) {
        return row(cells.toArray());
    }

    byte[] bytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(BOM);
        bytes.writeBytes(out.toString().getBytes(StandardCharsets.UTF_8));
        return bytes.toByteArray();
    }

    static String number(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal n) {
            return number(n);
        }
        if (value instanceof LocalDate d) {
            return d.format(DATE);
        }
        return text(value.toString());
    }

    private static String text(String s) {
        String guarded = !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
        if (guarded.contains(";") || guarded.contains("\"") || guarded.contains("\n") || guarded.contains("\r")) {
            return "\"" + guarded.replace("\"", "\"\"") + "\"";
        }
        return guarded;
    }
}
