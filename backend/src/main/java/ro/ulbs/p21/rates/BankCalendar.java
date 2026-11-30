package ro.ulbs.p21.rates;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/**
 * Zilele bancare (D-061): luni–vineri, fără sărbătorile legale din Codul muncii, art. 139. BNR
 * nu publică cursul în aceste zile. Zilele libere ad-hoc nu sunt aici (Q-055).
 */
public final class BankCalendar {

    private static final Set<MonthDay> FIXED = Set.of(
            MonthDay.of(1, 1), MonthDay.of(1, 2), MonthDay.of(1, 6), MonthDay.of(1, 7), MonthDay.of(1, 24),
            MonthDay.of(5, 1), MonthDay.of(6, 1), MonthDay.of(8, 15), MonthDay.of(11, 30), MonthDay.of(12, 1),
            MonthDay.of(12, 25), MonthDay.of(12, 26));

    private BankCalendar() {
    }

    /** Paștele ortodox: algoritmul Meeus pentru calendarul iulian, plus 13 zile (anii 1900–2099). */
    public static LocalDate orthodoxEaster(int year) {
        int a = year % 4;
        int b = year % 7;
        int c = year % 19;
        int d = (19 * c + 15) % 30;
        int e = (2 * a + 4 * b - d + 34) % 7;
        int month = (d + e + 114) / 31;
        int day = (d + e + 114) % 31 + 1;
        return LocalDate.of(year, month, day).plusDays(13);
    }

    public static boolean isBankDay(LocalDate date) {
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY
                || FIXED.contains(MonthDay.from(date))) {
            return false;
        }
        LocalDate easter = orthodoxEaster(date.getYear());
        // Vinerea Mare, Paștele și a doua zi; Rusaliile (după 49 și 50 de zile).
        return !(date.equals(easter.minusDays(2)) || date.equals(easter) || date.equals(easter.plusDays(1))
                || date.equals(easter.plusDays(49)) || date.equals(easter.plusDays(50)));
    }

    /** Ziua bancară dinaintea datei: cursul ei e cel normal pentru o factură emisă la acea dată (D-008). */
    public static LocalDate previousBankDay(LocalDate date) {
        LocalDate d = date.minusDays(1);
        while (!isBankDay(d)) {
            d = d.minusDays(1);
        }
        return d;
    }
}
