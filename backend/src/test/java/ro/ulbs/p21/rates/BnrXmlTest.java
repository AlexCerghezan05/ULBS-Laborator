package ro.ulbs.p21.rates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** XML-ul oficial BNR, salvat (fără rețea): doar EUR și USD, cu data din Cube (D-008). */
class BnrXmlTest {

    static byte[] saved() throws java.io.IOException {
        try (InputStream in = BnrXmlTest.class.getResourceAsStream("/bnr/nbrfxrates10days-2026-11-27.xml")) {
            return in.readAllBytes();
        }
    }

    @Test
    void readsEurAndUsdForEachDayOfTheSavedFile() throws Exception {
        List<BnrXml.Rate> rates = BnrXml.parse(saved());

        assertThat(rates).hasSize(20);
        assertThat(rates).extracting(BnrXml.Rate::currency).containsOnly("EUR", "USD");
        assertThat(rates).contains(
                new BnrXml.Rate(LocalDate.of(2026, 11, 27), "EUR", new BigDecimal("5.3434")),
                new BnrXml.Rate(LocalDate.of(2026, 11, 27), "USD", new BigDecimal("4.8743")),
                new BnrXml.Rate(LocalDate.of(2026, 11, 16), "EUR", new BigDecimal("5.3494")));
    }

    @Test
    void refusesADoctype() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><DataSet>&e;</DataSet>";
        assertThatThrownBy(() -> BnrXml.parse(xml.getBytes(StandardCharsets.UTF_8))).isInstanceOf(BnrXml.InvalidXmlException.class);
    }

    @Test
    void refusesSomethingThatIsNotTheBnrXml() {
        assertThatThrownBy(() -> BnrXml.parse("<html><body>BNR</body></html>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BnrXml.InvalidXmlException.class);
        assertThatThrownBy(() -> BnrXml.parse("not xml".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BnrXml.InvalidXmlException.class);
    }
}
