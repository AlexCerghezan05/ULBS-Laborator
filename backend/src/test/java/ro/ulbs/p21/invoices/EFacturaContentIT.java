package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.sampleId;
import static ro.ulbs.p21.invoices.EFacturaSamplesIT.xml;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import javax.xml.transform.stream.StreamSource;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.XPathCompiler;
import net.sf.saxon.s9api.XdmNode;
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
 * Conținutul XML-ului pentru S1–S5, pe punctele din twist (docs/brief.md): coduri de țară și
 * județ, categoria TVA pe linie și pe total, formatul sumelor, reducerea cu cantitate negativă
 * (S5), persoana fizică fără CNP (D-019), PFA cu CIF fără RO, mențiunea art. 319, U.M. ca cod
 * UN/ECE (Q-048) și BR-CO-17 (D-052).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EFacturaContentIT {

    private static final Processor SAXON = new Processor(false);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private MockHttpSession contabil;

    @BeforeEach
    void setUp() throws Exception {
        contabil = new InvoiceApiFixtures(jdbc, mvc).sessionFor("CONTABIL");
    }

    /** Un document XML și XPath-uri cu prefixele UBL. */
    private record Doc(XdmNode node, XPathCompiler xp) {
        String s(String path) throws Exception {
            return xp.evaluateSingle("string(" + path + ")", node).getStringValue();
        }

        int count(String path) throws Exception {
            return Integer.parseInt(xp.evaluateSingle("count(" + path + ")", node).getStringValue());
        }
    }

    private Doc doc(String series, int number) throws Exception {
        byte[] bytes = xml(mvc, contabil, sampleId(jdbc, series, number));
        XdmNode node = SAXON.newDocumentBuilder().build(new StreamSource(new ByteArrayInputStream(bytes)));
        XPathCompiler xp = SAXON.newXPathCompiler();
        xp.declareNamespace("ubl", "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2");
        xp.declareNamespace("cac", "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2");
        xp.declareNamespace("cbc", "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2");
        return new Doc(node, xp);
    }

    private static final String SUPPLIER = "/ubl:Invoice/cac:AccountingSupplierParty/cac:Party";
    private static final String CUSTOMER = "/ubl:Invoice/cac:AccountingCustomerParty/cac:Party";

    @Test
    void s1HasTheRoCiusHeaderThePfaCustomerAndTheLegalNote() throws Exception {
        Doc d = doc("Aa", 60);

        assertThat(d.s("/ubl:Invoice/cbc:CustomizationID"))
                .isEqualTo("urn:cen.eu:en16931:2017#compliant#urn:efactura.mfinante.ro:CIUS-RO:1.0.1");
        assertThat(d.s("/ubl:Invoice/cbc:ID")).isEqualTo("Aa0060");
        assertThat(d.s("/ubl:Invoice/cbc:IssueDate")).isEqualTo("2026-11-10");
        assertThat(d.s("/ubl:Invoice/cbc:DueDate")).isEqualTo("2026-11-10");
        assertThat(d.s("/ubl:Invoice/cbc:InvoiceTypeCode")).isEqualTo("380");
        assertThat(d.s("/ubl:Invoice/cbc:DocumentCurrencyCode")).isEqualTo("RON");
        assertThat(d.s("/ubl:Invoice/cbc:Note")).isEqualTo(InvoiceApiFixtures.ART_319);

        assertThat(d.s(SUPPLIER + "/cac:PostalAddress/cac:Country/cbc:IdentificationCode")).isEqualTo("RO");
        assertThat(d.s(SUPPLIER + "/cac:PostalAddress/cbc:CountrySubentity")).isEqualTo("RO-SB");
        assertThat(d.s(SUPPLIER + "/cac:PartyTaxScheme/cbc:CompanyID")).isEqualTo("RO12345674");
        assertThat(d.s(SUPPLIER + "/cac:PartyTaxScheme/cac:TaxScheme/cbc:ID")).isEqualTo("VAT");
        assertThat(d.s(SUPPLIER + "/cac:PartyLegalEntity/cbc:CompanyID")).isEqualTo("J2023000123456");

        assertThat(d.s(CUSTOMER + "/cac:PostalAddress/cac:Country/cbc:IdentificationCode")).isEqualTo("RO");
        assertThat(d.s(CUSTOMER + "/cac:PostalAddress/cbc:CountrySubentity")).isEqualTo("RO-SB");
        assertThat(d.s(CUSTOMER + "/cac:PartyLegalEntity/cbc:CompanyID")).as("PFA: CIF fără RO").isEqualTo("76543210");
        assertThat(d.count(CUSTOMER + "/cac:PartyTaxScheme")).as("PFA fără cod de TVA").isZero();
    }

    @Test
    void s1AmountsAndVatCategoryOnLineAndTotal() throws Exception {
        Doc d = doc("Aa", 60);

        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cbc:TaxAmount")).isEqualTo("62.48");
        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cbc:TaxAmount/@currencyID")).isEqualTo("RON");
        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal/cbc:TaxableAmount")).isEqualTo("297.52");
        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal/cac:TaxCategory/cbc:ID")).isEqualTo("S");
        assertThat(new BigDecimal(d.s("/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal/cac:TaxCategory/cbc:Percent")))
                .isEqualByComparingTo("21");
        assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:LineExtensionAmount")).isEqualTo("297.52");
        assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:TaxExclusiveAmount")).isEqualTo("297.52");
        assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:TaxInclusiveAmount")).isEqualTo("360.00");
        assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount")).isEqualTo("360.00");

        String line = "/ubl:Invoice/cac:InvoiceLine[1]";
        assertThat(d.s(line + "/cbc:InvoicedQuantity/@unitCode")).as("„1” → H87").isEqualTo("H87");
        assertThat(d.s(line + "/cbc:LineExtensionAmount")).isEqualTo("297.52");
        assertThat(d.s(line + "/cac:Item/cbc:Name")).isEqualTo("Inchiriere masina 7 zile");
        assertThat(d.s(line + "/cac:Item/cac:ClassifiedTaxCategory/cbc:ID")).isEqualTo("S");
        assertThat(new BigDecimal(d.s(line + "/cac:Price/cbc:PriceAmount"))).isEqualByComparingTo("297.52");
    }

    @Test
    void s2ToS4UseTheirOwnNumbersAndPfaCustomers() throws Exception {
        for (int number : new int[] {56, 67, 68}) {
            Doc d = doc("Aa", number);
            assertThat(d.s("/ubl:Invoice/cbc:ID")).isEqualTo("Aa00" + number);
            assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount")).isEqualTo("600.00");
            assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cbc:TaxAmount")).isEqualTo("104.13");
            assertThat(d.count(CUSTOMER + "/cac:PartyTaxScheme")).isZero();
            assertThat(d.s(CUSTOMER + "/cac:PartyLegalEntity/cbc:CompanyID")).doesNotStartWith("RO");
        }
    }

    @Test
    void s5HasThePrintedNumberThePersonWithoutCnpAndTheReductionLine() throws Exception {
        Doc d = doc("Bolt", 88772);

        assertThat(d.s("/ubl:Invoice/cbc:ID")).as("A1: numărul tipărit pe factura Bolt").isEqualTo("88772");
        assertThat(d.count("/ubl:Invoice/cbc:Note")).as("S5 nu are mențiuni").isZero();
        assertThat(d.s(CUSTOMER + "/cac:PostalAddress/cbc:CountrySubentity")).isEqualTo("RO-B");
        assertThat(d.s(CUSTOMER + "/cac:PostalAddress/cbc:CityName")).isEqualTo("SECTOR1");
        assertThat(d.s(CUSTOMER + "/cac:PartyLegalEntity/cbc:CompanyID")).as("D-019").isEqualTo("0000000000000");
        assertThat(d.count(CUSTOMER + "/cac:PartyTaxScheme")).isZero();

        assertThat(d.count("/ubl:Invoice/cac:InvoiceLine")).isEqualTo(2);
        String reduction = "/ubl:Invoice/cac:InvoiceLine[2]";
        assertThat(new BigDecimal(d.s(reduction + "/cbc:InvoicedQuantity"))).isEqualByComparingTo("-1");
        assertThat(d.s(reduction + "/cbc:InvoicedQuantity/@unitCode")).as("„buc” → H87 (Q-048)").isEqualTo("H87");
        assertThat(d.s(reduction + "/cbc:LineExtensionAmount")).isEqualTo("-1.40");
        assertThat(new BigDecimal(d.s(reduction + "/cac:Price/cbc:PriceAmount"))).as("BR-27").isEqualByComparingTo("1.40");

        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal/cbc:TaxableAmount")).isEqualTo("10.58");
        assertThat(d.s("/ubl:Invoice/cac:TaxTotal/cbc:TaxAmount")).isEqualTo("2.22");
        assertThat(d.s("/ubl:Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount")).isEqualTo("12.80");
    }

    /** BR-CO-17 (D-052): TVA-ul pe cotă se abate cu mai puțin de 1,00 de bază × cotă, pe toate S1–S5. */
    @Test
    void everySampleVatSubtotalIsWithinBrCo17() throws Exception {
        String[][] samples = {{"Aa", "60"}, {"Aa", "56"}, {"Aa", "67"}, {"Aa", "68"}, {"Bolt", "88772"}};
        for (String[] s : samples) {
            Doc d = doc(s[0], Integer.parseInt(s[1]));
            int n = d.count("/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal");
            assertThat(n).isPositive();
            for (int i = 1; i <= n; i++) {
                String sub = "/ubl:Invoice/cac:TaxTotal/cac:TaxSubtotal[" + i + "]";
                BigDecimal base = new BigDecimal(d.s(sub + "/cbc:TaxableAmount"));
                BigDecimal vat = new BigDecimal(d.s(sub + "/cbc:TaxAmount"));
                BigDecimal pct = new BigDecimal(d.s(sub + "/cac:TaxCategory/cbc:Percent"));
                BigDecimal expected = base.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                assertThat(vat.subtract(expected).abs()).as(s[0] + s[1]).isLessThan(BigDecimal.ONE);
            }
        }
    }
}
