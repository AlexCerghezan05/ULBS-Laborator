package ro.ulbs.p21.invoices;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Factura emisă ca XML e-Factura: UBL 2.1 Invoice conform CIUS-RO (D-009), construit cu DOM din
 * JDK, fără concatenare de stringuri. Datele sunt copia de la emitere (D-027). Validarea rulează
 * în teste (D-057): UBL 2.1 XSD, CIUS-RO 1.0.9 și EN 16931 1.3.17.
 */
final class EFacturaXml {

    static final String CUSTOMIZATION_ID = "urn:cen.eu:en16931:2017#compliant#urn:efactura.mfinante.ro:CIUS-RO:1.0.1";
    /** D-019: persoana fizică fără CNP. */
    static final String NO_CNP = "0000000000000";

    private static final String UBL = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    private static final String CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    /** U.M. care înseamnă „bucată” pe facturile reale (Q-015: „1”; Q-048: „buc”). */
    private static final Set<String> PIECE_UNITS = Set.of("1", "buc", "buc.", "bucata", "bucată");

    record Party(String type, String name, String cif, String regCom, String cnp, String address, String city, String countyCode) {
    }

    record Line(int position, String name, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent,
                String vatCategoryCode, BigDecimal vatPercent, BigDecimal netAmount) {
    }

    record Vat(String vatCategoryCode, BigDecimal vatPercent, BigDecimal taxableAmount, BigDecimal vatAmount) {
    }

    /**
     * id = numărul de pe factură (BT-1); fileName = numărul din aplicație, unic între serii.
     * precedingId și precedingDate: pe un storno, factura stornată (BT-25, BT-26; D-059); altfel null.
     * vatTotalRon: TVA-ul în RON al unei facturi în valută (BT-111, D-062); null în RON.
     */
    record Invoice(String id, String fileName, LocalDate issueDate, LocalDate dueDate, String currency, Party supplier,
                   Party client, List<Line> lines, List<Vat> vat, BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total,
                   BigDecimal vatTotalRon, List<String> notes, String precedingId, LocalDate precedingDate) {

        /** Factura în RON, fără TVA în altă monedă. */
        Invoice(String id, String fileName, LocalDate issueDate, LocalDate dueDate, String currency, Party supplier,
                Party client, List<Line> lines, List<Vat> vat, BigDecimal netTotal, BigDecimal vatTotal, BigDecimal total,
                List<String> notes, String precedingId, LocalDate precedingDate) {
            this(id, fileName, issueDate, dueDate, currency, supplier, client, lines, vat, netTotal, vatTotal, total, null, notes,
                    precedingId, precedingDate);
        }
    }

    private EFacturaXml() {
    }

    /** U.M. → cod UN/ECE Rec. 20: bucata e H87, orice altă U.M. e C62 („unitate”), fără refuz (A2). */
    static String unitCode(String unit) {
        return PIECE_UNITS.contains(unit.strip().toLowerCase(Locale.ROOT)) ? "H87" : "C62";
    }

    static byte[] write(Invoice inv) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultInstance();
            f.setNamespaceAware(true);
            Document d = f.newDocumentBuilder().newDocument();
            Element root = d.createElementNS(UBL, "Invoice");
            root.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns", UBL);
            root.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:cac", CAC);
            root.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:cbc", CBC);
            d.appendChild(root);

            cbc(root, "CustomizationID", CUSTOMIZATION_ID);
            cbc(root, "ID", inv.id());
            cbc(root, "IssueDate", inv.issueDate().toString());
            cbc(root, "DueDate", inv.dueDate().toString());
            cbc(root, "InvoiceTypeCode", "380");
            for (String note : inv.notes()) {
                cbc(root, "Note", note);
            }
            cbc(root, "DocumentCurrencyCode", inv.currency());
            // D-062: la o factură în valută, TVA-ul se declară și în RON (BT-6, BT-111; CIUS-RO, BR-53).
            if (inv.vatTotalRon() != null) {
                cbc(root, "TaxCurrencyCode", "RON");
            }
            // D-059: storno-ul e o factură 380 cu cantități negative, cu trimitere la factura stornată.
            if (inv.precedingId() != null) {
                Element ref = cac(cac(root, "BillingReference"), "InvoiceDocumentReference");
                cbc(ref, "ID", inv.precedingId());
                cbc(ref, "IssueDate", inv.precedingDate().toString());
            }
            party(cac(root, "AccountingSupplierParty"), inv.supplier(), true);
            party(cac(root, "AccountingCustomerParty"), inv.client(), false);

            Element taxTotal = cac(root, "TaxTotal");
            amount(taxTotal, "TaxAmount", inv.vatTotal(), inv.currency());
            for (Vat v : inv.vat()) {
                Element sub = cac(taxTotal, "TaxSubtotal");
                amount(sub, "TaxableAmount", v.taxableAmount(), inv.currency());
                amount(sub, "TaxAmount", v.vatAmount(), inv.currency());
                taxCategory(cac(sub, "TaxCategory"), v.vatCategoryCode(), v.vatPercent(), true);
            }
            if (inv.vatTotalRon() != null) {
                amount(cac(root, "TaxTotal"), "TaxAmount", inv.vatTotalRon(), "RON");
            }

            Element totals = cac(root, "LegalMonetaryTotal");
            BigDecimal lineSum = inv.lines().stream().map(Line::netAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            amount(totals, "LineExtensionAmount", lineSum, inv.currency());
            amount(totals, "TaxExclusiveAmount", inv.netTotal(), inv.currency());
            amount(totals, "TaxInclusiveAmount", inv.total(), inv.currency());
            amount(totals, "PayableAmount", inv.total(), inv.currency());

            for (Line l : inv.lines()) {
                line(cac(root, "InvoiceLine"), l, inv.currency());
            }
            return serialize(d);
        } catch (ParserConfigurationException | TransformerException e) {
            throw new IllegalStateException("XML-ul e-Factura nu s-a putut genera", e);
        }
    }

    /**
     * Furnizorul: cod de TVA cu RO (BT-31) și Reg. com. (BT-30). Clientul: cod de TVA doar dacă CIF-ul
     * are RO (BT-48); altfel CIF-ul fără RO (PFA) sau CNP-ul, ori 13 zerouri (D-019), ca BT-47.
     */
    private static void party(Element parent, Party p, boolean supplier) {
        Element party = cac(parent, "Party");
        Element address = cac(party, "PostalAddress");
        cbc(address, "StreetName", p.address());
        cbc(address, "CityName", p.city());
        cbc(address, "CountrySubentity", p.countyCode());
        cbc(cac(address, "Country"), "IdentificationCode", "RO");

        String vatId = supplier ? (p.cif().startsWith("RO") ? p.cif() : "RO" + p.cif())
                : (p.cif() != null && p.cif().startsWith("RO") ? p.cif() : null);
        if (vatId != null) {
            Element taxScheme = cac(party, "PartyTaxScheme");
            cbc(taxScheme, "CompanyID", vatId);
            cbc(cac(taxScheme, "TaxScheme"), "ID", "VAT");
        }
        Element legal = cac(party, "PartyLegalEntity");
        cbc(legal, "RegistrationName", p.name());
        String legalId;
        if (supplier) {
            legalId = p.regCom();
        } else if ("PF".equals(p.type())) {
            legalId = p.cnp() == null ? NO_CNP : p.cnp();
        } else {
            legalId = vatId == null ? p.cif() : null;
        }
        if (legalId != null) {
            cbc(legal, "CompanyID", legalId);
        }
    }

    /** Discountul procentual (D-049) apare ca reducere pe linie: valoarea înainte de discount − valoarea liniei. */
    private static void line(Element line, Line l, String currency) {
        cbc(line, "ID", Integer.toString(l.position()));
        cbc(line, "InvoicedQuantity", plain(l.quantity())).setAttribute("unitCode", unitCode(l.unit()));
        amount(line, "LineExtensionAmount", l.netAmount(), currency);
        if (l.discountPercent().signum() > 0) {
            BigDecimal allowance = l.quantity().multiply(l.unitPrice()).setScale(2, java.math.RoundingMode.HALF_UP)
                    .subtract(l.netAmount());
            // Pe un storno cantitatea e negativă, deci și reducerea: Amount e negativ, ca valoarea liniei.
            if (allowance.signum() != 0) {
                Element ac = cac(line, "AllowanceCharge");
                cbc(ac, "ChargeIndicator", "false");
                cbc(ac, "AllowanceChargeReasonCode", "95");
                cbc(ac, "AllowanceChargeReason", "Discount " + plain(l.discountPercent()) + "%");
                amount(ac, "Amount", allowance, currency);
            }
        }
        Element item = cac(line, "Item");
        cbc(item, "Name", l.name());
        taxCategory(cac(item, "ClassifiedTaxCategory"), l.vatCategoryCode(), l.vatPercent(), false);
        Element price = cac(line, "Price");
        BigDecimal unitPrice = l.unitPrice().scale() < 2 ? l.unitPrice().setScale(2) : l.unitPrice();
        cbc(price, "PriceAmount", unitPrice.toPlainString()).setAttribute("currencyID", currency);
    }

    /** Categoria TVA (D-020); taxarea inversă are motivul VATEX-EU-AE în totalul pe cote (BR-AE-10). */
    private static void taxCategory(Element category, String code, BigDecimal percent, boolean subtotal) {
        cbc(category, "ID", code);
        cbc(category, "Percent", plain(percent));
        if (subtotal && "AE".equals(code)) {
            cbc(category, "TaxExemptionReasonCode", "VATEX-EU-AE");
        }
        cbc(cac(category, "TaxScheme"), "ID", "VAT");
    }

    private static void amount(Element parent, String name, BigDecimal value, String currency) {
        cbc(parent, name, value.setScale(2).toPlainString()).setAttribute("currencyID", currency);
    }

    private static String plain(BigDecimal value) {
        return value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static Element cac(Element parent, String name) {
        Element e = parent.getOwnerDocument().createElementNS(CAC, "cac:" + name);
        parent.appendChild(e);
        return e;
    }

    private static Element cbc(Element parent, String name, String text) {
        Element e = parent.getOwnerDocument().createElementNS(CBC, "cbc:" + name);
        e.setTextContent(text);
        parent.appendChild(e);
        return e;
    }

    private static byte[] serialize(Document d) throws TransformerException {
        // Implementarea din JDK, explicit: în teste Saxon e pe classpath și ar înlocui serializarea din producție.
        TransformerFactory tf = TransformerFactory.newDefaultInstance();
        tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        Transformer t = tf.newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        t.setOutputProperty(OutputKeys.INDENT, "yes");
        t.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        t.transform(new DOMSource(d), new StreamResult(out));
        return out.toByteArray();
    }
}
