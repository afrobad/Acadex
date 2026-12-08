package com.Afrobad.Acadex.features.performance_analysis.service;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.authentication.repository.FacultyRepository;
import com.Afrobad.Acadex.features.course_registration.entity.Course;
import com.Afrobad.Acadex.features.course_registration.entity.Student;
import com.Afrobad.Acadex.features.course_registration.repository.CourseRepository;
import com.Afrobad.Acadex.features.course_registration.repository.StudentRepository;
import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.EmailRequest;
import com.Afrobad.Acadex.features.performance_analysis.dto.PerformanceDtos.EmailResult;
import com.Afrobad.Acadex.features.performance_analysis.entity.StudentMessage;
import com.Afrobad.Acadex.features.performance_analysis.repository.StudentMessageRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * Sends counselling / feedback emails to students and keeps a record of each.
 * Deliberately not @Transactional so a FAILED / NOT_CONFIGURED record is still saved.
 */
@Service
@RequiredArgsConstructor
public class StudentMessageService {

    private static final Set<String> KINDS = Set.of("COUNSELLING", "FEEDBACK");

    private final StudentRepository studentRepository;
    private final FacultyRepository facultyRepository;
    private final CourseRepository courseRepository;
    private final StudentMessageRepository messageRepository;
    private final ObjectProvider<JavaMailSender> mailSender;

    @Value("${app.mail.from:${spring.mail.username:}}")
    private String from;

    public EmailResult send(EmailRequest r) {

        if (r.kind() == null || !KINDS.contains(r.kind())) {
            throw bad("Message type must be COUNSELLING or FEEDBACK.");
        }
        if (r.subject() == null || r.subject().isBlank()) throw bad("Subject is required.");
        if (r.subject().length() > 200) throw bad("Subject is too long (max 200 characters).");
        if (r.body() == null || r.body().isBlank()) throw bad("Message is required.");

        Student student = studentRepository.findByStudentId(r.studentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student not found: " + r.studentId()));
        if (student.getEmail() == null || student.getEmail().isBlank()) {
            throw bad("No email address on file for " + student.getFullName() + ".");
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Faculty faculty = facultyRepository.findByEmployeeId(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Faculty not found."));

        Course course = r.courseCode() == null ? null : courseRepository.findByCourseCode(r.courseCode()).orElse(null);

        LocalDateTime appointment = null;
        if (r.appointmentAt() != null && !r.appointmentAt().isBlank()) {
            try { appointment = LocalDateTime.parse(r.appointmentAt()); }
            catch (Exception e) { throw bad("Appointment date is not valid."); }
        }

        StudentMessage record = StudentMessage.builder()
                .student(student).faculty(faculty).course(course)
                .kind(r.kind()).subject(r.subject().trim()).body(r.body())
                .appointmentAt(appointment).status("SENT")
                .build();

        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            record.setStatus("NOT_CONFIGURED");
            messageRepository.save(record);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Email server is not configured. Add spring.mail.* settings to application.properties. The message was saved but not sent.");
        }

        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            if (from != null && !from.isBlank()) mail.setFrom(from);
            mail.setTo(student.getEmail());
            mail.setReplyTo(faculty.getEmail());
            mail.setSubject(record.getSubject());
            mail.setText(record.getBody());
            sender.send(mail);
        } catch (MailException e) {
            record.setStatus("FAILED");
            String msg = e.getMessage() == null ? "unknown error" : e.getMessage();
            record.setError(msg.length() > 290 ? msg.substring(0, 290) : msg);
            messageRepository.save(record);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not send the email: " + record.getError());
        }

        messageRepository.save(record);
        return new EmailResult("SENT", "Email sent to " + student.getEmail() + ". Replies go to " + faculty.getEmail() + ".");
    }

    private ResponseStatusException bad(String m) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, m);
    }
}
