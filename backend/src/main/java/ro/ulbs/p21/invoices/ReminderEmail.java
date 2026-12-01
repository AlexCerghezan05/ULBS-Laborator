package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Subiectul și textul reminder-ului de plată (D-072), ca în macheta DS-p21-invoice-view: text
 * simplu, restul de plată în moneda facturii (Lei, EUR, USD), semnat cu denumirea furnizorului.
 */
final class ReminderEmail {

    private static final DateTimeFormatter RO = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private ReminderEmail() {
    }

    static String subject(String number, LocalDate issueDate) {
        return "Reminder de plată: factura " + number + " din " + issueDate.format(RO);
    }

    static String body(String number, LocalDate issueDate, LocalDate dueDate, BigDecimal remaining, String currency,
                       String supplierName) {
        String amount = remaining.setScale(2, RoundingMode.UNNECESSARY).toPlainString() + " "
                + (InvoiceService.RON.equals(currency) ? "Lei" : currency);
        return """
                Bună ziua,

                Vă reamintim că factura %s din %s, cu termenul de plată %s, are un rest de plată de %s.

                Găsiți factura atașată. Dacă ați plătit deja, vă rugăm să ignorați acest mesaj.

                Cu stimă,
                %s
                """.formatted(number, issueDate.format(RO), dueDate.format(RO), amount, supplierName);
    }
}
