package ro.ulbs.p21.invoices;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** U.M. din factură → codul UN/ECE Rec. 20 din XML (Q-015, Q-048; planul din 30.11.2026, A2). */
class EFacturaXmlTest {

    @Test
    void pieceUnitsMapToH87() {
        for (String unit : new String[] {"1", "buc", "BUC", " buc ", "buc.", "bucată", "bucata"}) {
            assertThat(EFacturaXml.unitCode(unit)).as(unit).isEqualTo("H87");
        }
    }

    @Test
    void anyOtherUnitIsC62() {
        for (String unit : new String[] {"ora", "zi", "km", "set", "2"}) {
            assertThat(EFacturaXml.unitCode(unit)).as(unit).isEqualTo("C62");
        }
    }
}
