package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Un raport ca tabel, același pentru CSV (D-064) și XLSX (D-073): antetul, rândurile (String, BigDecimal,
 * LocalDate, null) și unde stau totalurile (PATTERN-012). La final, câte un rând {@code TOTAL <monedă>}
 * (RON, EUR, USD, apoi restul) cu sumele coloanelor {@code sumCols}; cu o coloană în Lei, și
 * {@code TOTAL GENERAL în Lei}. Fără rânduri și fără coloană în Lei: un rând {@code TOTAL} cu zero.
 */
record ReportTable(List<String> head, List<List<Object>> rows, int currencyCol, List<Integer> sumCols, int leiCol) {

    static final int NO_LEI = -1;
    static final String GENERAL = "TOTAL GENERAL în Lei";
    private static final List<String> CURRENCIES = List.of("RON", "EUR", "USD");

    /** Monedele din rânduri: RON, EUR, USD, apoi orice altă monedă în ordine alfabetică. */
    List<String> currencies() {
        Set<String> found = new LinkedHashSet<>();
        for (List<Object> row : rows) {
            found.add((String) row.get(currencyCol));
        }
        TreeSet<String> sorted = new TreeSet<>(Comparator.comparingInt((String c) -> {
            int i = CURRENCIES.indexOf(c);
            return i < 0 ? CURRENCIES.size() : i;
        }).thenComparing(Comparator.naturalOrder()));
        sorted.addAll(found);
        return List.copyOf(sorted);
    }

    /** Coloanele adunate pe monedă: sumele cerute și, dacă există, cea în Lei. */
    List<Integer> perCurrencyCols() {
        List<Integer> cols = new ArrayList<>(sumCols);
        if (leiCol != NO_LEI) {
            cols.add(leiCol);
        }
        return cols;
    }

    /** Un rând gol de total, cu eticheta în prima coloană. */
    List<Object> blankTotal(String label) {
        List<Object> row = new ArrayList<>(Collections.nCopies(head.size(), (Object) ""));
        row.set(0, label);
        return row;
    }

    /** Rândurile de total cu sumele calculate (pentru CSV). */
    List<List<Object>> computedTotals() {
        List<List<Object>> out = new ArrayList<>();
        Map<String, BigDecimal[]> sums = new HashMap<>();
        List<Integer> cols = perCurrencyCols();
        BigDecimal lei = BigDecimal.ZERO;
        for (List<Object> row : rows) {
            BigDecimal[] sum = sums.computeIfAbsent((String) row.get(currencyCol), c -> zeros(cols.size()));
            for (int i = 0; i < cols.size(); i++) {
                Object v = row.get(cols.get(i));
                if (v instanceof BigDecimal n) {
                    sum[i] = sum[i].add(n);
                }
            }
            if (leiCol != NO_LEI) {
                lei = lei.add((BigDecimal) row.get(leiCol));
            }
        }
        for (String currency : currencies()) {
            List<Object> total = blankTotal("TOTAL " + currency);
            BigDecimal[] sum = sums.get(currency);
            for (int i = 0; i < cols.size(); i++) {
                total.set(cols.get(i), sum[i]);
            }
            total.set(currencyCol, currency);
            out.add(total);
        }
        if (leiCol != NO_LEI) {
            List<Object> general = blankTotal(GENERAL);
            general.set(leiCol, lei);
            out.add(general);
        } else if (rows.isEmpty()) {
            List<Object> zero = blankTotal("TOTAL");
            for (int c : sumCols) {
                zero.set(c, BigDecimal.ZERO);
            }
            out.add(zero);
        }
        return out;
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] a = new BigDecimal[n];
        Arrays.fill(a, BigDecimal.ZERO);
        return a;
    }
}
