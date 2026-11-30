package ro.ulbs.p21.rates;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Zilele bancare (D-061): luni–vineri, fără sărbătorile legale din Codul muncii, art. 139. */
class BankCalendarTest {

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    @Test
    void orthodoxEaster() {
        assertThat(BankCalendar.orthodoxEaster(2025)).isEqualTo(d(2025, 4, 20));
        assertThat(BankCalendar.orthodoxEaster(2026)).isEqualTo(d(2026, 4, 12));
        assertThat(BankCalendar.orthodoxEaster(2027)).isEqualTo(d(2027, 5, 2));
    }

    @Test
    void previousBankDaySkipsWeekendsAndTheNationalHolidays() {
        // 30.11 (Sf. Andrei) și 1.12 (Ziua Națională) 2026 sunt luni și marți.
        assertThat(BankCalendar.previousBankDay(d(2026, 11, 30))).isEqualTo(d(2026, 11, 27));
        assertThat(BankCalendar.previousBankDay(d(2026, 12, 1))).isEqualTo(d(2026, 11, 27));
        assertThat(BankCalendar.previousBankDay(d(2026, 12, 2))).isEqualTo(d(2026, 11, 27));
        assertThat(BankCalendar.previousBankDay(d(2026, 12, 3))).isEqualTo(d(2026, 12, 2));
        assertThat(BankCalendar.previousBankDay(d(2026, 11, 27))).isEqualTo(d(2026, 11, 26));
    }

    @Test
    void movableHolidays2026() {
        assertThat(BankCalendar.isBankDay(d(2026, 4, 10))).as("Vinerea Mare").isFalse();
        assertThat(BankCalendar.isBankDay(d(2026, 4, 13))).as("a doua zi de Paști").isFalse();
        assertThat(BankCalendar.isBankDay(d(2026, 4, 14))).isTrue();
        assertThat(BankCalendar.isBankDay(d(2026, 6, 1))).as("a doua zi de Rusalii și 1 iunie").isFalse();
        assertThat(BankCalendar.previousBankDay(d(2026, 4, 14))).isEqualTo(d(2026, 4, 9));
    }

    @Test
    void fixedHolidays() {
        for (LocalDate h : new LocalDate[] {d(2027, 1, 1), d(2027, 1, 6), d(2027, 1, 7), d(2027, 5, 3).minusDays(2),
                d(2028, 1, 24), d(2027, 6, 1), d(2028, 8, 15), d(2027, 11, 30), d(2027, 12, 1), d(2028, 12, 25), d(2028, 12, 26)}) {
            assertThat(BankCalendar.isBankDay(h)).as(h.toString()).isFalse();
        }
        assertThat(BankCalendar.isBankDay(d(2026, 11, 28))).as("sâmbătă").isFalse();
        assertThat(BankCalendar.isBankDay(d(2026, 11, 26))).isTrue();
    }
}
