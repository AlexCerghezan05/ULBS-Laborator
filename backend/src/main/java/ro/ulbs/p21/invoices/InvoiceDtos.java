package ro.ulbs.p21.invoices;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Formele JSON ale API-ului de facturare (C-002). */
final class InvoiceDtos {

    private InvoiceDtos() {
    }

    /**
     * Emitere sau previzualizare. dueDate lipsă = data emiterii (D-016); currency: RON (implicit), EUR
     * sau USD, cu cursul BNR anterior datei emiterii (D-008).
     */
    record InvoiceRequest(Long seriesId, Long clientId, LocalDate issueDate, LocalDate dueDate, List<LineRequest> lines,
                          String currency) {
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

    /** exchangeRate: null în RON; totalurile în RON după D-062 (în RON, aceleași). */
    record Preview(List<PreviewLine> lines, List<PreviewVat> vat, BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total,
                   ro.ulbs.p21.rates.ExchangeRateService.Choice exchangeRate, BigDecimal netTotalRon, BigDecimal vatTotalRon,
                   BigDecimal totalRon, List<String> legalNotes) {
    }

    /** Cursul copiat pe factură la emitere (D-008, D-027); fallback = „curs de rezervă”. */
    record InvoiceRate(String currency, BigDecimal rate, LocalDate rateDate, boolean fallback) {
    }

    record SeriesOption(long id, String name) {
    }

    record VatRateOption(String code, String label, BigDecimal percent) {
    }

    /** Datele formularului: seriile CONTOR de facturi, cotele (D-020), data de azi, U.M. implicită (Q-015). */
    record FormData(List<SeriesOption> series, List<VatRateOption> vatRates, LocalDate today, String defaultUnit) {
    }

    /**
     * status (A1): PLATITA, PARTIAL, RESTANTA, STORNATA, NEINCASATA; STORNO pe un storno.
     * remaining = total + storno − încasări; null pe un storno (D-058).
     */
    record ListItem(long id, String docType, String number, LocalDate issueDate, LocalDate dueDate, String clientName,
                    BigDecimal total, String currency, String status, BigDecimal remaining) {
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

    record DocumentRef(long id, String number) {
    }

    record StornoRef(long id, String number, LocalDate issueDate, BigDecimal total) {
    }

    /** receiptNumber: chitanța încasării în numerar (Aa 0021); null la transfer. */
    record PaymentRow(long id, LocalDate paidOn, String method, String receiptNumber, BigDecimal amount) {
    }

    /**
     * Factura emisă, cu datele copiate la emitere (D-027) și emitentul (D-030); statusul, restul de
     * plată, încasările și storno-urile ei; pe un storno, factura originală (D-059).
     */
    record View(long id, String docType, String number, LocalDate issueDate, LocalDate dueDate, String currency,
                Party client, Party supplier, List<ViewLine> lines, List<ViewVat> vatSummary,
                BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total, InvoiceRate exchangeRate, BigDecimal netTotalRon,
                BigDecimal vatTotalRon, BigDecimal totalRon, List<String> legalNotes, String issuedBy,
                String status, BigDecimal remaining, boolean stornoAllowed, DocumentRef originalInvoice,
                List<StornoRef> stornos, List<PaymentRow> payments) {
    }

    /** Storno (D-059): quantity e cantitatea de stornat, pozitivă; 0 = linia nu se stornează. */
    record StornoLineRequest(Long lineId, BigDecimal quantity) {
    }

    record StornoRequest(LocalDate issueDate, List<StornoLineRequest> lines) {
    }

    /**
     * stornoed: Σ cantităților stornate (semn opus); remaining = quantity + stornoed; remainingNet și
     * remainingVat: ce a rămas nestornat din valoarea liniei (un storno pe tot restul le ia exact).
     */
    record StornoFormLine(long lineId, int position, String name, String unit, BigDecimal quantity, BigDecimal stornoed,
                          BigDecimal remaining, BigDecimal grossUnitPrice, BigDecimal discountPercent, String vatRateCode,
                          BigDecimal vatPercent, BigDecimal remainingNet, BigDecimal remainingVat) {
    }

    record StornoForm(long invoiceId, String number, String clientName, String seriesName, LocalDate today,
                      List<StornoFormLine> lines, List<StornoRef> stornos) {
    }

    record PaymentRequest(LocalDate paidOn, BigDecimal amount, String method) {
    }

    record PaymentCreated(long id, String receiptNumber) {
    }

    record PaymentListItem(long id, LocalDate paidOn, long invoiceId, String invoiceNumber, String clientName, String method,
                           String receiptNumber, BigDecimal amount, String currency) {
    }

    /** Soldul unui client într-o monedă: facturat + storno − încasat; overdue = restul facturilor restante. */
    record ClientBalance(long clientId, String name, String cif, String currency, BigDecimal invoiced, BigDecimal storno,
                         BigDecimal paid, BigDecimal balance, BigDecimal overdue) {
    }
}
