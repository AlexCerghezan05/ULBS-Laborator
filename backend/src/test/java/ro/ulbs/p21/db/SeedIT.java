package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seed-ul din db/seed: firma și clientul S1 anonimizate (SAMPLES.md), utilizatorii de test,
 * seriile Aa (CONTOR) și Bolt (EXTERN, D-048) și facturile reale S1–S5 cu sumele exacte (D-047, D-051).
 */
@SpringBootTest
@Transactional
class SeedIT {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void companyIsTheAnonymisedSupplier() {
        assertThat(jdbc.queryForMap("""
                select name, cif, reg_com, city, county_code, vat_payer, vat_on_collection, rounding_rule from company"""))
                .hasSize(8)
                .containsAllEntriesOf(Map.of(
                        "name", "FURNIZOR EXEMPLU S.R.L.", "cif", "RO12345674", "reg_com", "J2023000123456",
                        "city", "Sibiu", "county_code", "RO-SB", "vat_payer", true, "vat_on_collection", false))
                .containsEntry("rounding_rule", "GROSS");
    }

    /** D-052: fiecare linie a facturilor reale are prețul cu TVA și TVA-ul ei, ca pe PDF-uri. */
    @Test
    void linesOfS1ToS5HaveTheirGrossPriceAndVat() {
        assertThat(jdbc.queryForList("""
                select s.name || lpad(i.number::text, s.number_width, '0') || '/' || l.position || ' '
                       || l.gross_unit_price::text || ' ' || l.net_amount::text || ' ' || l.vat_amount::text
                from invoice_line l join invoice i on i.id = l.invoice_id join series s on s.id = i.series_id
                where (s.name = 'Aa' and i.number in (56, 60, 67, 68)) or s.name = 'Bolt'""", String.class))
                .containsExactlyInAnyOrder(
                        "Aa0056/1 600.00 495.87 104.13",
                        "Aa0060/1 360.00 297.52 62.48",
                        "Aa0067/1 600.00 495.87 104.13",
                        "Aa0068/1 600.00 495.87 104.13",
                        "Bolt88772/1 14.50 11.98 2.52",
                        "Bolt88772/2 1.70 -1.40 -0.30");
    }

    @Test
    void oneTestUserPerRole() {
        assertThat(jdbc.queryForList("select username || ':' || role from app_user where username in ('admin', 'operator', 'contabil') order by role",
                String.class)).containsExactly("admin:ADMIN", "contabil:CONTABIL", "operator:OPERATOR");
    }

    @Test
    void seriesAaIsTheOnlyCounterInvoiceSeriesAndThereIsNoProformaSeries() {
        assertThat(jdbc.queryForList("select name from series where doc_type = 'FACTURA' and numbering = 'CONTOR' and number_width = 4",
                String.class)).containsExactly("Aa");
        assertThat(jdbc.queryForObject("select count(*) from series where name = 'Aa' and doc_type = 'PROFORMA'",
                Integer.class)).isZero();
    }

    @Test
    void invoiceS1HasTheRealAmounts() {
        Map<String, Object> s1 = jdbc.queryForMap("""
                select s.name || lpad(i.number::text, s.number_width, '0') as full_number,
                       i.doc_type, i.issue_date::text as issue_date, i.due_date::text as due_date, i.currency,
                       i.net_total::text as net, i.vat_total::text as vat, i.total::text as total,
                       i.total_ron::text as total_ron,
                       i.client_type, i.client_name, i.client_cif, i.client_reg_com,
                       u.full_name as issued_by
                from invoice i join series s on s.id = i.series_id join app_user u on u.id = i.issued_by
                where s.name = 'Aa' and i.fiscal_year = 2026 and i.number = 60""");
        assertThat(s1).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("full_number", "Aa0060"), Map.entry("doc_type", "FACTURA"),
                Map.entry("issue_date", "2026-11-10"), Map.entry("due_date", "2026-11-10"), Map.entry("currency", "RON"),
                Map.entry("net", "297.52"), Map.entry("vat", "62.48"), Map.entry("total", "360.00"),
                Map.entry("total_ron", "360.00"),
                Map.entry("client_type", "PFA"), Map.entry("client_name", "CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA"),
                Map.entry("client_cif", "76543210"), Map.entry("client_reg_com", "F2022000654321"),
                Map.entry("issued_by", "Ion Ionescu")));
    }

    @Test
    void invoiceS1HasOneLineTheVatSummaryAndTheLegalNote() {
        List<String> lines = jdbc.queryForList("""
                select l.name || '|' || l.unit || '|' || l.quantity::text || '|' || l.unit_price::text || '|'
                       || l.discount_percent::text || '|' || l.vat_rate_code || '|' || l.net_amount::text
                from invoice_line l join invoice i on i.id = l.invoice_id join series s on s.id = i.series_id
                where s.name = 'Aa' and i.number = 60 and i.fiscal_year = 2026""", String.class);
        assertThat(lines).containsExactly("Inchiriere masina 7 zile|1|1|297.52|0|S21|297.52");

        assertThat(jdbc.queryForObject("""
                select v.vat_rate_code || ' ' || v.taxable_amount::text || ' ' || v.vat_amount::text
                from invoice_vat_summary v join invoice i on i.id = v.invoice_id join series s on s.id = i.series_id
                where s.name = 'Aa' and i.number = 60 and i.fiscal_year = 2026""", String.class))
                .isEqualTo("S21 297.52 62.48");

        assertThat(jdbc.queryForList("""
                select n.text from invoice_legal_note n join invoice i on i.id = n.invoice_id join series s on s.id = i.series_id
                where s.name = 'Aa' and i.number = 60 and i.fiscal_year = 2026""", String.class))
                .containsExactly("Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.");
    }

    @Test
    void nextNumberInSeriesAaFor2026Is69() {
        Long aa = jdbc.queryForObject("select id from series where name = 'Aa' and doc_type = 'FACTURA'", Long.class);
        DbFixtures fx = new DbFixtures(jdbc);
        assertThat(fx.numberOf(fx.invoice(aa, DbFixtures.AFTER_S5))).isEqualTo(69);
    }

    @Test
    void seriesBoltIsAnExternalInvoiceSeries() {
        assertThat(jdbc.queryForObject("select doc_type || ' ' || numbering || ' ' || number_width from series where name = 'Bolt'",
                String.class)).isEqualTo("FACTURA EXTERN 5");
    }

    /** D-047, D-051: cele cinci facturi reale, cu numerele, datele, clienții și sumele de pe PDF-uri. */
    @Test
    void realInvoicesS1ToS5HaveTheExactAmounts() {
        assertThat(jdbc.queryForList("""
                select s.name || lpad(i.number::text, s.number_width, '0') || '|' || i.issue_date::text || '|'
                       || i.due_date::text || '|' || i.client_type || '|' || i.client_name || '|'
                       || coalesce(i.client_cif, '-') || '|' || coalesce(i.client_reg_com, '-') || '|'
                       || i.net_total::text || '|' || i.vat_total::text || '|' || i.total::text || '|' || i.total_ron::text
                from invoice i join series s on s.id = i.series_id
                where (s.name = 'Aa' and i.number in (56, 60, 67, 68)) or s.name = 'Bolt'""", String.class))
                .containsExactlyInAnyOrder(
                        "Aa0056|2026-11-09|2026-11-09|PFA|CLIENT EXEMPLU DOI PERSOANA FIZICA AUTORIZATA|23456783|F2025000111111|495.87|104.13|600.00|600.00",
                        "Aa0060|2026-11-10|2026-11-10|PFA|CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA|76543210|F2022000654321|297.52|62.48|360.00|360.00",
                        "Aa0067|2026-11-23|2026-11-23|PFA|CLIENT EXEMPLU TREI PERSOANA FIZICA AUTORIZATA|34567892|F2026000222222|495.87|104.13|600.00|600.00",
                        "Aa0068|2026-11-23|2026-11-23|PFA|CLIENT EXEMPLU PATRU PERSOANA FIZICA AUTORIZATA|45678900|F2026000333333|495.87|104.13|600.00|600.00",
                        "Bolt88772|2026-11-28|2026-11-28|PF|Pasager Exemplu|-|-|10.58|2.22|12.80|12.80");
    }

    @Test
    void realInvoicesS2ToS4HaveOneLineTheVatSummaryAndTheLegalNote() {
        for (int number : new int[] {56, 67, 68}) {
            String where = " join invoice i on i.id = x.invoice_id join series s on s.id = i.series_id"
                    + " where s.name = 'Aa' and i.fiscal_year = 2026 and i.number = " + number;
            assertThat(jdbc.queryForList("""
                    select x.name || '|' || x.unit || '|' || x.quantity::text || '|' || x.unit_price::text || '|'
                           || x.discount_percent::text || '|' || x.vat_rate_code || '|' || x.net_amount::text
                    from invoice_line x""" + where, String.class))
                    .containsExactly("Inchiriere masina 7 zile|1|1|495.87|0|S21|495.87");
            assertThat(jdbc.queryForObject("""
                    select x.vat_rate_code || ' ' || x.taxable_amount::text || ' ' || x.vat_amount::text
                    from invoice_vat_summary x""" + where, String.class)).isEqualTo("S21 495.87 104.13");
            assertThat(jdbc.queryForList("select x.text from invoice_legal_note x" + where, String.class))
                    .containsExactly("Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.");
        }
    }

    /** D-049: reducerea de pe S5 e cantitate negativă × preț pozitiv; TVA-ul pe cotă e 2.22 pe 10.58. */
    @Test
    void invoiceS5HasTheFareTheReductionLineAndTheVatSummary() {
        String where = " join invoice i on i.id = x.invoice_id join series s on s.id = i.series_id"
                + " where s.name = 'Bolt' and i.number = 88772";
        assertThat(jdbc.queryForList("""
                select x.position || '|' || x.name || '|' || x.quantity::text || '|' || x.unit_price::text || '|'
                       || x.discount_percent::text || '|' || x.vat_rate_code || '|' || x.net_amount::text
                from invoice_line x""" + where + " order by x.position", String.class))
                .containsExactly("1|Tarif de călătorie|1|11.98|0|S21|11.98", "2|Reducere|-1|1.40|0|S21|-1.40");
        assertThat(jdbc.queryForObject("""
                select x.vat_rate_code || ' ' || x.taxable_amount::text || ' ' || x.vat_amount::text
                from invoice_vat_summary x""" + where, String.class)).isEqualTo("S21 10.58 2.22");
        assertThat(jdbc.queryForObject("select i.client_county_code || ' ' || i.client_city from invoice i join series s on s.id = i.series_id"
                + " where s.name = 'Bolt' and i.number = 88772", String.class)).isEqualTo("RO-B SECTOR1");
    }

    @Test
    void invoiceS1LineAndVatSummaryCarryThe21PercentRate() {
        assertThat(jdbc.queryForList("""
                select x.vat_percent::text || ' ' || x.vat_category_code from (
                    select l.invoice_id, l.vat_percent, l.vat_category_code from invoice_line l
                    union all
                    select v.invoice_id, v.vat_percent, v.vat_category_code from invoice_vat_summary v) x
                join invoice i on i.id = x.invoice_id join series s on s.id = i.series_id
                where s.name = 'Aa' and i.number = 60 and i.fiscal_year = 2026""", String.class))
                .containsExactly("21.00 S", "21.00 S");
    }
}
