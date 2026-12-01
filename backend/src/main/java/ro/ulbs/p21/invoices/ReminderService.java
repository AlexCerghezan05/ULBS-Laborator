package ro.ulbs.p21.invoices;

import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeMessage;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ro.ulbs.p21.invoices.InvoiceDtos.View;
import ro.ulbs.p21.web.ApiException;

/**
 * Reminder-ele de plată pe email (D-022, D-072, C-002). Se trimit doar pe o factură cu rest de plată,
 * la emailul curent al clientului (nu copia de la emitere, D-027), cu PDF-ul facturii (D-063).
 * Cel mult un reminder reușit pe zi pe factură, manual sau automat: lock de tranzacție pe factură,
 * apoi căutarea (PATTERN-014); lock-ul ține și cât durează trimiterea, ca două cereri să nu plece
 * amândouă. O trimitere eșuată se salvează în jurnal ca ERROR și nu blochează reîncercarea.
 */
@Service
class ReminderService {

    static final String MANUAL = "MANUAL";
    static final String AUTO = "AUTO";

    /** Prima jumătate a cheii de lock (pg_advisory_xact_lock(int, int)); a doua e id-ul facturii. */
    private static final int LOCK_CLASS = 72;

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    private static final String LOG = """
            select r.id, r.sent_at, r.recipient_email, r.kind, u.full_name as sent_by, r.status, r.error_message
            from reminder_log r left join app_user u on u.id = r.sent_by""";

    record LogRow(long id, OffsetDateTime sentAt, String recipient, String kind, String sentBy, String status, String error) {
    }

    record State(boolean emailConfigured, long clientId, String recipient, boolean canSend, String reason, List<LogRow> log) {
    }

    /** Rezultatul unei trimiteri: rândul din jurnal (OK sau ERROR). */
    record Outcome(LogRow row) {
        boolean sent() {
            return "OK".equals(row.status());
        }
    }

    private final InvoiceRepository repo;
    private final JdbcTemplate jdbc;
    private final ObjectProvider<JavaMailSender> mail;
    private final TransactionTemplate tx;
    private final String from;
    private final int firstDays;
    private final int repeatDays;
    private final int max;

    ReminderService(InvoiceRepository repo, JdbcTemplate jdbc, ObjectProvider<JavaMailSender> mail, TransactionTemplate tx,
                    @Value("${p21.mail.from}") String from, @Value("${p21.mail.username}") String username,
                    @Value("${p21.reminders.first-days}") int firstDays, @Value("${p21.reminders.repeat-days}") int repeatDays,
                    @Value("${p21.reminders.max}") int max) {
        this.repo = repo;
        this.jdbc = jdbc;
        this.mail = mail;
        this.tx = tx;
        this.from = from.isBlank() ? username.strip() : from.strip();
        this.firstDays = firstDays;
        this.repeatDays = repeatDays;
        this.max = max;
    }

    State state(long invoiceId) {
        View v = repo.view(invoiceId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
        String email = clientEmail(invoiceId);
        String reason = reason(v, email, mail.getIfAvailable() != null, InvoiceService.today());
        long clientId = jdbc.queryForObject("select client_id from invoice where id = ?", Long.class, invoiceId);
        return new State(mail.getIfAvailable() != null, clientId, email, reason == null, reason, log(invoiceId));
    }

    /**
     * Trimite reminder-ul și îl scrie în jurnal. Refuzurile (409, 404) nu scriu nimic; o eroare SMTP
     * se salvează ca ERROR și se întoarce ca rezultat, nu ca excepție, ca rândul să rămână salvat.
     */
    Outcome send(long invoiceId, String kind, Long userId) {
        return tx.execute(status -> {
            jdbc.queryForObject("select pg_advisory_xact_lock(?, ?)", Object.class, LOCK_CLASS, (int) invoiceId);
            View v = repo.view(invoiceId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND"));
            String email = clientEmail(invoiceId);
            JavaMailSender sender = mail.getIfAvailable();
            String reason = reason(v, email, sender != null, InvoiceService.today());
            if (reason != null) {
                throw new ApiException(HttpStatus.CONFLICT, reason);
            }
            String error = null;
            try {
                sender.send(message(sender, v, email));
            } catch (MailException | MessagingException e) {
                error = describe(e);
                log.warn("Reminder-ul pentru factura {} nu s-a trimis: {}", v.number(), e.getMessage());
            }
            long id = jdbc.queryForObject("""
                    insert into reminder_log (invoice_id, recipient_email, kind, sent_by, status, error_message)
                    values (?, ?, ?, ?, ?, ?) returning id""", Long.class,
                    invoiceId, email, kind, userId, error == null ? "OK" : "ERROR", error);
            return new Outcome(jdbc.queryForObject(LOG + " where r.id = ?", this::row, id));
        });
    }

    /**
     * Facturile pentru reminder-ul automat din ziua dată: rest de plată, clientul are email, termenul
     * depășit cu cel puțin {@code firstDays} zile, niciun reminder reușit (manual sau automat) în
     * ultimele {@code repeatDays} zile și mai puțin de {@code max} reminder-e automate reușite.
     */
    List<Long> dueForAuto(LocalDate today) {
        return jdbc.queryForList("select i.id from invoice i join client c on c.id = i.client_id" + InvoiceRepository.AMOUNTS
                + " where i.doc_type = 'FACTURA' and " + InvoiceRepository.REMAINING + " > 0 and c.email is not null"
                + " and i.due_date <= ?"
                + " and (select count(*) from reminder_log r where r.invoice_id = i.id and r.kind = 'AUTO' and r.status = 'OK') < ?"
                + " and not exists (select 1 from reminder_log r where r.invoice_id = i.id and r.status = 'OK'"
                + "   and (r.sent_at at time zone 'Europe/Bucharest')::date > ?)"
                + " order by i.id", Long.class,
                Date.valueOf(today.minusDays(firstDays)), max, Date.valueOf(today.minusDays(repeatDays)));
    }

    /** Job-ul zilnic (ReminderJob): fiecare factură în tranzacția ei; un refuz sau o eroare nu oprește restul. */
    void runAuto(LocalDate today) {
        if (mail.getIfAvailable() == null) {
            log.warn("Reminder-ele automate sunt pornite, dar emailul nu este configurat (P21_SMTP_HOST).");
            return;
        }
        int sent = 0;
        int failed = 0;
        for (long id : dueForAuto(today)) {
            try {
                if (send(id, AUTO, null).sent()) {
                    sent++;
                } else {
                    failed++;
                }
            } catch (ApiException e) {
                log.info("Reminder automat sărit pentru factura {}: {}", id, e.code());
            }
        }
        log.info("Reminder-e automate: {} trimise, {} eșuate.", sent, failed);
    }

    /** De ce nu se poate trimite (codul de eroare din C-002), sau null; ordinea e cea din macheta DS-p21-invoice-view. */
    private String reason(View v, String email, boolean configured, LocalDate today) {
        if (!"FACTURA".equals(v.docType())) {
            return "NOT_PAYABLE";
        }
        if (!configured) {
            return "EMAIL_NOT_CONFIGURED";
        }
        if (v.remaining() == null || v.remaining().signum() <= 0) {
            return "NOT_PAYABLE";
        }
        if (email == null) {
            return "NO_CLIENT_EMAIL";
        }
        boolean sentToday = jdbc.queryForObject("""
                select exists (select 1 from reminder_log where invoice_id = ? and status = 'OK'
                               and (sent_at at time zone 'Europe/Bucharest')::date = ?)""",
                Boolean.class, v.id(), Date.valueOf(today));
        return sentToday ? "ALREADY_SENT_TODAY" : null;
    }

    private String clientEmail(long invoiceId) {
        return jdbc.queryForObject("select c.email from invoice i join client c on c.id = i.client_id where i.id = ?",
                String.class, invoiceId);
    }

    private List<LogRow> log(long invoiceId) {
        return jdbc.query(LOG + " where r.invoice_id = ? order by r.sent_at, r.id", this::row, invoiceId);
    }

    private LogRow row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new LogRow(rs.getLong("id"), rs.getObject("sent_at", OffsetDateTime.class), rs.getString("recipient_email"),
                rs.getString("kind"), rs.getString("sent_by"), rs.getString("status"), rs.getString("error_message"));
    }

    private MimeMessage message(JavaMailSender sender, View v, String email) throws MessagingException {
        MimeMessage m = sender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
        if (!from.isBlank()) {
            h.setFrom(from);
        }
        h.setTo(email);
        h.setSubject(ReminderEmail.subject(v.number(), v.issueDate()));
        h.setText(ReminderEmail.body(v.number(), v.issueDate(), v.dueDate(), v.remaining(), v.currency(), v.supplier().name()), false);
        h.addAttachment(v.number() + ".pdf", new ByteArrayResource(InvoicePdf.write(v, null)), "application/pdf");
        return m;
    }

    /** Mesajul din jurnal: scurt, pentru utilizator, fără date de autentificare. */
    private static String describe(Exception e) {
        if (e instanceof MailAuthenticationException) {
            return "Autentificarea la serverul de email a eșuat.";
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SendFailedException) {
                return "Adresa destinatarului a fost respinsă.";
            }
            if (t instanceof ConnectException || t instanceof SocketTimeoutException || t instanceof UnknownHostException) {
                return "Serverul de email nu a răspuns.";
            }
        }
        return "Trimiterea a eșuat.";
    }
}
