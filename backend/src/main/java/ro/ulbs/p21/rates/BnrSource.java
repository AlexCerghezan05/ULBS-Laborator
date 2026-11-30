package ro.ulbs.p21.rates;

import java.io.IOException;

/** De unde vine XML-ul BNR: HTTP în aplicație, fișierul salvat în teste (fără rețea). */
@FunctionalInterface
public interface BnrSource {

    byte[] fetch() throws IOException;
}
