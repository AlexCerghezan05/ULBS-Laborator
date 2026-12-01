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
import ro.ulbs.p21.web.RoIds;

/**
 * Clienții (C-002): căutarea din formularul de factură, ecranul Clienți (DS-p21-clients) cu lista,
 * detaliul, editarea și dezactivarea. Doar din România (D-010): PJ și PFA cu CIF, persoana fizică
 * cu CNP opțional (D-019); email opțional (D-022); județul în cod ISO 3166-2:RO (D-032). CIF-ul și
 * CNP-ul au cifra de control (D-069); un CIF sau un CNP folosit deja e o dublură (D-070). Fără
 * ștergere, doar dezactivare (D-071). Regulile de formă sunt și în schemă (V3); aici dau câmpul greșit.
 */
@RestController
class ClientController {

    record Client(long id, String type, String name, String cif, String regCom, String cnp, String address,
                  String city, String countyCode, String email, boolean active) {
    }

    record NewClient(String clientType, String name, String cif, String regCom, String cnp, String address,
                     String city, String countyCode, String email) {
    }

    record Page(List<Client> items, long total, int page, int pageSize) {
    }

    /** Valorile verificate și normalizate ale unui client. */
    private record Valid(String type, String name, String cif, String regCom, String cnp, String address, String city,
                         String county, String email) {
    }

    static final int PAGE_SIZE = 50;
    /** Cheia lock-ului de tranzacție pentru verificarea dublurilor (D-070). */
    private static final long DUPLICATE_LOCK = 0x5032_31_434C49L;
    private static final Pattern COUNTY = Pattern.compile("^RO-[A-Z]{1,2}$");
    /** D-060 (Q-052): în București (RO-B) localitatea e sectorul, cum cere CIUS-RO (BR-RO-100). */
    private static final Pattern SECTOR = Pattern.compile("^SECTOR[1-6]$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+$");
    private static final String COLUMNS =
            "id, client_type as type, name, cif, reg_com, cnp, address, city, county_code, email, active";
    private static final String ERR = "#/components/schemas/ApiError";
    private static final String EXAMPLE = """
            {"id":1,"type":"PFA","name":"CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA","cif":"76543210",\
            "regCom":"F32/123/2020","cnp":null,"address":"Str. Fictiva, Nr.2","city":"Sibiu","countyCode":"RO-SB","email":null,"active":true}""";
    private static final String NOT_FOUND_EXAMPLE = "{\"error\":\"NOT_FOUND\"}";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    ClientController(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Operation(summary = "Caută clienți", description = "Pentru formularul de factură: clienții activi după denumire sau CIF (text, fără majuscule), cel mult 20, după denumire.")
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

    @Operation(summary = "Lista clienților", description = "Ecranul Clienți: după denumire, câte 50 pe pagină. q: denumirea, CIF-ul (cu sau fără RO) sau CNP-ul; "
            + "inactive=true arată și clienții dezactivați.")
    @ApiResponse(responseCode = "200", description = "O pagină de clienți.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "{\"items\":[" + EXAMPLE + "],\"total\":1,\"page\":0,\"pageSize\":50}")))
    @ApiResponse(responseCode = "422", description = "Pagina e negativă.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"page\"}")))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/clients/list")
    Page list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean inactive,
              @RequestParam(defaultValue = "0") int page) {
        if (page < 0) {
            throw ApiException.invalid("page");
        }
        String text = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        String id = text.replaceAll("\\s", "").replaceFirst("^ro", "");
        String filter = " from client where (? or active) and (lower(name) like ?"
                + " or (? <> '' and (regexp_replace(lower(coalesce(cif, '')), '^ro', '') like ? or coalesce(cnp, '') like ?)))";
        Object[] args = {inactive, "%" + text + "%", id, "%" + id + "%", "%" + id + "%"};
        long total = jdbc.queryForObject("select count(*)" + filter, Long.class, args);
        Object[] paged = java.util.Arrays.copyOf(args, args.length + 2);
        paged[args.length] = PAGE_SIZE;
        paged[args.length + 1] = (long) page * PAGE_SIZE;
        List<Client> items = jdbc.query("select " + COLUMNS + filter + " order by name, id limit ? offset ?",
                new DataClassRowMapper<>(Client.class), paged);
        return new Page(items, total, page, PAGE_SIZE);
    }

    @Operation(summary = "Un client", description = "Datele curente ale clientului. Facturile emise păstrează datele de la emitere (D-027).")
    @ApiResponse(responseCode = "200", description = "Clientul.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "404", description = "Clientul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = NOT_FOUND_EXAMPLE)))
    @PreAuthorize(Access.READ)
    @GetMapping("/api/clients/{id}")
    Client get(@PathVariable long id) {
        return find(id);
    }

    @Operation(summary = "Client nou", description = "Din ecranul Clienți sau din dialogul „Client nou” al formularului de factură. CIF-ul se scrie fără spații, "
            + "cu RO cu majuscule; CIF-ul și CNP-ul trebuie să aibă cifra de control corectă (D-069).")
    @ApiResponse(responseCode = "201", description = "Clientul creat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "409", description = "Un alt client (activ sau nu) are același CIF, fără RO, sau același CNP (D-070); clientId e clientul existent.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "CLIENT_DUPLICATE", value = "{\"error\":\"CLIENT_DUPLICATE\",\"clientId\":\"12\"}")))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"cif\"}")))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/clients")
    ResponseEntity<Client> create(@RequestBody NewClient body) {
        Valid v = validate(body);
        Client created = tx.execute(s -> {
            checkDuplicate(v, null);
            return jdbc.queryForObject("""
                    insert into client (client_type, name, cif, reg_com, cnp, address, city, county_code, email)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning """ + " " + COLUMNS,
                    new DataClassRowMapper<>(Client.class), v.type(), v.name(), v.cif(), v.regCom(), v.cnp(), v.address(), v.city(),
                    v.county(), v.email());
        });
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "Editează un client", description = "Aceleași câmpuri și reguli ca la creare. Facturile emise nu se schimbă: au copia datelor de la emitere (D-027).")
    @ApiResponse(responseCode = "200", description = "Clientul modificat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class), examples = @ExampleObject(name = "OK", value = EXAMPLE)))
    @ApiResponse(responseCode = "404", description = "Clientul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = NOT_FOUND_EXAMPLE)))
    @ApiResponse(responseCode = "409", description = "CIF-ul sau CNP-ul nou e al altui client (D-070).", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "CLIENT_DUPLICATE", value = "{\"error\":\"CLIENT_DUPLICATE\",\"clientId\":\"12\"}")))
    @ApiResponse(responseCode = "422", description = "Un câmp lipsește sau e greșit; field e numele lui.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"cnp\"}")))
    @PreAuthorize(Access.WRITE)
    @PutMapping("/api/clients/{id}")
    Client update(@PathVariable long id, @RequestBody NewClient body) {
        Valid v = validate(body);
        return tx.execute(s -> {
            Client current = find(id);
            checkDuplicate(v, current);
            return jdbc.queryForObject("""
                    update client set client_type = ?, name = ?, cif = ?, reg_com = ?, cnp = ?, address = ?, city = ?,
                    county_code = ?, email = ? where id = ? returning """ + " " + COLUMNS,
                    new DataClassRowMapper<>(Client.class), v.type(), v.name(), v.cif(), v.regCom(), v.cnp(), v.address(), v.city(),
                    v.county(), v.email(), id);
        });
    }

    @Operation(summary = "Dezactivează un client", description = "Clientul nu mai apare la căutarea din formularul de factură și nu mai poate fi facturat; "
            + "facturile, încasările și soldul lui rămân (D-071).")
    @ApiResponse(responseCode = "200", description = "Clientul, cu active=false.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class)))
    @ApiResponse(responseCode = "404", description = "Clientul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = NOT_FOUND_EXAMPLE)))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/clients/{id}/deactivate")
    Client deactivate(@PathVariable long id) {
        return setActive(id, false);
    }

    @Operation(summary = "Reactivează un client", description = "Clientul apare din nou la căutarea din formularul de factură.")
    @ApiResponse(responseCode = "200", description = "Clientul, cu active=true.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = Client.class)))
    @ApiResponse(responseCode = "404", description = "Clientul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = NOT_FOUND_EXAMPLE)))
    @PreAuthorize(Access.WRITE)
    @PostMapping("/api/clients/{id}/activate")
    Client activate(@PathVariable long id) {
        return setActive(id, true);
    }

    private Client setActive(long id, boolean active) {
        return jdbc.query("update client set active = ? where id = ? returning " + COLUMNS,
                        new DataClassRowMapper<>(Client.class), active, id).stream().findFirst()
                .orElseThrow(ClientController::notFound);
    }

    private Client find(long id) {
        return jdbc.query("select " + COLUMNS + " from client where id = ?", new DataClassRowMapper<>(Client.class), id)
                .stream().findFirst().orElseThrow(ClientController::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    /** Aceleași reguli la creare și la editare. */
    private static Valid validate(NewClient body) {
        String type = body.clientType();
        if (!List.of("PJ", "PFA", "PF").contains(type)) {
            throw ApiException.invalid("clientType");
        }
        String name = Check.text(body.name(), 200, "name");
        String cif = body.cif() == null ? null : body.cif().replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        cif = cif == null || cif.isEmpty() ? null : cif;
        boolean company = !type.equals("PF");
        if (company != (cif != null) || (cif != null && !RoIds.validCif(cif))) {
            throw ApiException.invalid("cif");
        }
        String regCom = Check.optionalText(body.regCom(), 32, "regCom");
        if (regCom != null && !company) {
            throw ApiException.invalid("regCom");
        }
        String cnp = Check.optionalText(body.cnp(), 13, "cnp");
        if (cnp != null && (company || !RoIds.validCnp(cnp))) {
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
        return new Valid(type, name, cif, regCom, cnp, address, city, county, email);
    }

    /**
     * D-070: același CIF (fără RO) sau același CNP la alt client, activ sau nu, e o dublură. La
     * editare se verifică doar un identificator schimbat, ca dublurile mai vechi să rămână editabile.
     * Lock-ul de tranzacție face ca două cereri simultane să nu treacă amândouă.
     */
    private void checkDuplicate(Valid v, Client current) {
        jdbc.queryForObject("select pg_advisory_xact_lock(?)", Object.class, DUPLICATE_LOCK);
        long self = current == null ? -1 : current.id();
        if (v.cif() != null) {
            String digits = v.cif().replaceFirst("^RO", "");
            boolean same = current != null && current.cif() != null && digits.equals(current.cif().replaceFirst("^RO", ""));
            if (!same) {
                duplicate("select id from client where regexp_replace(cif, '^RO', '') = ? and id <> ? order by id limit 1", digits, self);
            }
        }
        // 13 zerouri = persoană fizică fără CNP (D-019, D-069): niciodată o dublură, ca un CNP gol.
        if (v.cnp() != null && !RoIds.NO_CNP.equals(v.cnp()) && (current == null || !v.cnp().equals(current.cnp()))) {
            duplicate("select id from client where cnp = ? and id <> ? order by id limit 1", v.cnp(), self);
        }
    }

    private void duplicate(String sql, String value, long self) {
        jdbc.queryForList(sql, Long.class, value, self).stream().findFirst().ifPresent(existing -> {
            throw new ApiException(HttpStatus.CONFLICT, "CLIENT_DUPLICATE", "clientId", String.valueOf(existing));
        });
    }
}
