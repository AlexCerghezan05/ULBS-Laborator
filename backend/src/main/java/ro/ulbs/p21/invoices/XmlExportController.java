package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.web.ApiException;

/**
 * Exportul e-Factura (D-009, C-002): XML-ul unei facturi și arhiva ZIP pentru filtrele listei.
 * Citire pentru Admin, Operator și Contabil (D-012). Doar facturile (FACTURA); storno-ul și
 * proforma vin cu pașii lor.
 */
@RestController
class XmlExportController {

    private static final String ERR = "#/components/schemas/ApiError";
    private static final MediaType ZIP = MediaType.parseMediaType("application/zip");

    private final InvoiceRepository repo;

    XmlExportController(InvoiceRepository repo) {
        this.repo = repo;
    }

    @Operation(summary = "XML-ul e-Factura al unei facturi",
            description = "UBL 2.1 conform CIUS-RO, din datele copiate la emitere (D-027), ca atașament <număr>.xml.")
    @ApiResponse(responseCode = "200", description = "XML-ul facturii.", content = @Content(mediaType = "application/xml"))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices/{id}/xml")
    ResponseEntity<byte[]> one(@PathVariable long id) {
        EFacturaXml.Invoice invoice = repo.xmlInvoice(id).orElseThrow(XmlExportController::notFound);
        return attachment(EFacturaXml.write(invoice), invoice.fileName() + ".xml", MediaType.APPLICATION_XML);
    }

    @Operation(summary = "Exportul XML în lot",
            description = "Arhivă ZIP cu XML-ul fiecărei facturi care respectă filtrele listei: q (denumirea sau CIF-ul clientului), "
                    + "from și to (data emiterii, AAAA-LL-ZZ, obligatorii).")
    @ApiResponse(responseCode = "200", description = "Arhiva facturi_<from>_<to>.zip.", content = @Content(mediaType = "application/zip"))
    @ApiResponse(responseCode = "404", description = "Nicio factură pentru aceste filtre.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "422", description = "Perioada lipsește; field e numele ei.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"from\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices/xml")
    ResponseEntity<byte[]> zip(@RequestParam(required = false) String q, @RequestParam(required = false) LocalDate from,
                               @RequestParam(required = false) LocalDate to) {
        if (from == null) {
            throw ApiException.invalid("from");
        }
        if (to == null) {
            throw ApiException.invalid("to");
        }
        String query = q == null || q.isBlank() ? null : q.strip().toLowerCase(Locale.ROOT);
        List<Long> ids = repo.xmlInvoiceIds(query, from, to);
        if (ids.isEmpty()) {
            throw notFound();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (long id : ids) {
                EFacturaXml.Invoice invoice = repo.xmlInvoice(id).orElseThrow();
                zip.putNextEntry(new ZipEntry(invoice.fileName() + ".xml"));
                zip.write(EFacturaXml.write(invoice));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return attachment(out.toByteArray(), "facturi_" + from + "_" + to + ".zip", ZIP);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    private static ResponseEntity<byte[]> attachment(byte[] body, String fileName, MediaType type) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .body(body);
    }
}
