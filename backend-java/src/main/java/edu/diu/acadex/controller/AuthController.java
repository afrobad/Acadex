package edu.diu.acadex.controller;

import edu.diu.acadex.entity.AppUser;
import edu.diu.acadex.entity.Student;
import edu.diu.acadex.repository.AppUserRepository;
import edu.diu.acadex.repository.StudentRepository;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import edu.diu.acadex.security.JwtService;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.MailOutboxService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository userRepository;
    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final MailOutboxService mailOutboxService;

    public AuthController(AppUserRepository userRepository,
                          StudentRepository studentRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService,
                          AuditService auditService,
                          MailOutboxService mailOutboxService) {
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.mailOutboxService = mailOutboxService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> registerStudent(@Valid @RequestBody RegisterRequest req) {
        String username = req.studentId().trim();
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new IllegalArgumentException("Student ID / username already registered: " + username);
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("Email already registered: " + email);
        }

        AppUser user = new AppUser();
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setFullName(req.fullName().trim());
        user.setDepartment(req.department() != null && !req.department().isBlank() ? req.department().trim() : "Software Engineering");
        user.setActiveRole("STUDENT");
        user.setRoles(new LinkedHashSet<>(List.of("STUDENT")));
        AppUser savedUser = userRepository.save(user);

        Student student = studentRepository.findByStudentIdIgnoreCase(username).orElseGet(Student::new);
        student.setUserId(savedUser.getId());
        student.setStudentId(username);
        student.setFullName(savedUser.getFullName());
        student.setEmail(email);
        student.setPhone(req.phone());
        student.setBatch(req.batch() != null && !req.batch().isBlank() ? req.batch().trim() : "Batch 42");
        student.setSemester("Fall 2026");
        student.setSection(req.section() != null && !req.section().isBlank() ? req.section().trim() : "B2");
        student.setDepartment(savedUser.getDepartment());
        student.setNewlyRegistered(true);
        Student savedStudent = studentRepository.save(student);

        auditService.record(savedUser.getFullName(), "STUDENT_REGISTER", "STUDENT", savedStudent.getStudentId(),
                "Self-registered new student " + savedStudent.getFullName() + " (" + savedStudent.getStudentId() + ")");
        mailOutboxService.sendOrQueue(savedUser.getEmail(),
                "Welcome to Acadex Academic Hub",
                "Dear " + savedUser.getFullName() + ", your Acadex student account (" + savedStudent.getStudentId() + ") has been created.");

        String token = jwtService.generateToken(savedUser, "STUDENT");
        return buildAuthPayload(savedUser, "STUDENT", token, savedStudent);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req) {
        String identifier = req.username().trim();
        AppUser user = userRepository.findByUsernameIgnoreCase(identifier)
                .or(() -> userRepository.findByEmailIgnoreCase(identifier))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password."));

        if (!user.isEnabled() || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password.");
        }

        String requestedRole = req.role() != null && !req.role().isBlank()
                ? req.role().trim().toUpperCase(Locale.ROOT)
                : user.getActiveRole();
        if (!user.getRoles().contains(requestedRole)) {
            throw new IllegalArgumentException("User does not hold requested role: " + requestedRole);
        }
        user.setActiveRole(requestedRole);
        userRepository.save(user);

        String token = jwtService.generateToken(user, requestedRole);
        Student student = studentRepository.findByUserId(user.getId()).orElse(null);

        auditService.record(user.getFullName(), "AUTH_LOGIN", "USER", String.valueOf(user.getId()),
                "Logged in as " + user.getUsername() + " (role=" + requestedRole + ")");

        return buildAuthPayload(user, requestedRole, token, student);
    }

    @PostMapping("/switch-role")
    public Map<String, Object> switchRole(@AuthenticationPrincipal AuthPrincipal principal,
                                          @RequestBody Map<String, String> body) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        String newRole = body.getOrDefault("role", "").trim().toUpperCase(Locale.ROOT);
        AppUser user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        if (!user.getRoles().contains(newRole)) {
            throw new IllegalArgumentException("Role not assigned to this user: " + newRole);
        }
        user.setActiveRole(newRole);
        userRepository.save(user);

        String token = jwtService.generateToken(user, newRole);
        Student student = studentRepository.findByUserId(user.getId()).orElse(null);
        auditService.record(user.getFullName(), "AUTH_SWITCH_ROLE", "USER", String.valueOf(user.getId()),
                "Switched active role to " + newRole);
        return buildAuthPayload(user, newRole, token, student);
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@AuthenticationPrincipal AuthPrincipal principal) {
        if (principal != null) {
            auditService.record(principal.fullName(), "AUTH_LOGOUT", "USER", String.valueOf(principal.userId()),
                    "Logged out from role " + principal.activeRole());
        }
        return Map.of("status", "logged_out");
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal AuthPrincipal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        AppUser user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        Student student = studentRepository.findByUserId(user.getId()).orElse(null);
        return buildAuthPayload(user, principal.activeRole(), null, student);
    }

    private Map<String, Object> buildAuthPayload(AppUser user, String activeRole, String token, Student student) {
        Map<String, Object> res = new LinkedHashMap<>();
        if (token != null) res.put("token", token);
        res.put("user", Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "email", user.getEmail(),
                "fullName", user.getFullName(),
                "department", user.getDepartment(),
                "activeRole", activeRole,
                "roles", user.getRoles()
        ));
        if (student != null) {
            res.put("student", student);
        }
        return res;
    }

    public record RegisterRequest(
            @NotBlank String studentId,
            @NotBlank String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, message = "Password must be at least 6 characters") String password,
            String phone,
            String batch,
            String section,
            String department
    ) {}

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password,
            String role
    ) {}
}
