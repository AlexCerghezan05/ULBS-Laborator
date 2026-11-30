package ro.ulbs.p21.invoices;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import ro.ulbs.p21.invoices.InvoiceDtos.Party;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewLine;
import ro.ulbs.p21.invoices.InvoiceDtos.ViewVat;

/**
 * PDF-ul facturii sau al storno-ului (D-063), din datele copiate la emitere (D-027), după aspectul
 * facturii reale S1: antetul cu numărul și banda „TOTAL PLATĂ”, furnizorul și clientul, liniile,
 * totalurile pe cote, termenul de plată, „Întocmit de” (D-030), cursul și echivalentul în Lei la
 * EUR/USD (D-008, D-062) și mențiunile legale (D-015). Fontul Liberation Sans e încorporat ca subset,
 * deci diacriticele ies corect. Numerele cu punct și datele ZZ/LL/AAAA, ca în S1.
 */
final class InvoicePdf {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final float LEFT = 36;
    private static final float RIGHT = PDRectangle.A4.getWidth() - 36;
    private static final float MID = 300;
    private static final float TOP = PDRectangle.A4.getHeight() - 40;
    private static final float BOTTOM = 56;
    private static final Color TEXT = new Color(0x33, 0x33, 0x33);
    private static final Color MUTED = new Color(0x6B, 0x6B, 0x6B);
    private static final Color ACCENT = new Color(0x3D, 0x68, 0x84);
    private static final Color RULE = new Color(0xC8, 0xD2, 0xD9);
    private static final Color SHADE = new Color(0xF2, 0xF2, 0xF2);
    private static final byte[] REGULAR = font("LiberationSans-Regular.ttf");
    private static final byte[] BOLD = font("LiberationSans-Bold.ttf");

    /** Coloanele tabelului de linii: marginea din stânga a fiecăreia și marginea din dreapta a tabelului. */
    private static final float[] COL = {LEFT, 64, 290, 326, 372, 446, 500, RIGHT};

    private static final Map<String, String> COUNTIES = Map.ofEntries(
            Map.entry("RO-AB", "Alba"), Map.entry("RO-AR", "Arad"), Map.entry("RO-AG", "Argeș"), Map.entry("RO-BC", "Bacău"),
            Map.entry("RO-BH", "Bihor"), Map.entry("RO-BN", "Bistrița-Năsăud"), Map.entry("RO-BT", "Botoșani"),
            Map.entry("RO-BR", "Brăila"), Map.entry("RO-BV", "Brașov"), Map.entry("RO-B", "București"), Map.entry("RO-BZ", "Buzău"),
            Map.entry("RO-CL", "Călărași"), Map.entry("RO-CS", "Caraș-Severin"), Map.entry("RO-CJ", "Cluj"),
            Map.entry("RO-CT", "Constanța"), Map.entry("RO-CV", "Covasna"), Map.entry("RO-DB", "Dâmbovița"),
            Map.entry("RO-DJ", "Dolj"), Map.entry("RO-GL", "Galați"), Map.entry("RO-GR", "Giurgiu"), Map.entry("RO-GJ", "Gorj"),
            Map.entry("RO-HR", "Harghita"), Map.entry("RO-HD", "Hunedoara"), Map.entry("RO-IL", "Ialomița"), Map.entry("RO-IS", "Iași"),
            Map.entry("RO-IF", "Ilfov"), Map.entry("RO-MM", "Maramureș"), Map.entry("RO-MH", "Mehedinți"), Map.entry("RO-MS", "Mureș"),
            Map.entry("RO-NT", "Neamț"), Map.entry("RO-OT", "Olt"), Map.entry("RO-PH", "Prahova"), Map.entry("RO-SJ", "Sălaj"),
            Map.entry("RO-SM", "Satu Mare"), Map.entry("RO-SB", "Sibiu"), Map.entry("RO-SV", "Suceava"),
            Map.entry("RO-TR", "Teleorman"), Map.entry("RO-TM", "Timiș"), Map.entry("RO-TL", "Tulcea"), Map.entry("RO-VL", "Vâlcea"),
            Map.entry("RO-VS", "Vaslui"), Map.entry("RO-VN", "Vrancea"));

    private InvoicePdf() {
    }

    private static byte[] font(String name) {
        try (InputStream in = InvoicePdf.class.getResourceAsStream("/fonts/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Lipsește fontul " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** originalIssueDate: data facturii stornate, doar pe un storno. */
    static byte[] write(View v, LocalDate originalIssueDate) {
        try (PDDocument doc = new PDDocument()) {
            new Writer(doc, v, originalIssueDate).write();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String amount(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** Cantitatea și prețul unitar: fără zerouri inutile, dar prețul cu cel puțin două zecimale. */
    static String quantity(BigDecimal value) {
        BigDecimal v = value.stripTrailingZeros();
        return (v.scale() < 0 ? v.setScale(0) : v).toPlainString();
    }

    static String unitPrice(BigDecimal value) {
        BigDecimal v = value.stripTrailingZeros();
        return (v.scale() < 2 ? v.setScale(2) : v).toPlainString();
    }

    static String percent(BigDecimal value) {
        return quantity(value) + "%";
    }

    static String address(Party p) {
        String city = p.city() == null ? "" : p.city().matches("SECTOR[1-6]") ? "Sector " + p.city().substring(6) : p.city();
        String county = COUNTIES.getOrDefault(p.countyCode(), p.countyCode());
        return List.of(p.address() == null ? "" : p.address(), city, "Jud.: " + county).stream()
                .filter(s -> !s.isBlank()).collect(Collectors.joining(", "));
    }

    /** Desenul, pagină cu pagină: y coboară de sus în jos; un rând care nu mai încape începe o pagină nouă. */
    private static final class Writer {

        private final PDDocument doc;
        private final View v;
        private final LocalDate originalIssueDate;
        private final PDFont regular;
        private final PDFont bold;
        private final String currencyLabel;
        private final Map<PDFont, Map<Integer, Boolean>> glyphs = new HashMap<>();
        private PDPageContentStream cs;
        private float y;

        Writer(PDDocument doc, View v, LocalDate originalIssueDate) throws IOException {
            this.doc = doc;
            this.v = v;
            this.originalIssueDate = originalIssueDate;
            this.regular = PDType0Font.load(doc, new java.io.ByteArrayInputStream(REGULAR), true);
            this.bold = PDType0Font.load(doc, new java.io.ByteArrayInputStream(BOLD), true);
            this.currencyLabel = "RON".equals(v.currency()) ? "Lei" : v.currency();
        }

        void write() throws IOException {
            newPage();
            header();
            parties();
            tableHeader();
            for (ViewLine l : v.lines()) {
                line(l);
            }
            totals();
            notes();
            cs.close();
            pageNumbers();
        }

        private void newPage() throws IOException {
            if (cs != null) {
                cs.close();
            }
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            cs = new PDPageContentStream(doc, page);
            y = TOP;
        }

        /** Pagină nouă dacă următorul bloc (de înălțimea dată) nu mai încape. */
        private boolean ensure(float height) throws IOException {
            if (y - height >= BOTTOM) {
                return false;
            }
            newPage();
            return true;
        }

        // ---------- Text ----------

        /** Textul fără caracterele pe care fontul nu le are (le înlocuiește cu „?”), pe un singur rând. */
        private String clean(PDFont font, String s) {
            if (s == null) {
                return "";
            }
            Map<Integer, Boolean> known = glyphs.computeIfAbsent(font, f -> new HashMap<>());
            StringBuilder out = new StringBuilder();
            s.codePoints().forEach(cp -> {
                if (Character.isWhitespace(cp) || Character.isISOControl(cp)) {
                    out.append(' ');
                    return;
                }
                boolean ok = known.computeIfAbsent(cp, c -> {
                    try {
                        font.encode(new String(Character.toChars(c)));
                        return true;
                    } catch (IOException | IllegalArgumentException e) {
                        return false;
                    }
                });
                out.append(ok ? new String(Character.toChars(cp)) : "?");
            });
            return out.toString();
        }

        private float width(PDFont font, float size, String s) throws IOException {
            return font.getStringWidth(clean(font, s)) / 1000 * size;
        }

        private void text(PDFont font, float size, Color color, float x, float baseline, String s) throws IOException {
            cs.beginText();
            cs.setFont(font, size);
            cs.setNonStrokingColor(color);
            cs.newLineAtOffset(x, baseline);
            cs.showText(clean(font, s));
            cs.endText();
        }

        private void textRight(PDFont font, float size, Color color, float right, float baseline, String s) throws IOException {
            text(font, size, color, right - width(font, size, s), baseline, s);
        }

        /** Rupe textul pe cuvinte în rânduri de cel mult maxWidth; un cuvânt prea lung se rupe pe litere. */
        private List<String> wrap(PDFont font, float size, String s, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (String word : words(clean(font, s))) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (width(font, size, candidate) <= maxWidth) {
                    current.setLength(0);
                    current.append(candidate);
                    continue;
                }
                if (!current.isEmpty()) {
                    lines.add(current.toString());
                    current.setLength(0);
                }
                while (width(font, size, word) > maxWidth) {
                    int cut = word.length() - 1;
                    while (cut > 1 && width(font, size, word.substring(0, cut)) > maxWidth) {
                        cut--;
                    }
                    lines.add(word.substring(0, cut));
                    word = word.substring(cut);
                }
                current.append(word);
            }
            if (!current.isEmpty() || lines.isEmpty()) {
                lines.add(current.toString());
            }
            return lines;
        }

        /** Cuvintele; o etichetă terminată în „:” (CIF:, Jud.:) rămâne lipită de cuvântul următor. */
        private static List<String> words(String s) {
            List<String> out = new ArrayList<>();
            for (String w : s.trim().split(" +")) {
                int last = out.size() - 1;
                if (last >= 0 && out.get(last).endsWith(":") && !out.get(last).contains(" ")) {
                    out.set(last, out.get(last) + " " + w);
                } else {
                    out.add(w);
                }
            }
            return out;
        }

        /** Un paragraf rupt pe rânduri, de la y în jos; întoarce înălțimea folosită. */
        private float paragraph(PDFont font, float size, Color color, float x, float top, float maxWidth, String s) throws IOException {
            float leading = size * 1.25f;
            float baseline = top - size;
            for (String l : wrap(font, size, s, maxWidth)) {
                text(font, size, color, x, baseline, l);
                baseline -= leading;
            }
            return top - baseline - size;
        }

        private void rule(float x1, float x2, float at, Color color, float thickness) throws IOException {
            cs.setStrokingColor(color);
            cs.setLineWidth(thickness);
            cs.moveTo(x1, at);
            cs.lineTo(x2, at);
            cs.stroke();
        }

        private void fill(float x, float bottom, float w, float h, Color color) throws IOException {
            cs.setNonStrokingColor(color);
            cs.addRect(x, bottom, w, h);
            cs.fill();
        }

        // ---------- Blocuri ----------

        private void header() throws IOException {
            text(bold, 26, TEXT, MID, y - 26, "FACTURĂ");
            textRight(bold, 16, TEXT, RIGHT, y - 26, v.number());
            y -= 44;
            text(regular, 9, TEXT, MID, y, "Data emiterii: " + v.issueDate().format(DATE));
            String rates = v.vatSummary().stream().map(r -> percent(r.vatPercent())).distinct().collect(Collectors.joining(", "));
            textRight(regular, 9, MUTED, RIGHT, y, "Cota TVA: " + rates);
            if (!"RON".equals(v.currency())) {
                y -= 13;
                text(regular, 9, TEXT, MID, y, "Moneda: " + v.currency());
            }
            if (v.originalInvoice() != null) {
                y -= 13;
                text(regular, 9, TEXT, MID, y, "Stornează factura " + v.originalInvoice().number()
                        + (originalIssueDate == null ? "" : " din " + originalIssueDate.format(DATE)));
            }
            y -= 14;
            fill(MID, y - 28, RIGHT - MID, 28, ACCENT);
            text(bold, 11, Color.WHITE, MID + 12, y - 18, "TOTAL PLATĂ");
            textRight(bold, 14, Color.WHITE, RIGHT - 12, y - 19, amount(v.total()) + " " + currencyLabel);
            y -= 52;
        }

        private void parties() throws IOException {
            float top = y;
            float left = party("Furnizor", v.supplier(), LEFT, MID - LEFT - 24, top);
            float right = party("Client", v.client(), MID, RIGHT - MID, top);
            y = Math.min(left, right) - 22;
        }

        /** Un bloc Furnizor / Client; întoarce y-ul de sub el. */
        private float party(String title, Party p, float x, float w, float top) throws IOException {
            float at = top;
            text(bold, 8, MUTED, x, at - 8, title);
            rule(x, x + Math.min(w, 150), at - 13, ACCENT, 0.6f);
            at -= 22;
            at -= paragraph(bold, 11, TEXT, x, at, w, p.name()) + 4;
            List<String> rows = new ArrayList<>();
            if (p.cif() != null && !p.cif().isBlank()) {
                rows.add("CIF: " + p.cif());
            }
            if (p.cnp() != null && !p.cnp().isBlank()) {
                rows.add("CNP: " + p.cnp());
            }
            if (p.regCom() != null && !p.regCom().isBlank()) {
                rows.add("Reg. com.: " + p.regCom());
            }
            rows.add("Adresa: " + address(p));
            if (p.iban() != null && !p.iban().isBlank()) {
                rows.add("IBAN: " + p.iban());
            }
            if (p.bank() != null && !p.bank().isBlank()) {
                rows.add("Banca: " + p.bank());
            }
            for (String r : rows) {
                at -= paragraph(regular, 9, TEXT, x, at, w, r) + 2;
            }
            return at;
        }

        private void tableHeader() throws IOException {
            ensure(80);
            String cur = "-" + currencyLabel + "-";
            rule(LEFT, RIGHT, y, ACCENT, 0.8f);
            float b1 = y - 12;
            float b2 = y - 22;
            text(bold, 8, TEXT, COL[0] + 4, b1, "Nr.");
            text(bold, 8, TEXT, COL[0] + 4, b2, "crt");
            text(bold, 8, TEXT, COL[1], b1 - 5, "Denumirea produselor sau a serviciilor");
            text(bold, 8, TEXT, COL[2], b1 - 5, "U.M.");
            textRight(bold, 8, TEXT, COL[4] - 6, b1 - 5, "Cant.");
            textRight(bold, 8, TEXT, COL[5] - 6, b1, "Preț unitar");
            textRight(bold, 7, TEXT, COL[5] - 6, b2, "(fără TVA) " + cur);
            textRight(bold, 8, TEXT, COL[6] - 6, b1, "Valoarea");
            textRight(bold, 7, TEXT, COL[6] - 6, b2, cur);
            textRight(bold, 8, TEXT, COL[7] - 4, b1, "Valoarea TVA");
            textRight(bold, 7, TEXT, COL[7] - 4, b2, cur);
            y -= 30;
            rule(LEFT, RIGHT, y, ACCENT, 0.8f);
        }

        private void line(ViewLine l) throws IOException {
            List<String> name = wrap(regular, 9, l.name(), COL[2] - COL[1] - 8);
            boolean discount = l.discountPercent() != null && l.discountPercent().signum() != 0;
            float height = 10 + name.size() * 11.5f + (discount ? 11 : 0);
            if (ensure(height)) {
                tableHeader();
            }
            float baseline = y - 15;
            text(regular, 9, TEXT, COL[0] + 6, baseline, String.valueOf(l.position()));
            float nb = baseline;
            for (String part : name) {
                text(regular, 9, TEXT, COL[1], nb, part);
                nb -= 11.5f;
            }
            if (discount) {
                text(regular, 8, MUTED, COL[1], nb, "Discount " + percent(l.discountPercent()));
            }
            text(regular, 9, TEXT, COL[2], baseline, l.unit());
            textRight(regular, 9, TEXT, COL[4] - 6, baseline, quantity(l.quantity()));
            textRight(regular, 9, TEXT, COL[5] - 6, baseline, unitPrice(l.unitPrice()));
            textRight(regular, 9, TEXT, COL[6] - 6, baseline, amount(l.netAmount()));
            textRight(regular, 9, TEXT, COL[7] - 4, baseline, amount(l.vatAmount()));
            y -= height;
            rule(LEFT, RIGHT, y, RULE, 0.5f);
        }

        private void totals() throws IOException {
            List<ViewVat> vat = v.vatSummary();
            boolean multiple = vat.size() > 1;
            boolean currency = v.exchangeRate() != null;
            ensure(70 + (multiple ? vat.size() * 18 : 0) + (currency ? 40 : 0));
            y -= 8;
            if (v.issuedBy() != null) {
                text(regular, 9, TEXT, LEFT, y - 16, "Întocmit de: " + v.issuedBy());
            }
            if (multiple) {
                for (ViewVat r : vat) {
                    totalRow(regular, "Cota " + percent(r.vatPercent()), r.taxableAmount(), r.vatAmount(), false);
                }
            }
            totalRow(regular, "Total", v.netTotal(), v.vatTotal(), true);
            y -= 22;
            text(regular, 11, ACCENT, MID, y, "TOTAL PLATĂ");
            textRight(bold, 14, TEXT, RIGHT - 4, y, amount(v.total()) + " " + currencyLabel);
            y -= 14;
            textRight(regular, 9, TEXT, RIGHT - 4, y, "Termen plată: " + v.dueDate().format(DATE));
            if (currency) {
                var rate = v.exchangeRate();
                y -= 20;
                text(regular, 9, TEXT, MID, y, "Curs BNR: 1 " + rate.currency() + " = " + rate.rate().stripTrailingZeros().toPlainString()
                        + " Lei, din " + rate.rateDate().format(DATE) + (rate.fallback() ? " (curs de rezervă)" : ""));
                y -= 13;
                text(regular, 9, TEXT, MID, y, "Echivalent în Lei: fără TVA " + amount(v.netTotalRon()) + ", TVA "
                        + amount(v.vatTotalRon()));
                y -= 13;
                text(bold, 9, TEXT, MID, y, "Total în Lei: " + amount(v.totalRon()) + " Lei");
            }
            y -= 30;
        }

        private void totalRow(PDFont font, String label, BigDecimal net, BigDecimal vat, boolean shaded) throws IOException {
            if (shaded) {
                fill(MID, y - 24, RIGHT - MID, 24, SHADE);
            }
            text(font, 10, TEXT, MID + 12, y - 16, label);
            textRight(font, 10, TEXT, COL[6] - 6, y - 16, amount(net));
            textRight(font, 10, TEXT, COL[7] - 4, y - 16, amount(vat));
            y -= shaded ? 24 : 18;
        }

        private void notes() throws IOException {
            for (String note : v.legalNotes()) {
                float h = wrap(regular, 7.5f, note, RIGHT - LEFT).size() * 9.5f + 4;
                ensure(h);
                y -= paragraph(regular, 7.5f, MUTED, LEFT, y, RIGHT - LEFT, note) + 4;
            }
        }

        /** „Pagina i din n” în subsol, doar când factura are mai multe pagini. */
        private void pageNumbers() throws IOException {
            int n = doc.getNumberOfPages();
            if (n < 2) {
                return;
            }
            for (int i = 0; i < n; i++) {
                try (PDPageContentStream footer = new PDPageContentStream(doc, doc.getPage(i), PDPageContentStream.AppendMode.APPEND, true)) {
                    cs = footer;
                    textRight(regular, 8, MUTED, RIGHT, 30, v.number() + " · Pagina " + (i + 1) + " din " + n);
                }
            }
        }
    }
}
