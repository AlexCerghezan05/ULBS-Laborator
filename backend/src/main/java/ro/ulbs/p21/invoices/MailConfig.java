package ro.ulbs.p21.invoices;

import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Serverul SMTP pentru reminder-e (D-072), din .env-ul de pe server (P21_SMTP_*); parola nu intră
 * în repo. Fără P21_SMTP_HOST nu există sender, iar aplicația răspunde „Emailul nu este configurat”.
 * Nu folosim spring.mail.*: o variabilă goală din Compose ar crea un sender cu host gol.
 */
@Configuration(proxyBeanMethods = false)
class MailConfig {

    private static final String TIMEOUT_MS = "10000";

    @Bean
    @ConditionalOnExpression("!'${p21.mail.host:}'.isBlank()")
    JavaMailSender reminderMailSender(@Value("${p21.mail.host}") String host, @Value("${p21.mail.port}") int port,
                                      @Value("${p21.mail.username}") String username, @Value("${p21.mail.password}") String password,
                                      @Value("${p21.mail.starttls}") boolean starttls) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host.strip());
        sender.setPort(port);
        sender.setDefaultEncoding("UTF-8");
        Properties props = sender.getJavaMailProperties();
        if (!username.isBlank()) {
            sender.setUsername(username.strip());
            // Parola de aplicație Gmail se afișează în grupuri cu spații; spațiile nu fac parte din ea.
            sender.setPassword(password.replaceAll("\\s", ""));
            props.put("mail.smtp.auth", "true");
        }
        props.put("mail.smtp.starttls.enable", String.valueOf(starttls));
        props.put("mail.smtp.starttls.required", String.valueOf(starttls));
        props.put("mail.smtp.connectiontimeout", TIMEOUT_MS);
        props.put("mail.smtp.timeout", TIMEOUT_MS);
        props.put("mail.smtp.writetimeout", TIMEOUT_MS);
        return sender;
    }
}
