package ro.ulbs.p21.rates;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * XML-ul cursurilor BNR (nbrfxrates.xml, nbrfxrates10days.xml): un Cube pe zi, cu Rate pe monedă.
 * Doar EUR și USD, monedele facturilor (D-008). Parsat cu DOM din JDK, fără DTD și fără entități
 * externe; elementele se caută după nume, indiferent de namespace (BNR l-a schimbat din http în https).
 */
final class BnrXml {

    static final Set<String> CURRENCIES = Set.of("EUR", "USD");

    record Rate(LocalDate date, String currency, BigDecimal rate) {
    }

    static final class InvalidXmlException extends Exception {
        InvalidXmlException(Throwable cause) {
            super("XML-ul BNR nu s-a putut citi", cause);
        }
    }

    private BnrXml() {
    }

    static List<Rate> parse(byte[] xml) throws InvalidXmlException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Document d = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            if (!"DataSet".equals(d.getDocumentElement().getLocalName())) {
                throw new IllegalArgumentException("nu e XML-ul BNR: " + d.getDocumentElement().getLocalName());
            }
            List<Rate> rates = new ArrayList<>();
            NodeList cubes = d.getElementsByTagNameNS("*", "Cube");
            for (int i = 0; i < cubes.getLength(); i++) {
                Element cube = (Element) cubes.item(i);
                LocalDate date = LocalDate.parse(cube.getAttribute("date"));
                NodeList list = cube.getElementsByTagNameNS("*", "Rate");
                for (int j = 0; j < list.getLength(); j++) {
                    Element r = (Element) list.item(j);
                    String currency = r.getAttribute("currency");
                    if (!CURRENCIES.contains(currency)) {
                        continue;
                    }
                    // EUR și USD vin fără multiplicator; cu unul, cursul ar fi pentru 100 de unități.
                    if (!r.getAttribute("multiplier").isEmpty()) {
                        throw new IllegalArgumentException("multiplicator neașteptat la " + currency);
                    }
                    BigDecimal value = new BigDecimal(r.getTextContent().strip());
                    if (value.signum() <= 0 || value.scale() > 4) {
                        throw new IllegalArgumentException("curs invalid la " + currency + ": " + value);
                    }
                    rates.add(new Rate(date, currency, value));
                }
            }
            if (rates.isEmpty()) {
                throw new IllegalArgumentException("niciun curs EUR sau USD");
            }
            return rates;
        } catch (Exception e) {
            throw new InvalidXmlException(e);
        }
    }
}
