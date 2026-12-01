package ro.ulbs.p21.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ro.ulbs.p21.auth.UserService.UserRow;

/** Ecranul Utilizatori (DS-p21-users, D-066, D-065) și schimbarea propriei parole (D-067), C-001. */
@RestController
class UserController {

    record NewUser(String username, String fullName, String role, String password) {
    }

    record RoleChange(String role) {
    }

    record PasswordChange(String currentPassword, String newPassword) {
    }

    /** Date inventate, pentru documentație. */
    private static final String USER = """
            {"id":4,"username":"elena.v","fullName":"Elena Vasile","role":"CONTABIL","active":true,\
            "lastLoginAt":null,"lockedUntil":null}""";
    private static final String ERR = "#/components/schemas/ApiError";

    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    @Operation(summary = "Utilizatorii", description = "Doar Admin. Toate conturile, după numele de utilizator. Parola nu apare niciodată.")
    @ApiResponse(responseCode = "200", description = "Conturile.", content = @Content(mediaType = "application/json",
            examples = @ExampleObject(name = "OK", value = "[" + USER + "]")))
    @PreAuthorize(Access.ADMIN)
    @GetMapping("/api/users")
    List<UserRow> list() {
        return users.list();
    }

    @Operation(summary = "Cont nou", description = "Doar Admin. Parola inițială: cel puțin 12 caractere, cel mult 72 de octeți (D-067); se salvează doar hash-ul BCrypt.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "cont nou",
            value = "{\"username\":\"elena.v\",\"fullName\":\"Elena Vasile\",\"role\":\"CONTABIL\",\"password\":\"parola-exemplu-12\"}")))
    @ApiResponse(responseCode = "201", description = "Contul creat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = UserRow.class), examples = @ExampleObject(name = "OK", value = USER)))
    @ApiResponse(responseCode = "409", description = "Numele de utilizator există (fără să conteze literele mari sau mici).",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "USERNAME_TAKEN", value = "{\"error\":\"USERNAME_TAKEN\"}")))
    @ApiResponse(responseCode = "422", description = "Câmp greșit: username, fullName, role sau password.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR),
                    examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"password\"}")))
    @PreAuthorize(Access.ADMIN)
    @PostMapping("/api/users")
    ResponseEntity<UserRow> create(@RequestBody NewUser body) {
        UserRow created = users.create(body.username(), body.fullName(), body.role(), body.password());
        return ResponseEntity.created(URI.create("/api/users/" + created.id())).body(created);
    }

    @Operation(summary = "Dezactivează un cont", description = "Doar Admin. Utilizatorul nu se mai poate loga și își pierde sesiunea la următoarea cerere (D-041).")
    @ApiResponse(responseCode = "200", description = "Contul, dezactivat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = UserRow.class)))
    @ApiResponse(responseCode = "404", description = "Contul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "409", description = "Propriul cont, sau ar rămâne fără Admin activ (D-066).",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "SELF_CHANGE", value = "{\"error\":\"SELF_CHANGE\"}"),
                    @ExampleObject(name = "LAST_ADMIN", value = "{\"error\":\"LAST_ADMIN\"}")}))
    @PreAuthorize(Access.ADMIN)
    @PostMapping("/api/users/{id}/deactivate")
    UserRow deactivate(@PathVariable long id, @AuthenticationPrincipal AppPrincipal me) {
        return users.deactivate(id, me.id());
    }

    @Operation(summary = "Reactivează un cont", description = "Doar Admin.")
    @ApiResponse(responseCode = "200", description = "Contul, activ.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = UserRow.class)))
    @ApiResponse(responseCode = "404", description = "Contul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.ADMIN)
    @PostMapping("/api/users/{id}/activate")
    UserRow activate(@PathVariable long id) {
        return users.activate(id);
    }

    @Operation(summary = "Deblochează un cont", description = "Doar Admin. Ridică blocarea după încercări greșite; numărătoarea revine la 0 (D-065).")
    @ApiResponse(responseCode = "200", description = "Contul, deblocat.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = UserRow.class)))
    @ApiResponse(responseCode = "404", description = "Contul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @PreAuthorize(Access.ADMIN)
    @PostMapping("/api/users/{id}/unlock")
    UserRow unlock(@PathVariable long id) {
        return users.unlock(id);
    }

    @Operation(summary = "Schimbă rolul unui cont", description = "Doar Admin. Rolul nou se aplică la următorul login (D-042).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "rol",
            value = "{\"role\":\"OPERATOR\"}")))
    @ApiResponse(responseCode = "200", description = "Contul, cu rolul nou.", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = UserRow.class)))
    @ApiResponse(responseCode = "404", description = "Contul nu există.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "NOT_FOUND", value = "{\"error\":\"NOT_FOUND\"}")))
    @ApiResponse(responseCode = "409", description = "Propriul cont, sau ar rămâne fără Admin activ (D-066).",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "SELF_CHANGE", value = "{\"error\":\"SELF_CHANGE\"}"),
                    @ExampleObject(name = "LAST_ADMIN", value = "{\"error\":\"LAST_ADMIN\"}")}))
    @ApiResponse(responseCode = "422", description = "Rol necunoscut.", content = @Content(mediaType = "application/json",
            schema = @Schema(ref = ERR), examples = @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"role\"}")))
    @PreAuthorize(Access.ADMIN)
    @PutMapping("/api/users/{id}/role")
    UserRow changeRole(@PathVariable long id, @RequestBody RoleChange body, @AuthenticationPrincipal AppPrincipal me) {
        return users.changeRole(id, body.role(), me.id());
    }

    @Operation(summary = "Schimbă propria parolă", description = "Orice rol. Cere parola actuală; cea nouă respectă D-067. Sesiunea rămâne deschisă.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "parolă",
            value = "{\"currentPassword\":\"parola-veche-exemplu\",\"newPassword\":\"parola-noua-exemplu\"}")))
    @ApiResponse(responseCode = "204", description = "Parola a fost schimbată.")
    @ApiResponse(responseCode = "422", description = "Parola actuală greșită, sau cea nouă nu respectă regula.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERR), examples = {
                    @ExampleObject(name = "WRONG_PASSWORD", value = "{\"error\":\"WRONG_PASSWORD\",\"field\":\"currentPassword\"}"),
                    @ExampleObject(name = "VALIDATION", value = "{\"error\":\"VALIDATION\",\"field\":\"newPassword\"}")}))
    @PreAuthorize(Access.READ)
    @PostMapping("/api/me/password")
    ResponseEntity<Void> changeOwnPassword(@RequestBody PasswordChange body, @AuthenticationPrincipal AppPrincipal me) {
        users.changeOwnPassword(me.id(), body.currentPassword(), body.newPassword());
        return ResponseEntity.noContent().build();
    }
}
