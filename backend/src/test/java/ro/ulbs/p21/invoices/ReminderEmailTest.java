package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Textul reminder-ului (D-072, macheta DS-p21-invoice-view): restul de plată în moneda facturii. */
class ReminderEmailTest {

    @Test
    void subjectHasTheNumberAndIssueDate() {
        assertThat(ReminderEmail.subject("Aa0069", LocalDate.of(2026, 11, 20)))
                .isEqualTo("Reminder de plată: factura Aa0069 din 20.11.2026");
    }

    @Test
    void bodyInLei() {
        assertThat(ReminderEmail.body("Aa0069", LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 21),
                new BigDecimal("360"), "RON", "FURNIZOR EXEMPLU S.R.L.")).isEqualTo("""
                Bună ziua,

                Vă reamintim că factura Aa0069 din 20.11.2026, cu termenul de plată 21.11.2026, are un rest de plată de 360.00 Lei.

                Găsiți factura atașată. Dacă ați plătit deja, vă rugăm să ignorați acest mesaj.

                Cu stimă,
                FURNIZOR EXEMPLU S.R.L.
                """);
    }

    @Test
    void bodyInTheInvoiceCurrency() {
        assertThat(ReminderEmail.body("Aa0072", LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30),
                new BigDecimal("180.0"), "EUR", "F")).contains("are un rest de plată de 180.00 EUR.");
        assertThat(ReminderEmail.body("Aa0073", LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30),
                new BigDecimal("12.5"), "USD", "F")).contains("are un rest de plată de 12.50 USD.");
    }
}
