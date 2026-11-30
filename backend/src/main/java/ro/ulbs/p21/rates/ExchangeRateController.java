package ro.ulbs.p21.rates;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.web.ApiException;

/** Cursurile BNR (C-002, DS-p21-exchange-rates): citire pentru toate rolurile, importul manual doar pentru Admin. */
@RestController
class ExchangeRateController {

    private static final String ERR = "#/components/schemas/ApiError";

    private final ExchangeRateService rates;
    private final BnrImportService importer;

    ExchangeRateController(ExchangeRateService rates, BnrImportService importer) {
        this.rates = rates;
        this.importer = importer;
    }

    @Operation(summary = "Cursurile BNR",
            description = "EUR și USD pe zile, cele mai noi primele (days: 1–366, implicit 30), și ultima încercare de import "
                    + "(AUTO sau MANUAL; o rulare fără cursuri noi e OK cu imported 0; message: codul erorii).")
    @ApiResponse(responseCode = "200", description = "Cursurile.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    {"rates":[{"date":"2026-11-27","EUR":5.3434,"USD":4.8743}],"lastImport":{"at":"2026-11-30T13:45:00+02:00",\
                    "trigger":"AUTO","status":"OK","imported":0,"latestDate":"2026-11-27","message":null}}""")))
    @ApiResponse(responseCode = "422", description = "days în afara intervalului.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"days\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/exchange-rates")
    Map<String, Object> list(@RequestParam(defaultValue = "30") int days) {
        if (days < 1 || days > 366) {
            throw ApiException.invalid("days");
        }
        List<Map<String, Object>> list = rates.latest(days).stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", d.date());
            m.put("EUR", d.eur());
            m.put("USD", d.usd());
            return m;
        }).toList();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("rates", list);
        body.put("lastImport", rates.lastImport().orElse(null));
        return body;
    }

    @Operation(summary = "Importă acum cursurile BNR",
            description = "Descarcă XML-ul BNR cu ultimele 10 zile bancare și adaugă cursurile EUR și USD care lipsesc (Admin).")
    @ApiResponse(responseCode = "200", description = "Importul a reușit; imported poate fi 0.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "{\"imported\":2,\"latestDate\":\"2026-11-27\"}")))
    @ApiResponse(responseCode = "502", description = "BNR nu a răspuns sau XML-ul nu s-a putut citi; încercarea e în lastImport.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "BNR_UNAVAILABLE", value = "{\"error\":\"BNR_UNAVAILABLE\"}")))
    @PreAuthorize(Access.ADMIN)
    @PostMapping("/api/exchange-rates/import")
    BnrImportService.Result importNow() {
        return importer.run(BnrImportService.MANUAL);
    }
}
