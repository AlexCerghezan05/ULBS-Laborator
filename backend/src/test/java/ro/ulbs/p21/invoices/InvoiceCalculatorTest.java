package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import ro.ulbs.p21.invoices.InvoiceCalculator.LineInput;
import ro.ulbs.p21.invoices.InvoiceCalculator.LineResult;
import ro.ulbs.p21.invoices.InvoiceCalculator.Result;

/**
 * Regula GROSS pe linie (D-052), pornind de la prețul cu TVA: facturile reale S1–S5 (SAMPLES.md)
 * se recalculează exact, plus discountul (D-049), linia de reducere și verificarea BR-CO-17.
 */
class InvoiceCalculatorTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static LineInput s21(String quantity, String grossUnitPrice, String discount) {
        return new LineInput(d(quantity), d(grossUnitPrice), d(discount), "S21", d("21.00"));
    }

    private static void assertLine(LineResult r, String gross, String net, String vat, String unitPrice) {
        assertThat(r.grossAmount()).isEqualByComparingTo(gross);
        assertThat(r.netAmount()).isEqualByComparingTo(net);
        assertThat(r.vatAmount()).isEqualByComparingTo(vat);
        assertThat(r.unitPrice()).isEqualByComparingTo(unitPrice);
    }

    private static void assertTotals(Result r, String net, String vat, String total) {
        assertThat(r.netTotal()).isEqualByComparingTo(net);
        assertThat(r.vatTotal()).isEqualByComparingTo(vat);
        assertThat(r.total()).isEqualByComparingTo(total);
    }

    @Test
    void s1RecalculatesExactlyFromTheGrossPrice() {
        Result r = InvoiceCalculator.calculate(List.of(s21("1", "360.00", "0")));

        assertLine(r.lines().get(0), "360.00", "297.52", "62.48", "297.52");
        assertTotals(r, "297.52", "62.48", "360.00");
        assertThat(r.vat()).singleElement().satisfies(g -> {
            assertThat(g.vatRateCode()).isEqualTo("S21");
            assertThat(g.taxableAmount()).isEqualByComparingTo("297.52");
            assertThat(g.vatAmount()).isEqualByComparingTo("62.48");
            assertThat(g.withinTolerance()).isTrue();
        });
    }

    @Test
    void s2S3S4RecalculateExactlyFromTheGrossPrice() {
        Result r = InvoiceCalculator.calculate(List.of(s21("1", "600.00", "0")));

        assertLine(r.lines().get(0), "600.00", "495.87", "104.13", "495.87");
        assertTotals(r, "495.87", "104.13", "600.00");
    }

    @Test
    void s5WithTheReductionLineRecalculatesExactly() {
        Result r = InvoiceCalculator.calculate(List.of(s21("1", "14.50", "0"), s21("-1", "1.70", "0")));

        assertLine(r.lines().get(0), "14.50", "11.98", "2.52", "11.98");
        assertLine(r.lines().get(1), "-1.70", "-1.40", "-0.30", "1.40");
        assertTotals(r, "10.58", "2.22", "12.80");
        assertThat(r.vat()).singleElement().satisfies(g -> {
            assertThat(g.taxableAmount()).isEqualByComparingTo("10.58");
            assertThat(g.vatAmount()).isEqualByComparingTo("2.22");
        });
    }

    @Test
    void percentDiscountAppliesToTheGrossLineValue() {
        // 2 × 80.00 × 90% = 144.00 cu TVA; 144.00 / 1.11 = 129.729… → 129.73; TVA 14.27.
        Result r = InvoiceCalculator.calculate(List.of(new LineInput(d("2"), d("80.00"), d("10"), "S11", d("11.00"))));

        assertLine(r.lines().get(0), "144.00", "129.73", "14.27", "72.0722");
    }

    @Test
    void hundredPercentDiscountGivesAZeroLineWithTheNetUnitPrice() {
        Result r = InvoiceCalculator.calculate(List.of(s21("1", "360.00", "100")));

        assertLine(r.lines().get(0), "0.00", "0.00", "0.00", "297.5207");
    }

    @Test
    void roundingIsHalfUpAwayFromZeroOnNegativeValues() {
        // Valoarea cu TVA −0.125 se rotunjește la −0.13 (departe de zero), nu la −0.12.
        Result r = InvoiceCalculator.calculate(List.of(s21("-1", "0.125", "0")));

        assertThat(r.lines().get(0).grossAmount()).isEqualByComparingTo("-0.13");
    }

    @Test
    void zeroRatesKeepTheGrossAsNet() {
        Result r = InvoiceCalculator.calculate(List.of(new LineInput(d("3"), d("10.00"), d("0"), "AE", d("0.00"))));

        assertLine(r.lines().get(0), "30.00", "30.00", "0.00", "10.00");
    }

    @Test
    void ratesAreSummedSeparately() {
        Result r = InvoiceCalculator.calculate(List.of(
                s21("1", "360.00", "0"),
                new LineInput(d("1"), d("111.00"), d("0"), "S11", d("11.00")),
                s21("1", "600.00", "0")));

        assertThat(r.vat()).extracting(InvoiceCalculator.VatGroup::vatRateCode).containsExactly("S21", "S11");
        assertThat(r.vat().get(0).taxableAmount()).isEqualByComparingTo("793.39");
        assertThat(r.vat().get(0).vatAmount()).isEqualByComparingTo("166.61");
        assertThat(r.vat().get(1).taxableAmount()).isEqualByComparingTo("100.00");
        assertThat(r.vat().get(1).vatAmount()).isEqualByComparingTo("11.00");
        assertTotals(r, "893.39", "177.61", "1071.00");
    }

    /** BR-CO-17: |Σ TVA pe linii − bază × cotă| < 1.00. Două linii de 1.70: 0.60 față de 0.59. */
    @Test
    void twoLinesOf170AreWithinTheBrCo17Tolerance() {
        Result r = InvoiceCalculator.calculate(Collections.nCopies(2, s21("1", "1.70", "0")));

        assertTotals(r, "2.80", "0.60", "3.40");
        assertThat(r.vat().get(0).withinTolerance()).isTrue();
    }

    /** 200 de linii de 1.70: Σ TVA 60.00, bază 280.00 × 21% = 58.80, abatere 1.20 ≥ 1.00. */
    @Test
    void twoHundredLinesOf170ExceedTheBrCo17Tolerance() {
        Result r = InvoiceCalculator.calculate(Collections.nCopies(200, s21("1", "1.70", "0")));

        assertTotals(r, "280.00", "60.00", "340.00");
        assertThat(r.vat().get(0).withinTolerance()).isFalse();
        assertThat(r.vat().get(0).expectedVatAmount()).isEqualByComparingTo("58.80");
    }
}
