package ro.ulbs.p21.rates;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * XML-ul cu cursurile din ultimele 10 zile bancare (curs.bnr.ro), ca un import să umple și golurile.
 * Adresa e configurabilă (p21.bnr.url): BNR a mai mutat fișierul (www.bnr.ro trimite acum spre prima pagină).
 */
@Component
class HttpBnrSource implements BnrSource {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private final URI url;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build();

    HttpBnrSource(@Value("${p21.bnr.url:https://curs.bnr.ro/nbrfxrates10days.xml}") String url) {
        this.url = URI.create(url);
    }

    @Override
    public byte[] fetch() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(url).timeout(TIMEOUT).header("Accept", "application/xml").GET().build();
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new IOException("BNR a răspuns cu " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("întrerupt", e);
        }
    }
}
