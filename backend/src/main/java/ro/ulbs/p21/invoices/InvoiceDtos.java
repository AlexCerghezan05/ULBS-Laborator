package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Formele JSON ale API-ului de facturare (C-002). */
final class InvoiceDtos {

    private InvoiceDtos() {
    }

    /** Emitere sau previzualizare. dueDate lipsă = data emiterii (D-016); moneda e RON. */
    record InvoiceRequest(Long seriesId, Long clientId, LocalDate issueDate, LocalDate dueDate, List<LineRequest> lines) {
    }

    /** Prețul e cu TVA (D-052); discount lipsă = 0 (D-049); productId lipsă = linie scrisă liber (D-021). */
    record LineRequest(Long productId, String name, String unit, BigDecimal quantity, BigDecimal grossUnitPrice,
                       BigDecimal discountPercent, String vatRateCode) {
    }

    record Issued(long id, String number) {
    }

    record PreviewLine(BigDecimal grossAmount, BigDecimal netAmount, BigDecimal vatAmount, BigDecimal unitPrice) {
    }

    record PreviewVat(String vatRateCode, String label, BigDecimal percent, BigDecimal taxableAmount, BigDecimal vatAmount) {
    }

    record Preview(List<PreviewLine> lines, List<PreviewVat> vat, BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total,
                   List<String> legalNotes) {
    }

    record SeriesOption(long id, String name) {
    }

    record VatRateOption(String code, String label, BigDecimal percent) {
    }

    /** Datele formularului: seriile CONTOR de facturi, cotele (D-020), data de azi, U.M. implicită (Q-015). */
    record FormData(List<SeriesOption> series, List<VatRateOption> vatRates, LocalDate today, String defaultUnit) {
    }

    record ListItem(long id, String docType, String number, LocalDate issueDate, LocalDate dueDate, String clientName,
                    BigDecimal total, String currency) {
    }

    record Page(List<ListItem> items, long total, int page, int pageSize) {
    }

    record Party(String type, String name, String cif, String regCom, String cnp, String address, String city,
                 String countyCode, String iban, String bank) {
    }

    record ViewLine(int position, String name, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal grossUnitPrice,
                    BigDecimal discountPercent, String vatRateCode, BigDecimal vatPercent, BigDecimal netAmount, BigDecimal vatAmount) {
    }

    record ViewVat(String vatRateCode, BigDecimal vatPercent, BigDecimal taxableAmount, BigDecimal vatAmount) {
    }

    /** Factura emisă, cu datele copiate la emitere (D-027) și emitentul (D-030). */
    record View(long id, String docType, String number, LocalDate issueDate, LocalDate dueDate, String currency,
                Party client, Party supplier, List<ViewLine> lines, List<ViewVat> vatSummary,
                BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total, List<String> legalNotes, String issuedBy) {
    }
}
