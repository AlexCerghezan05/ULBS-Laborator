package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.sampleId;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ro.ulbs.p21.rates.BankCalendar;

/**
 * PDF-ul facturii (D-063, C-002): S1 după aspectul facturii reale, factura de test în EUR cu cursul
 * și echivalentul în Lei, storno-ul cu trimiterea la originală, mai multe pagini; fontul încorporat,
 * deci diacriticele se citesc înapoi din PDF.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoicePdfIT {

    private static final DateTimeFormatter SLASH = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
    }

    private byte[] pdf(MockHttpSession session, long id, String fileName) throws Exception {
        return mvc.perform(get("/api/invoices/" + id + "/pdf").session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + fileName + "\""))
                .andReturn().getResponse().getContentAsByteArray();
    }

    /** Textul PDF-ului, cu spațiile multiple strânse într-unul, ca să nu depindă de așezarea pe coloane. */
    private static String text(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc).replaceAll("[ \\t]+", " ");
        }
    }

    @Test
    void s1HasTheLayoutOfTheRealInvoiceWithDiacriticsForEveryRole() throws Exception {
        long s1 = sampleId(jdbc, "Aa", 60);
        for (String role : List.of("ADMIN", "OPERATOR", "CONTABIL")) {
            String text = text(pdf(fx.sessionFor(role), s1, "Aa0060.pdf"));
            assertThat(text).as(role)
                    .contains("FACTURĂ", "Aa0060", "Data emiterii: 10/11/2026", "Cota TVA: 21%", "TOTAL PLATĂ", "360.00 Lei",
                            "Furnizor", "FURNIZOR EXEMPLU S.R.L.", "CIF: RO12345674", "Client", "76543210",
                            "Inchiriere masina 7 zile", "297.52", "62.48", "Preț unitar", "(fără TVA)",
                            "Termen plată: 10/11/2026", "Întocmit de:",
                            "Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.");
            assertThat(text).as(role).contains("CLIENT EXEMPLU").contains("Jud.: Sibiu");
        }
    }

    @Test
    void theFontIsEmbedded() throws Exception {
        byte[] bytes = pdf(operator, sampleId(jdbc, "Aa", 60), "Aa0060.pdf");
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            List<PDFont> fonts = new ArrayList<>();
            for (PDPage page : doc.getPages()) {
                for (var name : page.getResources().getFontNames()) {
                    fonts.add(page.getResources().getFont(name));
                }
            }
            assertThat(fonts).isNotEmpty().allSatisfy(f -> {
                assertThat(f.isEmbedded()).as(f.getName()).isTrue();
                assertThat(f.getName()).contains("LiberationSans");
            });
        }
    }

    @Test
    void aEurTestInvoiceShowsTheRateAndTheRonEquivalent() throws Exception {
        LocalDate rateDate = BankCalendar.previousBankDay(today());
        jdbc.update("delete from bnr_rate");
        jdbc.update("insert into bnr_rate (rate_date, currency, rate) values (?, 'EUR', 5.3434)", rateDate);
        String body = body(fx.series(), fx.client("CLIENT TEST VALUTA"), today(), null, List.of(line("3", "60.00", "0", "S21")))
                .replace("{\"seriesId\"", "{\"currency\":\"EUR\",\"seriesId\"");
        long id = fx.issued(operator, body);

        String text = text(pdf(operator, id, fx.number(id) + ".pdf"));
        // 148.76 + 31.24 = 180.00 EUR; în Lei, după D-062: 794.88 + 166.93 = 961.81.
        assertThat(text).contains("180.00 EUR", "148.76", "31.24", "-EUR-",
                "Curs BNR: 1 EUR = 5.3434 Lei, din " + rateDate.format(SLASH),
                "794.88", "166.93", "961.81 Lei");
    }

    @Test
    void aStornoRefersToTheOriginalAndHasNegativeQuantities() throws Exception {
        long series = fx.series();
        long original = fx.issued(operator, body(series, fx.client("CLIENT STORNO PDF"), today(), null, List.of(s1Line())));
        long storno = InvoiceApiFixtures.createdId(fx.storno(operator, original,
                stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}})).andExpect(status().isCreated()));

        String text = text(pdf(operator, storno, fx.number(storno) + ".pdf"));
        assertThat(text).contains("FACTURĂ", fx.number(storno),
                "Stornează factura " + fx.number(original) + " din " + today().format(SLASH),
                "-1", "-297.52", "-62.48", "-360.00 Lei");
    }

    @Test
    void manyLinesContinueOnTheNextPageWithEveryLine() throws Exception {
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            lines.add(line("1", "10.00", "0", "S21").replace("Inchiriere masina 7 zile", "Serviciu de test numarul " + i
                    + " cu o denumire lunga care trebuie sa se rupa pe doua randuri in tabel"));
        }
        long id = fx.issued(operator, body(fx.series(), fx.client(String.join(" ", Collections.nCopies(6, "CLIENT CU NUME LUNG"))),
                today(), null, lines));

        byte[] bytes = pdf(operator, id, fx.number(id) + ".pdf");
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(2);
        }
        String text = text(bytes).replace("\n", " ").replace("\r", "");
        for (int i = 1; i <= 40; i++) {
            assertThat(text).contains("Serviciu de test numarul " + i + " ");
        }
        assertThat(text).contains("400.00 Lei");
    }

    @Test
    void anUnknownInvoiceIs404AndWithoutSessionIs401() throws Exception {
        mvc.perform(get("/api/invoices/999999999/pdf").session(operator))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        mvc.perform(get("/api/invoices/" + sampleId(jdbc, "Aa", 60) + "/pdf"))
                .andExpect(status().isUnauthorized());
    }
}
