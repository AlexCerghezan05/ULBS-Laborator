package ro.ulbs.p21.clients;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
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
 * Clienții pentru formularul de factură (C-002): căutare și creare simplă. Doar din România
 * (D-010): PJ și PFA cu CIF, persoana fizică cu CNP opțional (D-019); email opțional (D-022);
 * județul în cod ISO 3166-2:RO (D-032). Regulile sunt și în schemă (V3); aici dau câmpul greșit.
 */
@RestController
class ClientController {

    record Client(long id, String type, String name, String cif, String regCom, String cnp, String address,
                  String city, String countyCode, String email) {
    }

    record NewClient(String clientType, String name, String cif, String regCom, String cnp, String address,
                     String city, String countyCode, String email) {
    }

    private static final Pattern CIF = Pattern.compile("^(RO)?[0-9]{2,10}$");
    private static final Pattern CNP = Pattern.compile("^[0-9]{13}$");
    private static final Pattern COUNTY = Pattern.compile("^RO-[A-Z]{1,2}$");
    /** D-060 (Q-052): în București (RO-B) localitatea e sectorul, cum cere CIUS-RO (BR-RO-100). */
    private static final Pattern SECTOR = Pattern.compile("^SECTOR[1-6]$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+$");
    private static final String COLUMNS =
            "id, client_type as type, name, cif, reg_com, cnp, address, city, county_code, email";
    private static final String EXAMPLE = """
            {"id":1,"type":"PFA","name":"CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA","cif":"76543210",\
            "regCom":"F32/123/2020","cnp":null,"address":"Str. Fictiva, Nr.2","city":"Sibiu","countyCode":"RO-SB","email":null}""";

    private final JdbcTemplate jdbc;

    ClientController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Operation(summary = "Caută clienți", description = "Clienții activi după denumire sau CIF (text, fără majuscule), cel mult 20, după denumire.")
    @ApiResponse(responseCode = "200", description = "Clienții găsiți.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "[" + EXAMPLE + "]")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/clients")
    List<Client> search(@RequestParam(required = false) String q) {
        String like = "%" + (q == null ? "" : q.strip().toLowerCase(Locale.ROOT)) + "%";
        return jdbc.query("select " + COLUMNS + " from client where active and (lower(name) like ? or lower(coalesce(cif, '')) like ?)"
                        + " order by name, id limit 20",
                new DataClassRowMapper<>(Client.class), like, like);
    }

    @Operation(summary = "Client nou", description = "Din dialogul „Client nou” al formularului de factură. CIF-ul se scrie fără spații, cu RO cu majuscule.")
    @ApiResponse(responseCode = "201", description = "Clientul creat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = "#/components/schemas/ApiError"),
            examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"cif\"}")))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/clients")
    ResponseEntity<Client> create(@RequestBody NewClient body) {
        String type = body.clientType();
        if (!List.of("PJ", "PFA", "PF").contains(type)) {
            throw ApiException.invalid("clientType");
        }
        String name = Check.text(body.name(), 200, "name");
        String cif = body.cif() == null ? null : body.cif().replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        cif = cif == null || cif.isEmpty() ? null : cif;
        boolean company = !type.equals("PF");
        if (company != (cif != null) || (cif != null && !CIF.matcher(cif).matches())) {
            throw ApiException.invalid("cif");
        }
        String regCom = Check.optionalText(body.regCom(), 32, "regCom");
        if (regCom != null && !company) {
            throw ApiException.invalid("regCom");
        }
        String cnp = Check.optionalText(body.cnp(), 13, "cnp");
        if (cnp != null && (company || !CNP.matcher(cnp).matches())) {
            throw ApiException.invalid("cnp");
        }
        String address = Check.text(body.address(), 300, "address");
        String city = Check.text(body.city(), 100, "city");
        String county = body.countyCode() == null ? "" : body.countyCode().strip();
        if (!COUNTY.matcher(county).matches()) {
            throw ApiException.invalid("countyCode");
        }
        if ("RO-B".equals(county)) {
            city = city.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
            if (!SECTOR.matcher(city).matches()) {
                throw ApiException.invalid("city");
            }
        }
        String email = Check.optionalText(body.email(), 254, "email");
        if (email != null && !EMAIL.matcher(email).matches()) {
            throw ApiException.invalid("email");
        }
        Client created = jdbc.queryForObject("""
                insert into client (client_type, name, cif, reg_com, cnp, address, city, county_code, email)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning """ + " " + COLUMNS,
                new DataClassRowMapper<>(Client.class), type, name, cif, regCom, cnp, address, city, county, email);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
