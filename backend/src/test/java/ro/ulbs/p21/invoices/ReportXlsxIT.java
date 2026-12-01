package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Raportul XLSX (C-002, D-073): un fișier cu foile „Jurnal de vânzări” și „Încasări”, aceleași date și
 * coloane ca CSV-urile (D-064, PATTERN-012); antet îngroșat și înghețat, date ca date, sume ca numere,
 * textul mereu text, totalurile ca formule. Fișierul e citit cu Apache POI, iar formulele sunt calculate aici.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportXlsxIT {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final List<String> JOURNAL_HEAD = List.of("Serie", "Număr", "Data", "Client", "CUI/CNP", "Bază 21%", "TVA 21%",
            "Total", "Moneda", "Total în Lei", "Status");
    private static final List<String> PAYMENTS_HEAD = List.of("Data", "Chitanța", "Factura", "Clientul", "Suma", "Moneda");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private InvoiceApiFixtures fx;
    private MockHttpSession operator;
    private MockHttpSession contabil;

    @BeforeEach
    void setUp() throws Exception {
        fx = new InvoiceApiFixtures(jdbc, mvc);
        operator = fx.sessionFor("OPERATOR");
        contabil = fx.sessionFor("CONTABIL");
    }

    private XSSFWorkbook download(String from, String to) throws Exception {
        byte[] bytes = mvc.perform(get("/api/reports/xlsx").param("from", from).param("to", to).session(contabil))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", XLSX))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rapoarte_" + from + "_" + to + ".xlsx\""))
                .andReturn().getResponse().getContentAsByteArray();
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private static List<String> texts(Row row) {
        DataFormatter f = new DataFormatter();
        List<String> out = new ArrayList<>();
        for (int c = 0; c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            out.add(cell == null ? "" : f.formatCellValue(cell));
        }
        return out;
    }

    private static Row rowStartingWith(Sheet sheet, String first) {
        for (Row r : sheet) {
            Cell c = r.getCell(0);
            if (c != null && c.getCellType() == CellType.STRING && c.getStringCellValue().equals(first)) {
                return r;
            }
        }
        throw new AssertionError("nu există rândul " + first);
    }

    private static Row journalRow(Sheet sheet, String series, String number) {
        for (Row r : sheet) {
            if (r.getRowNum() > 0 && r.getCell(0).getStringCellValue().equals(series) && r.getCell(1) != null
                    && r.getCell(1).getStringCellValue().equals(number)) {
                return r;
            }
        }
        throw new AssertionError("nu există " + series + number);
    }

    /** Celula e formulă, iar rezultatul calculat e suma așteptată. */
    private static void assertFormula(FormulaEvaluator eval, Cell cell, String expected) {
        assertThat(cell.getCellType()).as(new CellReference(cell).formatAsString()).isEqualTo(CellType.FORMULA);
        BigDecimal value = BigDecimal.valueOf(eval.evaluate(cell).getNumberValue()).setScale(2, RoundingMode.HALF_UP);
        assertThat(value).as(cell.getCellFormula()).isEqualByComparingTo(expected);
    }

    private static void assertAmount(Cell cell, String expected) {
        assertThat(cell.getCellType()).isEqualTo(CellType.NUMERIC);
        assertThat(cell.getCellStyle().getDataFormatString()).isEqualTo("#,##0.00");
        assertThat(BigDecimal.valueOf(cell.getNumericCellValue())).isEqualByComparingTo(expected);
    }

    private long seedInvoice(String number) {
        return jdbc.queryForObject("select i.id from invoice i join series s on s.id = i.series_id where s.name = 'Aa' and i.number = ?",
                Long.class, Integer.parseInt(number));
    }

    @Test
    void theFileHasTwoSheetsWithABoldFrozenHeaderAndFittedColumns() throws Exception {
        try (XSSFWorkbook wb = download("2026-11-09", "2026-11-28")) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetName(0)).isEqualTo("Jurnal de vânzări");
            assertThat(wb.getSheetName(1)).isEqualTo("Încasări");
            Sheet journal = wb.getSheetAt(0);
            Sheet payments = wb.getSheetAt(1);
            assertThat(texts(journal.getRow(0))).containsExactlyElementsOf(JOURNAL_HEAD);
            assertThat(texts(payments.getRow(0))).containsExactlyElementsOf(PAYMENTS_HEAD);
            for (Sheet sheet : List.of(journal, payments)) {
                for (Cell cell : sheet.getRow(0)) {
                    assertThat(wb.getFontAt(cell.getCellStyle().getFontIndex()).getBold()).as("antet îngroșat").isTrue();
                }
                assertThat(sheet.getPaneInformation()).as("antet înghețat").isNotNull();
                assertThat(sheet.getPaneInformation().isFreezePane()).isTrue();
                assertThat(sheet.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 1);
            }
            // Lățimea urmează textul: coloana clientului e mai lată decât coloana seriei.
            String client = journalRow(journal, "Aa", "0060").getCell(3).getStringCellValue();
            assertThat(journal.getColumnWidth(3)).isGreaterThanOrEqualTo(client.length() * 256);
            assertThat(journal.getColumnWidth(3)).isGreaterThan(journal.getColumnWidth(0));
        }
    }

    /** Seed-ul de test (db/seed) are S1–S5 fără încasări: 3 × 600,00 + 360,00 + 12,80 (Bolt). */
    @Test
    void theJournalHasDatesAsDatesAmountsAsNumbersAndTotalsAsFormulas() throws Exception {
        try (XSSFWorkbook wb = download("2026-11-09", "2026-11-28")) {
            Sheet journal = wb.getSheetAt(0);
            FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();

            Row aa60 = journalRow(journal, "Aa", "0060");
            Cell date = aa60.getCell(2);
            assertThat(date.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(date)).isTrue();
            assertThat(date.getCellStyle().getDataFormatString()).isEqualTo("dd.mm.yyyy");
            assertThat(date.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(LocalDate.of(2026, 11, 10));
            assertThat(new DataFormatter().formatCellValue(date)).isEqualTo("10.11.2026");
            assertThat(aa60.getCell(4).getCellType()).as("CUI-ul e text").isEqualTo(CellType.STRING);
            assertAmount(aa60.getCell(5), "297.52");
            assertAmount(aa60.getCell(6), "62.48");
            assertAmount(aa60.getCell(7), "360.00");
            assertThat(aa60.getCell(8).getStringCellValue()).isEqualTo("RON");
            assertAmount(aa60.getCell(9), "360.00");
            assertThat(aa60.getCell(10).getStringCellValue()).isEqualTo("Restantă");

            Row ron = rowStartingWith(journal, "TOTAL RON");
            assertFormula(eval, ron.getCell(5), "1795.71");
            assertFormula(eval, ron.getCell(6), "377.09");
            assertFormula(eval, ron.getCell(7), "2172.80");
            assertThat(ron.getCell(8).getStringCellValue()).isEqualTo("RON");
            assertFormula(eval, ron.getCell(9), "2172.80");
            Row general = rowStartingWith(journal, "TOTAL GENERAL în Lei");
            assertFormula(eval, general.getCell(9), "2172.80");
            assertThat(general.getRowNum()).isEqualTo(journal.getLastRowNum());
            assertThat(journal.getLastRowNum()).isEqualTo(5 + 2);
        }
    }

    @Test
    void stornoAmountsStayNegativeNumbersAndTextStartingWithEqualsStaysText() throws Exception {
        long series = fx.series();
        String prefix = fx.seriesName(series);
        long original = fx.issued(operator, body(series, fx.client("=HYPERLINK(\"http://x\")"), today(), null, List.of(s1Line())));
        fx.storno(operator, original, stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}}))
                .andExpect(status().isCreated());

        String day = today().toString();
        try (XSSFWorkbook wb = download(day, day)) {
            Sheet journal = wb.getSheetAt(0);
            List<Row> mine = new ArrayList<>();
            for (Row r : journal) {
                if (r.getCell(0).getStringCellValue().equals(prefix)) {
                    mine.add(r);
                }
            }
            assertThat(mine).hasSize(2);
            Cell client = mine.get(0).getCell(3);
            assertThat(client.getCellType()).isEqualTo(CellType.STRING);
            assertThat(client.getStringCellValue()).isEqualTo("=HYPERLINK(\"http://x\")");
            assertAmount(mine.get(1).getCell(5), "-297.52");
            assertAmount(mine.get(1).getCell(7), "-360.00");
            assertAmount(mine.get(1).getCell(9), "-360.00");
            assertThat(mine.get(1).getCell(10).getStringCellValue()).isEqualTo("Storno");
        }
    }

    @Test
    void thePaymentsSheetHasTheTotalAsAFormula() throws Exception {
        fx.pay(operator, seedInvoice("60"), paymentBody(today(), "360.00", "NUMERAR")).andExpect(status().isCreated());
        fx.pay(operator, seedInvoice("68"), paymentBody(today(), "600.00", "TRANSFER")).andExpect(status().isCreated());

        String day = today().toString();
        try (XSSFWorkbook wb = download(day, day)) {
            Sheet payments = wb.getSheetAt(1);
            FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();
            assertThat(payments.getLastRowNum()).isEqualTo(1 + 2);
            Row first = payments.getRow(1);
            assertThat(DateUtil.isCellDateFormatted(first.getCell(0))).isTrue();
            assertThat(first.getCell(0).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(today());
            assertThat(first.getCell(1).getStringCellValue()).startsWith("Aa");
            assertThat(first.getCell(2).getStringCellValue()).isEqualTo("Aa0060");
            assertAmount(first.getCell(4), "360.00");
            assertThat(payments.getRow(2).getCell(1) == null || payments.getRow(2).getCell(1).getStringCellValue().isEmpty())
                    .as("transferul nu are chitanță").isTrue();
            Row total = rowStartingWith(payments, "TOTAL RON");
            assertFormula(eval, total.getCell(4), "960.00");
            assertThat(total.getCell(5).getStringCellValue()).isEqualTo("RON");
        }
    }

    @Test
    void anEmptyPeriodGivesTheHeadersAndZeroTotals() throws Exception {
        try (XSSFWorkbook wb = download("2020-01-01", "2020-01-31")) {
            Sheet journal = wb.getSheetAt(0);
            assertThat(texts(journal.getRow(0)))
                    .containsExactly("Serie", "Număr", "Data", "Client", "CUI/CNP", "Total", "Moneda", "Total în Lei", "Status");
            assertThat(journal.getLastRowNum()).isEqualTo(1);
            assertThat(journal.getRow(1).getCell(0).getStringCellValue()).isEqualTo("TOTAL GENERAL în Lei");
            assertThat(journal.getRow(1).getCell(7).getNumericCellValue()).isZero();
            Sheet payments = wb.getSheetAt(1);
            assertThat(payments.getLastRowNum()).isEqualTo(1);
            assertThat(payments.getRow(1).getCell(0).getStringCellValue()).isEqualTo("TOTAL");
            assertThat(payments.getRow(1).getCell(4).getNumericCellValue()).isZero();
        }
    }

    @Test
    void thePeriodIsRequiredAndInOrder() throws Exception {
        mvc.perform(get("/api/reports/xlsx").param("to", "2026-11-30").session(contabil))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("VALIDATION"))
                .andExpect(jsonPath("$.field").value("from"));
        mvc.perform(get("/api/reports/xlsx").param("from", "2026-11-01").session(contabil))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("to"));
        mvc.perform(get("/api/reports/xlsx").param("from", "2026-12-01").param("to", "2026-11-30").session(contabil))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("from"));
    }

    /** GET, deci fără token CSRF (D-039); doar Admin și Contabil (D-012). */
    @Test
    void onlyAdminAndContabilDownloadItAndNoCsrfTokenIsNeeded() throws Exception {
        for (String role : List.of("ADMIN", "CONTABIL")) {
            mvc.perform(get("/api/reports/xlsx").param("from", "2026-11-01").param("to", "2026-11-30").session(fx.sessionFor(role)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", XLSX));
        }
        mvc.perform(get("/api/reports/xlsx").param("from", "2026-11-01").param("to", "2026-11-30").session(operator))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
        mvc.perform(get("/api/reports/xlsx").param("from", "2026-11-01").param("to", "2026-11-30"))
                .andExpect(status().isUnauthorized());
    }
}
