package edu.diu.acadex.service;

import edu.diu.acadex.entity.EmailOutbox;
import edu.diu.acadex.repository.EmailOutboxRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailOutboxService {

    private final EmailOutboxRepository outboxRepository;
    private final JavaMailSender mailSender;
    private final boolean mailEnabled;

    public MailOutboxService(EmailOutboxRepository outboxRepository,
                             @Autowired(required = false) JavaMailSender mailSender,
                             @Value("${acadex.mail.enabled:false}") boolean mailEnabled) {
        this.outboxRepository = outboxRepository;
        this.mailSender = mailSender;
        this.mailEnabled = mailEnabled;
    }

    public EmailOutbox sendOrQueue(String recipientEmail, String subject, String body) {
        EmailOutbox msg = new EmailOutbox();
        msg.setRecipientEmail(recipientEmail);
        msg.setSubject(subject);
        msg.setBody(body);

        if (mailEnabled && mailSender != null) {
            try {
                SimpleMailMessage sm = new SimpleMailMessage();
                sm.setTo(recipientEmail);
                sm.setSubject(subject);
                sm.setText(body);
                mailSender.send(sm);
                msg.setStatus("SENT_SMTP");
                return outboxRepository.save(msg);
            } catch (Exception ex) {
                msg.setStatus("QUEUED_LOCAL_FALLBACK");
                msg.setErrorMessage(ex.getMessage());
                return outboxRepository.save(msg);
            }
        }

        msg.setStatus("QUEUED_LOCAL");
        return outboxRepository.save(msg);
    }
}
