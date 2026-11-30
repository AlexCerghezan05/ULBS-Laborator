package ro.ulbs.p21.invoices;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XPathCompiler;
import net.sf.saxon.s9api.XdmDestination;
import net.sf.saxon.s9api.XdmItem;
import net.sf.saxon.s9api.XdmNode;
import net.sf.saxon.s9api.XsltExecutable;
import net.sf.saxon.s9api.XsltTransformer;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Validarea XML-ului e-Factura (D-057): schema UBL 2.1 (OASIS), apoi schematron-ul CIUS-RO 1.0.9
 * (ANAF, cu regulile EN 16931 pe care se bazează) și schematron-ul EN 16931 1.3.17 (CEN). Sursele
 * și versiunile: {@code src/test/resources/efactura/SOURCES.md}. Doar erorile {@code fatal} fac
 * documentul invalid; avertismentele apar în raport.
 */
final class EFacturaValidator {

    static final String UBL_XSD = "/efactura/ubl-2.1/xsd/maindoc/UBL-Invoice-2.1.xsd";
    static final String CIUS_RO = "/efactura/ciusro-1.0.9/EN16931-CIUS_RO-UBL-validation.xslt";
    static final String EN16931 = "/efactura/en16931-1.3.17/EN16931-UBL-validation.xslt";

    private static final Processor SAXON = new Processor(false);
    private static final Map<String, XsltExecutable> COMPILED = new ConcurrentHashMap<>();
    private static Schema schema;

    /** O regulă încălcată: id-ul (de ex. BR-CO-17), {@code fatal} sau {@code warning}, locul și textul. */
    record Finding(String source, String id, String flag, String location, String text) {
        boolean fatal() {
            return !"warning".equals(flag) && !"information".equals(flag);
        }
    }

    record Result(List<Finding> findings) {
        List<Finding> fatal() {
            return findings.stream().filter(Finding::fatal).toList();
        }

        boolean valid() {
            return fatal().isEmpty();
        }

        /** Raportul text pentru docs/validation/. */
        String report(String title) {
            StringBuilder sb = new StringBuilder();
            sb.append(title).append('\n');
            sb.append("Validare locală: UBL 2.1 XSD (OASIS) · CIUS-RO 1.0.9 (ANAF) · EN 16931 1.3.17 (CEN)\n");
            sb.append("Rezultat: ").append(valid() ? "VALID" : "INVALID")
                    .append(" (").append(fatal().size()).append(" erori fatale, ")
                    .append(findings.size() - fatal().size()).append(" avertismente)\n");
            for (String source : List.of("UBL 2.1 XSD", "CIUS-RO 1.0.9", "EN 16931 1.3.17")) {
                List<Finding> f = findings.stream().filter(x -> x.source().equals(source)).toList();
                sb.append("\n[").append(source).append("] ")
                        .append(f.isEmpty() ? "fără erori și fără avertismente" : f.size() + " constatări").append('\n');
                for (Finding x : f) {
                    sb.append("  - ").append(x.flag()).append(' ').append(x.id()).append(" @ ").append(x.location())
                            .append("\n    ").append(x.text().replaceAll("\\s+", " ").strip()).append('\n');
                }
            }
            return sb.toString();
        }
    }

    private EFacturaValidator() {
    }

    static Result validate(byte[] xml) {
        List<Finding> findings = new ArrayList<>(xsd(xml));
        findings.addAll(schematron("CIUS-RO 1.0.9", CIUS_RO, xml));
        findings.addAll(schematron("EN 16931 1.3.17", EN16931, xml));
        return new Result(findings);
    }

    static List<Finding> xsd(byte[] xml) {
        List<Finding> findings = new ArrayList<>();
        try {
            var validator = schema().newValidator();
            validator.setErrorHandler(new ErrorHandler() {
                public void warning(SAXParseException e) {
                    findings.add(finding(e, "warning"));
                }

                public void error(SAXParseException e) {
                    findings.add(finding(e, "fatal"));
                }

                public void fatalError(SAXParseException e) {
                    findings.add(finding(e, "fatal"));
                }
            });
            validator.validate(new StreamSource(new ByteArrayInputStream(xml)));
        } catch (SAXException e) {
            if (findings.isEmpty()) {
                findings.add(new Finding("UBL 2.1 XSD", "XSD", "fatal", "-", e.getMessage()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return findings;
    }

    private static Finding finding(SAXParseException e, String flag) {
        return new Finding("UBL 2.1 XSD", "XSD", flag, "linia " + e.getLineNumber() + ", coloana " + e.getColumnNumber(), e.getMessage());
    }

    private static synchronized Schema schema() throws SAXException {
        if (schema == null) {
            SchemaFactory f = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            schema = f.newSchema(resource(UBL_XSD));
        }
        return schema;
    }

    static List<Finding> schematron(String source, String xslt, byte[] xml) {
        try {
            XsltExecutable exe = COMPILED.computeIfAbsent(xslt, EFacturaValidator::compile);
            XsltTransformer t = exe.load();
            t.setSource(new StreamSource(new ByteArrayInputStream(xml)));
            XdmDestination out = new XdmDestination();
            t.setDestination(out);
            t.transform();
            XdmNode svrl = out.getXdmNode();
            XPathCompiler xp = SAXON.newXPathCompiler();
            xp.declareNamespace("svrl", "http://purl.oclc.org/dsdl/svrl");
            List<Finding> findings = new ArrayList<>();
            for (XdmItem item : xp.evaluate("//svrl:failed-assert | //svrl:successful-report", svrl)) {
                XdmNode n = (XdmNode) item;
                findings.add(new Finding(source,
                        xp.evaluateSingle("string(@id)", n).getStringValue(),
                        xp.evaluateSingle("string(@flag)", n).getStringValue(),
                        xp.evaluateSingle("string(@location)", n).getStringValue(),
                        xp.evaluateSingle("string(svrl:text)", n).getStringValue()));
            }
            return findings;
        } catch (SaxonApiException e) {
            throw new IllegalStateException(e);
        }
    }

    private static XsltExecutable compile(String xslt) {
        try {
            URL url = resource(xslt);
            return SAXON.newXsltCompiler().compile(new StreamSource(url.openStream(), url.toString()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (SaxonApiException e) {
            throw new IllegalStateException(e);
        }
    }

    private static URL resource(String path) {
        URL url = EFacturaValidator.class.getResource(path);
        if (url == null) {
            throw new IllegalStateException("Lipsește " + path);
        }
        return url;
    }
}
