package ro.ulbs.p21.products;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Catalogul de produse/servicii pentru formularul de factură (D-021, C-002): căutare și creare
 * simplă. Prețul e cu TVA (D-055), ca pe linia de factură (D-052); cota vine din vat_rate (D-020).
 */
@RestController
class ProductController {

    record Product(long id, String name, String unit, BigDecimal grossUnitPrice, String vatRateCode) {
    }

    record NewProduct(String name, String unit, BigDecimal grossUnitPrice, String vatRateCode) {
    }

    private static final String COLUMNS = "id, name, unit, gross_unit_price, vat_rate_code";
    private static final String EXAMPLE =
            "{\"id\":1,\"name\":\"Inchiriere masina 7 zile\",\"unit\":\"buc\",\"grossUnitPrice\":360.00,\"vatRateCode\":\"S21\"}";

    private final JdbcTemplate jdbc;

    ProductController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Operation(summary = "Caută produse", description = "Produsele active după denumire (text, fără majuscule), cel mult 20.")
    @ApiResponse(responseCode = "200", description = "Produsele găsite.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "[" + EXAMPLE + "]")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/products")
    List<Product> search(@RequestParam(required = false) String q) {
        String like = "%" + (q == null ? "" : q.strip().toLowerCase(Locale.ROOT)) + "%";
        return jdbc.query("select " + COLUMNS + " from product where active and lower(name) like ? order by name, id limit 20",
                new DataClassRowMapper<>(Product.class), like);
    }

    @Operation(summary = "Produs nou", description = "Prețul unitar cu TVA, cel mult 4 zecimale (D-031, D-055).")
    @ApiResponse(responseCode = "201", description = "Produsul creat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Product.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = "#/components/schemas/ApiError"),
            examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"grossUnitPrice\"}")))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/products")
    ResponseEntity<Product> create(@RequestBody NewProduct body) {
        String name = Check.text(body.name(), 300, "name");
        String unit = Check.text(body.unit(), 16, "unit");
        BigDecimal price = Check.decimal(body.grossUnitPrice(), 4, "grossUnitPrice");
        if (price.signum() < 0) {
            throw ApiException.invalid("grossUnitPrice");
        }
        if (body.vatRateCode() == null
                || jdbc.queryForObject("select count(*) from vat_rate where code = ?", Integer.class, body.vatRateCode()) == 0) {
            throw ApiException.invalid("vatRateCode");
        }
        Product created = jdbc.queryForObject(
                "insert into product (name, unit, gross_unit_price, vat_rate_code) values (?, ?, ?, ?) returning " + COLUMNS,
                new DataClassRowMapper<>(Product.class), name, unit, price, body.vatRateCode());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
