package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.body;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.paymentBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.s1Line;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.stornoBody;
import static ro.ulbs.p21.invoices.InvoiceApiFixtures.today;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
 * Rapoartele CSV (C-002, D-064, Q-014, Q-020): jurnalul de vânzări și încasările pe o perioadă,
 * în UTF-8 cu BOM și „;”, cu totalurile egale cu suma rândurilor; seria Bolt inclusă (Q-046);
 * apostroful contra formulelor doar pe coloanele de text, sumele negative rămân numere.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportCsvIT {

    private static final DateTimeFormatter DOTS = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final List<String> JOURNAL_HEAD = List.of("Serie", "Număr", "Data", "Client", "CUI/CNP", "Bază 21%", "TVA 21%",
            "Total", "Moneda", "Total în Lei", "Status");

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

    private byte[] download(String report, String from, String to, String fileName) throws Exception {
        return mvc.perform(get("/api/reports/" + report).param("from", from).param("to", to).session(contabil))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + fileName + "\""))
                .andReturn().getResponse().getContentAsByteArray();
    }

    /** Citește CSV-ul ca Excel: BOM obligatoriu, rânduri CRLF, „;”, câmpuri între ghilimele cu "" dublat. */
    static List<List<String>> parse(byte[] bytes) {
        assertThat(Arrays.copyOf(bytes, 3)).as("BOM UTF-8").containsExactly(0xEF, 0xBB, 0xBF);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertThat(text).endsWith("\r\n");
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ';') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\r' && text.charAt(i + 1) == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
                i++;
            } else {
                cell.append(c);
            }
        }
        return rows;
    }

    private static BigDecimal num(String cell) {
        assertThat(cell).matches("-?\\d+,\\d{2}");
        return new BigDecimal(cell.replace(',', '.'));
    }

    private static List<String> row(List<List<String>> rows, String series, String number) {
        return rows.stream().filter(r -> r.get(0).equals(series) && r.get(1).equals(number)).findFirst().orElseThrow();
    }

    /** Seed-ul de test (db/seed) are S1–S5 fără încasări, deci S1 e restantă aici; în producție e plătită (D-051). */
    @Test
    void theSalesJournalOfTheSamplesHasEverySeriesIncludingBoltAndCorrectTotals() throws Exception {
        List<List<String>> rows = parse(download("sales-journal", "2026-11-09", "2026-11-28",
                "jurnal_vanzari_2026-11-09_2026-11-28.csv"));

        assertThat(rows.get(0)).containsExactlyElementsOf(JOURNAL_HEAD);
        assertThat(row(rows, "Aa", "0060")).containsExactly("Aa", "0060", "10.11.2026", "CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA",
                "76543210", "297,52", "62,48", "360,00", "RON", "360,00", "Restantă");
        List<String> bolt = row(rows, "Bolt", "88772");
        assertThat(bolt.subList(2, 11)).containsExactly("28.11.2026", "Pasager Exemplu", "", "10,58", "2,22", "12,80", "RON", "12,80",
                "Restantă");
        assertThat(rows.stream().filter(r -> r.get(0).equals("Aa")).map(r -> r.get(1)))
                .containsExactly("0056", "0060", "0067", "0068");

        // 3 × 600.00 + 360.00 + 12.80: baza 1487.61 + 297.52 + 10.58, TVA 312.39 + 62.48 + 2.22.
        assertThat(rows.get(rows.size() - 2)).containsExactly("TOTAL RON", "", "", "", "", "1795,71", "377,09", "2172,80", "RON",
                "2172,80", "");
        assertThat(rows.get(rows.size() - 1)).containsExactly("TOTAL GENERAL în Lei", "", "", "", "", "", "", "", "", "2172,80", "");
        assertThat(rows).hasSize(1 + 5 + 2);
    }

    @Test
    void theJournalHasStornoAsNegativeNumbersAndEurWithTheRonEquivalent() throws Exception {
        jdbc.update("delete from bnr_rate");
        jdbc.update("insert into bnr_rate (rate_date, currency, rate) values (?, 'EUR', 5.3434)", BankCalendar.previousBankDay(today()));
        long series = fx.series();
        String prefix = fx.seriesName(series);
        long original = fx.issued(operator, body(series, fx.client("CLIENT STORNO CSV"), today(), null, List.of(s1Line())));
        fx.storno(operator, original, stornoBody(today(), new long[][] {{fx.lineIds(original).get(0), 1}}))
                .andExpect(status().isCreated());
        fx.issued(operator, body(series, fx.client("CLIENT EUR CSV"), today(), null, List.of(line("3", "60.00", "0", "S21")))
                .replace("{\"seriesId\"", "{\"currency\":\"EUR\",\"seriesId\""));

        String day = today().toString();
        List<List<String>> rows = parse(download("sales-journal", day, day, "jurnal_vanzari_" + day + "_" + day + ".csv"));
        List<List<String>> mine = rows.stream().filter(r -> r.get(0).equals(prefix)).toList();

        assertThat(mine).hasSize(3);
        assertThat(mine.get(0).subList(2, 11)).containsExactly(today().format(DOTS), "CLIENT STORNO CSV", "76543210", "297,52", "62,48",
                "360,00", "RON", "360,00", "Stornată");
        // Sumele negative rămân numere (fără apostrof), ca Excel să le adune (D-064).
        assertThat(mine.get(1).subList(5, 11)).containsExactly("-297,52", "-62,48", "-360,00", "RON", "-360,00", "Storno");
        assertThat(mine.get(2).subList(5, 11)).containsExactly("148,76", "31,24", "180,00", "EUR", "961,81", "Neîncasată");

        // Totalurile sunt suma rândurilor, pe fiecare monedă, iar totalul general e suma echivalentelor în Lei.
        BigDecimal ron = BigDecimal.ZERO;
        BigDecimal eur = BigDecimal.ZERO;
        BigDecimal lei = BigDecimal.ZERO;
        for (List<String> r : rows.subList(1, rows.size())) {
            if (r.get(0).startsWith("TOTAL")) {
                continue;
            }
            if (r.get(8).equals("RON")) {
                ron = ron.add(num(r.get(7)));
            } else if (r.get(8).equals("EUR")) {
                eur = eur.add(num(r.get(7)));
            }
            lei = lei.add(num(r.get(9)));
        }
        List<String> totalRon = rows.stream().filter(r -> r.get(0).equals("TOTAL RON")).findFirst().orElseThrow();
        List<String> totalEur = rows.stream().filter(r -> r.get(0).equals("TOTAL EUR")).findFirst().orElseThrow();
        assertThat(num(totalRon.get(7))).isEqualByComparingTo(ron);
        assertThat(num(totalEur.get(7))).isEqualByComparingTo(eur);
        assertThat(num(rows.get(rows.size() - 1).get(9))).isEqualByComparingTo(lei);
    }

    @Test
    void textCellsAreQuotedAndGuardedAgainstFormulasButNumbersAreNot() throws Exception {
        long series = fx.series();
        String prefix = fx.seriesName(series);
        fx.issued(operator, body(series, fx.client("CLIENT; CU \"GHILIMELE\""), today(), null, List.of(s1Line())));
        fx.issued(operator, body(series, fx.client("=HYPERLINK(\"http://x\")"), today(), null, List.of(s1Line())));
        fx.issued(operator, body(series, fx.client("-CLIENT CU MINUS"), today(), null, List.of(s1Line())));

        String day = today().toString();
        byte[] bytes = download("sales-journal", day, day, "jurnal_vanzari_" + day + "_" + day + ".csv");
        String raw = new String(bytes, StandardCharsets.UTF_8);
        assertThat(raw).contains(";\"CLIENT; CU \"\"GHILIMELE\"\"\";");

        List<List<String>> mine = parse(bytes).stream().filter(r -> r.get(0).equals(prefix)).toList();
        assertThat(mine).extracting(r -> r.get(3))
                .containsExactly("CLIENT; CU \"GHILIMELE\"", "'=HYPERLINK(\"http://x\")", "'-CLIENT CU MINUS");
        assertThat(mine).allSatisfy(r -> assertThat(r.get(7)).isEqualTo("360,00"));
    }

    @Test
    void thePaymentsReportListsReceiptsAndTransfersWithTheTotal() throws Exception {
        long invoice = fx.issued(operator, body(fx.series(), fx.client("CLIENT INCASARI CSV"), today(), null, List.of(s1Line())));
        String receipt = com.jayway.jsonpath.JsonPath.read(fx.pay(operator, invoice, paymentBody(today(), "260.00", "NUMERAR"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.receiptNumber");
        fx.pay(operator, invoice, paymentBody(today(), "100.00", "TRANSFER")).andExpect(status().isCreated());

        String day = today().toString();
        List<List<String>> rows = parse(download("payments", day, day, "incasari_" + day + "_" + day + ".csv"));

        assertThat(rows.get(0)).containsExactly("Data", "Chitanța", "Factura", "Clientul", "Suma", "Moneda");
        List<List<String>> mine = rows.stream().filter(r -> r.get(3).equals("CLIENT INCASARI CSV")).toList();
        assertThat(mine).containsExactly(
                List.of(today().format(DOTS), receipt, fx.number(invoice), "CLIENT INCASARI CSV", "260,00", "RON"),
                List.of(today().format(DOTS), "", fx.number(invoice), "CLIENT INCASARI CSV", "100,00", "RON"));
        BigDecimal sum = rows.subList(1, rows.size() - 1).stream().filter(r -> r.get(5).equals("RON"))
                .map(r -> num(r.get(4))).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(rows.get(rows.size() - 1)).containsExactly("TOTAL RON", "", "", "", Csv.number(sum), "RON");
        assertThat(sum).isGreaterThanOrEqualTo(new BigDecimal("360.00"));
    }

    @Test
    void anEmptyPeriodGivesTheHeaderAndZeroTotals() throws Exception {
        List<List<String>> journal = parse(download("sales-journal", "2020-01-01", "2020-01-31",
                "jurnal_vanzari_2020-01-01_2020-01-31.csv"));
        assertThat(journal).containsExactly(
                List.of("Serie", "Număr", "Data", "Client", "CUI/CNP", "Total", "Moneda", "Total în Lei", "Status"),
                List.of("TOTAL GENERAL în Lei", "", "", "", "", "", "", "0,00", ""));
        List<List<String>> payments = parse(download("payments", "2020-01-01", "2020-01-31", "incasari_2020-01-01_2020-01-31.csv"));
        assertThat(payments).containsExactly(
                List.of("Data", "Chitanța", "Factura", "Clientul", "Suma", "Moneda"),
                List.of("TOTAL", "", "", "", "0,00", ""));
    }

    @Test
    void thePeriodIsRequiredAndInOrder() throws Exception {
        for (String report : List.of("sales-journal", "payments")) {
            mvc.perform(get("/api/reports/" + report).param("to", "2026-11-30").session(contabil))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error").value("VALIDATION"))
                    .andExpect(jsonPath("$.field").value("from"));
            mvc.perform(get("/api/reports/" + report).param("from", "2026-11-01").session(contabil))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.field").value("to"));
            mvc.perform(get("/api/reports/" + report).param("from", "2026-12-01").param("to", "2026-11-30").session(contabil))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.field").value("from"));
        }
    }

    @Test
    void onlyAdminAndContabilSeeTheReports() throws Exception {
        for (String report : List.of("sales-journal", "payments")) {
            for (String role : List.of("ADMIN", "CONTABIL")) {
                mvc.perform(get("/api/reports/" + report).param("from", "2026-11-01").param("to", "2026-11-30")
                                .session(fx.sessionFor(role)))
                        .andExpect(status().isOk());
            }
            mvc.perform(get("/api/reports/" + report).param("from", "2026-11-01").param("to", "2026-11-30").session(operator))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("FORBIDDEN"));
            mvc.perform(get("/api/reports/" + report).param("from", "2026-11-01").param("to", "2026-11-30"))
                    .andExpect(status().isUnauthorized());
        }
    }
}
