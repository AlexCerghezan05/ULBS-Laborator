package ro.ulbs.p21.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * D-052, V10 pe o bază locală care are deja facturi: o linie singură pe cota ei primește exact
 * TVA-ul de pe cotă și prețul cu TVA; altfel migrarea se oprește cu un mesaj clar. Firma fără
 * regulă de rotunjire trece pe GROSS. Baza se creează și se șterge în test.
 */
@SpringBootTest
class LineGrossBackfillIT {

    @Autowired
    private JdbcTemplate admin;

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String user;

    @Value("${spring.datasource.password}")
    private String password;

    private String database;
    private SimpleDriverDataSource dataSource;
    private JdbcTemplate db;

    @BeforeEach
    void createDatabase() {
        database = "p21_v10_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        admin.execute("create database " + database);
        dataSource = new SimpleDriverDataSource(new org.postgresql.Driver(),
                url.replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1"), user, password);
        db = new JdbcTemplate(dataSource);
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("9").load().migrate();
        db.update("""
                insert into company (id, name, cif, reg_com, address, city, county_code, vat_payer, vat_on_collection)
                values (1, 'F', 'RO12345674', 'J1', 'A', 'Sibiu', 'RO-SB', true, false)""");
    }

    @AfterEach
    void dropDatabase() {
        admin.execute("drop database if exists " + database + " with (force)");
    }

    private void migrateToLatest() {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
    }

    /** O factură emisă (nemodificabilă după commit) cu liniile date ca (cantitate, preț net, net) și TVA-ul pe cotă. */
    private void issuedInvoice(String vat, String... lines) {
        // Factura și liniile într-o singură tranzacție: după commit, liniile nu se mai adaugă.
        new TransactionTemplate(new DataSourceTransactionManager(dataSource)).executeWithoutResult(status -> {
            DbFixtures fx = new DbFixtures(db);
            long invoice = fx.invoice(fx.series("FACTURA"));
            for (int i = 0; i < lines.length; i += 3) {
                db.update("""
                        insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, vat_rate_code, net_amount)
                        values (?, ?, 'X', '1', ?::numeric, ?::numeric, 'S21', ?::numeric)""",
                        invoice, i / 3 + 1, lines[i], lines[i + 1], lines[i + 2]);
            }
            db.update("""
                    insert into invoice_vat_summary (invoice_id, vat_rate_code, taxable_amount, vat_amount)
                    values (?, 'S21', 297.52, ?::numeric)""", invoice, vat);
        });
    }

    @Test
    void aLineAloneOnItsRateGetsTheVatOfTheRateAndItsGrossPrice() {
        issuedInvoice("62.48", "1", "297.52", "297.52");
        migrateToLatest();
        assertThat(db.queryForObject("select gross_unit_price::text || ' ' || vat_amount::text from invoice_line", String.class))
                .isEqualTo("360.00 62.48");
        assertThat(db.queryForObject("select rounding_rule from company", String.class)).isEqualTo("GROSS");
        assertThat(db.queryForList("select tgname from pg_trigger where not tgisinternal and tgenabled = 'D'", String.class)).isEmpty();
    }

    @Test
    void twoLinesOnTheSameRateStopTheMigrationWithAClearMessage() {
        issuedInvoice("62.48", "1", "297.52", "200.00", "1", "97.52", "97.52");
        assertThatThrownBy(this::migrateToLatest).isInstanceOf(FlywayException.class).hasMessageContaining("recreați-o");
    }
}
