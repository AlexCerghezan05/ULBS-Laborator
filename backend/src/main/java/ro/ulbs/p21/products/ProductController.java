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
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.Access;
import ro.ulbs.p21.web.ApiException;
import ro.ulbs.p21.web.Check;

/**
 * Catalogul de produse/servicii (D-021, C-002): căutarea din formularul de factură și ecranul
 * Produse (DS-p21-products) cu lista, crearea și editarea. Prețul e cu TVA (D-055), ca pe linia de
 * factură (D-052); cota vine din vat_rate (D-020). Aceeași denumire, fără majuscule, e o dublură
 * (D-070). Fără ștergere: produsul se dezactivează la editare (D-071).
 */
@RestController
class ProductController {

    record Product(long id, String name, String unit, BigDecimal grossUnitPrice, String vatRateCode, boolean active) {
    }

    record ListedProduct(long id, String name, String unit, BigDecimal grossUnitPrice, String vatRateCode, BigDecimal vatPercent,
                         boolean active) {
    }

    record NewProduct(String name, String unit, BigDecimal grossUnitPrice, String vatRateCode, Boolean active) {
    }

    record Page(List<ListedProduct> items, long total, int page, int pageSize) {
    }

    private record Valid(String name, String unit, BigDecimal price, String vatRateCode) {
    }

    static final int PAGE_SIZE = 50;
    /** Cheia lock-ului de tranzacție pentru verificarea dublurilor (D-070). */
    private static final long DUPLICATE_LOCK = 0x5032_31_50524FL;
    private static final String COLUMNS = "id, name, unit, gross_unit_price, vat_rate_code, active";
    private static final String ERR = "#/components/schemas/ApiError";
    private static final String EXAMPLE =
            "{\"id\":1,\"name\":\"Inchiriere masina 7 zile\",\"unit\":\"buc\",\"grossUnitPrice\":360.00,\"vatRateCode\":\"S21\",\"active\":true}";
    private static final String DUPLICATE_EXAMPLE = "{\"error\":\"PRODUCT_DUPLICATE\"}";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    ProductController(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Operation(summary = "Caută produse", description = "Pentru formularul de factură: produsele active după denumire (text, fără majuscule), cel mult 20.")
    @ApiResponse(responseCode = "200", description = "Produsele găsite.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "[" + EXAMPLE + "]")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/products")
    List<Product> search(@RequestParam(required = false) String q) {
        String like = "%" + (q == null ? "" : q.strip().toLowerCase(Locale.ROOT)) + "%";
        return jdbc.query("select " + COLUMNS + " from product where active and lower(name) like ? order by name, id limit 20",
                new DataClassRowMapper<>(Product.class), like);
    }

    @Operation(summary = "Lista produselor", description = "Ecranul Produse: după denumire, câte 50 pe pagină, cu procentul cotei. q: denumirea; "
            + "inactive=true arată și produsele dezactivate.")
    @ApiResponse(responseCode = "200", description = "O pagină de produse.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = """
                    {"items":[{"id":1,"name":"Inchiriere masina 7 zile","unit":"buc","grossUnitPrice":360.00,"vatRateCode":"S21",\
                    "vatPercent":21.00,"active":true}],"total":1,"page":0,"pageSize":50}""")))
    @ApiResponse(responseCode = "422", description = "Pagina e negativă.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"page\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/products/list")
    Page list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean inactive,
              @RequestParam(defaultValue = "0") int page) {
        if (page < 0) {
            throw ApiException.invalid("page");
        }
        String like = "%" + (q == null ? "" : q.strip().toLowerCase(Locale.ROOT)) + "%";
        String filter = " from product p join vat_rate v on v.code = p.vat_rate_code where (? or p.active) and lower(p.name) like ?";
        long total = jdbc.queryForObject("select count(*)" + filter, Long.class, inactive, like);
        List<ListedProduct> items = jdbc.query("select p.id, p.name, p.unit, p.gross_unit_price, p.vat_rate_code, v.percent as vat_percent,"
                        + " p.active" + filter + " order by p.name, p.id limit ? offset ?",
                new DataClassRowMapper<>(ListedProduct.class), inactive, like, PAGE_SIZE, (long) page * PAGE_SIZE);
        return new Page(items, total, page, PAGE_SIZE);
    }

    @Operation(summary = "Produs nou", description = "Prețul unitar cu TVA, cel mult 4 zecimale (D-031, D-055). Produsul nou e activ.")
    @ApiResponse(responseCode = "201", description = "Produsul creat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Product.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "409", description = "Un alt produs (activ sau nu) are aceeași denumire, fără majuscule (D-070).",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "PRODUCT_DUPLICATE", value = DUPLICATE_EXAMPLE)))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"grossUnitPrice\"}")))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/products")
    ResponseEntity<Product> create(@RequestBody NewProduct body) {
        Valid v = validate(body);
        Product created = tx.execute(s -> {
            checkDuplicate(v.name(), null);
            return jdbc.queryForObject(
                    "insert into product (name, unit, gross_unit_price, vat_rate_code) values (?, ?, ?, ?) returning " + COLUMNS,
                    new DataClassRowMapper<>(Product.class), v.name(), v.unit(), v.price(), v.vatRateCode());
        });
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "Editează un produs", description = "Aceleași câmpuri ca la creare, plus active (obligatoriu): false scoate produsul din căutarea "
            + "formularului de factură (D-071). Facturile emise nu se schimbă: liniile au copia denumirii, a prețului și a cotei (D-027).")
    @ApiResponse(responseCode = "200", description = "Produsul modificat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Product.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "404", description = "Produsul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "409", description = "Denumirea nouă e a altui produs (D-070).", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "PRODUCT_DUPLICATE", value = DUPLICATE_EXAMPLE)))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"active\"}")))
    @PreAuthorize(Access.WRITE)
    @PutMapping("/api/products/{id}")
    Product update(@PathVariable long id, @RequestBody NewProduct body) {
        Valid v = validate(body);
        if (body.active() == null) {
            throw ApiException.invalid("active");
        }
        return tx.execute(s -> {
            String currentName = jdbc.queryForList("select name from product where id = ?", String.class, id).stream().findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
            checkDuplicate(v.name(), currentName);
            return jdbc.queryForObject("""
                    update product set name = ?, unit = ?, gross_unit_price = ?, vat_rate_code = ?, active = ?
                    where id = ? returning """ + " " + COLUMNS,
                    new DataClassRowMapper<>(Product.class), v.name(), v.unit(), v.price(), v.vatRateCode(), body.active(), id);
        });
    }

    private Valid validate(NewProduct body) {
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
        return new Valid(name, unit, price, body.vatRateCode());
    }

    /**
     * D-070: aceeași denumire (fără majuscule și spațiile de la capete) la alt produs, activ sau nu.
     * La editare se verifică doar o denumire schimbată; lock-ul de tranzacție oprește cererile simultane.
     */
    private void checkDuplicate(String name, String currentName) {
        String key = name.toLowerCase(Locale.ROOT);
        if (currentName != null && key.equals(currentName.strip().toLowerCase(Locale.ROOT))) {
            return;
        }
        jdbc.queryForObject("select pg_advisory_xact_lock(?)", Object.class, DUPLICATE_LOCK);
        if (jdbc.queryForObject("select count(*) from product where lower(btrim(name)) = ?", Integer.class, key) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "PRODUCT_DUPLICATE");
        }
    }
}
