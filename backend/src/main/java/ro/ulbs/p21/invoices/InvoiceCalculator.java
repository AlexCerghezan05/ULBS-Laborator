package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Regula de rotunjire GROSS, pe linie (D-052), pornind de la prețul cu TVA:
 * <ul>
 *   <li>valoarea cu TVA = cantitate × preț cu TVA × (1 − discount/100), rotunjită la 2 zecimale;</li>
 *   <li>netul = valoarea cu TVA / (1 + cotă), rotunjit la 2 zecimale;</li>
 *   <li>TVA-ul = valoarea cu TVA − netul.</li>
 * </ul>
 * Rotunjirea e half-up, departe de zero (RoundingMode.HALF_UP), deci și pe liniile de reducere.
 * Pe cote: baza = Σ neturi, TVA = Σ TVA pe linii; BR-CO-17 cere |Σ TVA − bază × cotă| &lt; 1,00.
 * Fără I/O: aceeași clasă calculează previzualizarea și emiterea.
 */
public final class InvoiceCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal BR_CO_17_TOLERANCE = BigDecimal.ONE;

    public record LineInput(BigDecimal quantity, BigDecimal grossUnitPrice, BigDecimal discountPercent,
                            String vatRateCode, BigDecimal vatPercent) {
    }

    /** unitPrice: prețul unitar fără TVA, cel mult 4 zecimale (D-031), pentru afișare și XML. */
    public record LineResult(BigDecimal grossAmount, BigDecimal netAmount, BigDecimal vatAmount, BigDecimal unitPrice) {
    }

    /** TVA-ul pe o cotă; expectedVatAmount = bază × cotă, rotunjit, pentru BR-CO-17. */
    public record VatGroup(String vatRateCode, BigDecimal vatPercent, BigDecimal taxableAmount, BigDecimal vatAmount,
                           BigDecimal expectedVatAmount, boolean withinTolerance) {
    }

    /** Cotele sunt în ordinea primei apariții pe linii. */
    public record Result(List<LineResult> lines, List<VatGroup> vat, BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total) {
    }

    private InvoiceCalculator() {
    }

    static LineResult line(LineInput in) {
        BigDecimal remaining = HUNDRED.subtract(in.discountPercent()).divide(HUNDRED);
        BigDecimal rate = BigDecimal.ONE.add(in.vatPercent().divide(HUNDRED));
        BigDecimal gross = in.quantity().multiply(in.grossUnitPrice()).multiply(remaining).setScale(2, RoundingMode.HALF_UP);
        BigDecimal net = gross.divide(rate, 2, RoundingMode.HALF_UP);
        BigDecimal vat = gross.subtract(net);
        // Prețul fără TVA reproduce netul liniei (S1: 297.52, S5: 1.40); la discount 100% netul e 0,
        // deci vine din prețul cu TVA.
        BigDecimal unitPrice = remaining.signum() == 0
                ? in.grossUnitPrice().divide(rate, 4, RoundingMode.HALF_UP)
                : net.divide(in.quantity().multiply(remaining), 4, RoundingMode.HALF_UP);
        return new LineResult(gross, net, vat, atLeastTwoDecimals(unitPrice));
    }

    /** 297.5200 → 297.52, 297.5207 rămâne; fără zerourile de după a doua zecimală. */
    private static BigDecimal atLeastTwoDecimals(BigDecimal v) {
        BigDecimal s = v.stripTrailingZeros();
        return s.scale() < 2 ? s.setScale(2) : s;
    }

    public static Result calculate(List<LineInput> inputs) {
        return summarize(inputs, inputs.stream().map(InvoiceCalculator::line).toList());
    }

    /**
     * Totalurile pe cote pentru linii deja calculate. Storno-ul (D-059) dă aici și liniile care iau
     * exact restul nestornat, în loc să le recalculeze.
     */
    static Result summarize(List<LineInput> inputs, List<LineResult> lines) {
        Map<String, BigDecimal[]> byRate = new LinkedHashMap<>();
        Map<String, BigDecimal> percents = new LinkedHashMap<>();
        for (int i = 0; i < inputs.size(); i++) {
            LineInput in = inputs.get(i);
            LineResult r = lines.get(i);
            BigDecimal[] sums = byRate.computeIfAbsent(in.vatRateCode(), k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            sums[0] = sums[0].add(r.netAmount());
            sums[1] = sums[1].add(r.vatAmount());
            percents.putIfAbsent(in.vatRateCode(), in.vatPercent());
        }
        List<VatGroup> vat = new ArrayList<>();
        BigDecimal net = BigDecimal.ZERO.setScale(2);
        BigDecimal tax = BigDecimal.ZERO.setScale(2);
        for (Map.Entry<String, BigDecimal[]> e : byRate.entrySet()) {
            BigDecimal base = e.getValue()[0];
            BigDecimal sum = e.getValue()[1];
            BigDecimal percent = percents.get(e.getKey());
            BigDecimal expected = base.multiply(percent).divide(HUNDRED).setScale(2, RoundingMode.HALF_UP);
            boolean ok = sum.subtract(expected).abs().compareTo(BR_CO_17_TOLERANCE) < 0;
            vat.add(new VatGroup(e.getKey(), percent, base, sum, expected, ok));
            net = net.add(base);
            tax = tax.add(sum);
        }
        return new Result(lines, vat, net, tax, net.add(tax));
    }
}
