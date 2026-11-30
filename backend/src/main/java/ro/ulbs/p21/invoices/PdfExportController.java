package ro.ulbs.p21.invoices;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.LocalDate;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.web.ApiException;

/**
 * PDF-ul facturii sau al storno-ului (D-063, C-002), ca atașament (PATTERN-010). Citire pentru
 * Admin, Operator și Contabil (D-012); proforma nu are PDF.
 */
@RestController
class PdfExportController {

    private static final String ERR = "#/components/schemas/ApiError";

    private final InvoiceRepository repo;

    PdfExportController(InvoiceRepository repo) {
        this.repo = repo;
    }

    @Operation(summary = "PDF-ul unei facturi",
            description = "Factura sau storno-ul emis, după aspectul facturii reale S1, din datele copiate la emitere (D-027, D-063), "
                    + "ca atașament <număr>.pdf. Fontul e încorporat (diacriticele ies corect).")
    @ApiResponse(responseCode = "200", description = "PDF-ul facturii.", content = @Content(mediaType = "application/pdf"))
    @ApiResponse(responseCode = "404", description = "Nu există o factură cu acest id (sau e o proformă).",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/invoices/{id}/pdf")
    ResponseEntity<byte[]> pdf(@PathVariable long id) {
        View view = repo.view(id).filter(v -> "FACTURA".equals(v.docType()) || "STORNO".equals(v.docType()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
        LocalDate originalIssueDate = view.originalInvoice() == null ? null : repo.issueDate(view.originalInvoice().id());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(view.number() + ".pdf").build().toString())
                .body(InvoicePdf.write(view, originalIssueDate));
    }
}
