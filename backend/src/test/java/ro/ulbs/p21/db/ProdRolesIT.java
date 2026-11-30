package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * Rolurile din producție (D-054, Q-038): Flyway rulează ca proprietarul bazei (fără superuser),
 * aplicația ca un rol separat, doar cu SELECT/INSERT/UPDATE/DELETE. Drepturile le dă
 * db/prod/afterMigrate.sql. Rolul aplicației nu poate opri trigger-ele, înlocui funcțiile, crea
 * tabele (nici temporare), goli tabelele sau atinge istoricul Flyway. Bazele și rolurile se șterg
 * la final.
 */
@SpringBootTest
class ProdRolesIT {

    private static final String HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    private JdbcTemplate admin;

    @Value("${spring.datasource.url}")
    private String url;

    private String ownerRole;
    private String appRole;
    private String password;
    private String database;
    private JdbcTemplate owner;
    private JdbcTemplate app;

    @BeforeEach
    void createRolesAndDatabase() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        ownerRole = "p21_owner_" + suffix;
        appRole = "p21_app_" + suffix;
        database = "p21_roles_" + suffix;
        password = UUID.randomUUID().toString();
        admin.execute("create role " + ownerRole + " login nosuperuser nocreaterole nocreatedb password '" + password + "'");
        admin.execute("create role " + appRole + " login nosuperuser nocreaterole nocreatedb password '" + password + "'");
        admin.execute("create database " + database + " owner " + ownerRole);
        owner = new JdbcTemplate(dataSource(ownerRole));
        app = new JdbcTemplate(dataSource(appRole));
    }

    @AfterEach
    void dropDatabaseAndRoles() {
        admin.execute("drop database if exists " + database + " with (force)");
        admin.execute("drop role if exists " + appRole);
        admin.execute("drop role if exists " + ownerRole);
    }

    private SimpleDriverDataSource dataSource(String role) {
        String dbUrl = url.replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        return new SimpleDriverDataSource(new org.postgresql.Driver(), dbUrl, role, password);
    }

    private void migrateProd(String appRoleName) {
        Map<String, String> p = new HashMap<>(Map.of(
                "seed_password_hash", "",
                "admin_username", "sefu", "admin_password_hash", HASH,
                "operator_username", "", "operator_password_hash", "",
                "contabil_username", "", "contabil_password_hash", ""));
        p.put("app_role", appRoleName);
        Flyway.configure()
                .dataSource(dataSource(ownerRole))
                .locations("classpath:db/migration", "classpath:db/prod")
                .placeholders(p)
                .load()
                .migrate();
    }

    private void migrateProd() {
        migrateProd(appRole);
    }

    private long series(JdbcTemplate jdbc, String docType) {
        return jdbc.queryForObject("select id from series where name = 'Aa' and doc_type = ?", Long.class, docType);
    }

    @Test
    void theAppRoleIsNeitherSuperuserNorOwner() {
        migrateProd();
        assertThat(app.queryForObject("select rolsuper or rolcreaterole or rolcreatedb from pg_roles where rolname = current_user", Boolean.class)).isFalse();
        assertThat(app.queryForObject("select count(*) from pg_tables where schemaname = 'public' and tableowner = current_user", Integer.class)).isZero();
    }

    @Test
    void theAppReadsWritesAndIssuesTheNextNumbers() {
        migrateProd();
        DbFixtures fx = new DbFixtures(app);
        long invoice = fx.invoice(series(app, "FACTURA"), DbFixtures.AFTER_S5);
        assertThat(fx.numberOf(invoice)).isEqualTo(69);
        long receipt = fx.receipt(fx.payment(invoice, "360.00", "NUMERAR"), series(app, "CHITANTA"));
        assertThat(app.queryForObject("select number from receipt where id = ?", Integer.class, receipt)).isEqualTo(22);
        assertThat(app.update("update app_user set active = false where username <> 'sefu'")).isPositive();
        assertThat(app.update("delete from payment where id not in (select payment_id from receipt)")).isZero();
    }

    @Test
    void theAppCannotDisableTriggers() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("alter table invoice disable trigger invoice_immutable"))
                .isInstanceOf(DataAccessException.class);
        assertThat(owner.queryForList("select tgname from pg_trigger where not tgisinternal and tgenabled = 'D'", String.class)).isEmpty();
    }

    @Test
    void theAppCannotReplaceTheTriggerFunctions() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("""
                create or replace function forbid_truncate() returns trigger language plpgsql as $$ begin return null; end; $$"""))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void theAppCannotCreateTables() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("create table invoice_copy (id int)")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void theAppCannotCreateTemporaryTables() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("create temp table invoice (id int)")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void theAppCannotTruncate() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("truncate app_user cascade")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void theAppCannotTouchTheFlywayHistory() {
        migrateProd();
        assertThatThrownBy(() -> app.queryForObject("select count(*) from flyway_schema_history", Integer.class))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> app.update("delete from flyway_schema_history")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void theAppCannotSetTheReplicationRole() {
        migrateProd();
        assertThatThrownBy(() -> app.execute("set session_replication_role = replica")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void issuedDocumentsAndCountersStayProtectedForTheApp() {
        migrateProd();
        assertThatThrownBy(() -> app.update("update invoice set due_date = due_date + 1"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("e emisă");
        assertThatThrownBy(() -> app.update("update series_counter set last_number = 1"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> app.update("delete from receipt")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void aMissingAppRoleFailsTheMigration() {
        assertThatThrownBy(() -> migrateProd("")).isInstanceOf(FlywayException.class).hasMessageContaining("rolul aplicației");
    }

    @Test
    void anUnknownAppRoleFailsTheMigration() {
        assertThatThrownBy(() -> migrateProd("p21_nu_exista")).isInstanceOf(FlywayException.class).hasMessageContaining("p21_nu_exista");
    }

    @Test
    void theOwnerAsAppRoleFailsTheMigration() {
        assertThatThrownBy(() -> migrateProd(ownerRole)).isInstanceOf(FlywayException.class).hasMessageContaining("proprietar");
    }

    @Test
    void migratingAgainKeepsTheGrants() {
        migrateProd();
        migrateProd();
        assertThat(app.queryForObject("select count(*) from invoice", Integer.class)).isEqualTo(5);
        assertThatThrownBy(() -> app.execute("create temp table x (id int)")).isInstanceOf(DataAccessException.class);
    }
}
