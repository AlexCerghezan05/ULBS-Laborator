package ro.ulbs.p21.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Cifra de control a CIF-ului (cheia 753217532) și a CNP-ului (cheia 279146358279). */
class RoIdsTest {

    @Test
    void validCifsPass() {
        for (String cif : new String[] {"12345674", "RO12345674", "76543210", "23456783", "34567892", "45678900", "31228", "108", "1234567897"}) {
            assertThat(RoIds.validCif(cif)).as(cif).isTrue();
        }
    }

    @Test
    void cifsWithAWrongControlDigitOrFormatFail() {
        for (String cif : new String[] {"12345678", "RO12345675", "76543211", "1", "12345678901", "RO", "12A45674", "ro12345674", "", " 12345674"}) {
            assertThat(RoIds.validCif(cif)).as(cif).isFalse();
        }
    }

    @Test
    void validCnpsPass() {
        for (String cnp : new String[] {"1850101320017", "2960215400128", "5000101123457"}) {
            assertThat(RoIds.validCnp(cnp)).as(cnp).isTrue();
        }
    }

    /** D-069: 13 zerouri e convenția ANAF pentru persoana fizică fără CNP (D-019), acceptată explicit. */
    @Test
    void thirteenZerosIsTheNoCnpConvention() {
        assertThat(RoIds.NO_CNP).isEqualTo("0000000000000");
        assertThat(RoIds.validCnp("0000000000000")).isTrue();
        assertThat(RoIds.validCnp("000000000000")).isFalse();
    }

    @Test
    void cnpsWithAWrongControlDigitOrFormatFail() {
        for (String cnp : new String[] {"1850101320014", "2960215400120", "185010132001", "18501013200170", "185010132001A", ""}) {
            assertThat(RoIds.validCnp(cnp)).as(cnp).isFalse();
        }
    }
}
