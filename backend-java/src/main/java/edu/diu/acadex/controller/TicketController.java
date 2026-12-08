package edu.diu.acadex.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import edu.diu.acadex.service.AuditService;
import edu.diu.acadex.service.MailOutboxService;
import edu.diu.acadex.service.OwnershipService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api")
public class TicketController {
    private static final Set<String> TYPES = Set.of("MAKEUP_QUIZ", "MISSED_MIDTERM", "ASSIGNMENT_EXTENSION", "PRESENTATION_RESCHEDULING", "COUNSELLING", "RESCHEDULE");
    private static final Set<String> APPOINTMENT_STATUSES = Set.of("REQUESTED", "CONFIRMED", "COMPLETED", "CANCELLED");
    private static final Set<String> ACTIVE_APPOINTMENT_STATUSES = Set.of("REQUESTED", "CONFIRMED");
    private static final DateTimeFormatter OLD_SLOT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AcademicTicketRepository tickets;
    private final CounsellingAppointmentRepository appointments;
    private final StudentRepository students;
    private final AppUserRepository users;
    private final CourseSectionRepository sections;
    private final EnrollmentRepository enrollments;
    private final MentorAssignmentRepository mentors;
    private final EarlyWarningAlertRepository alerts;
    private final AuditService audit;
    private final OwnershipService ownership;
    private final MailOutboxService mail;
    private final ObjectMapper mapper;
    private final Path uploadRoot;

    public TicketController(AcademicTicketRepository tickets, CounsellingAppointmentRepository appointments,
                            StudentRepository students, AppUserRepository users, CourseSectionRepository sections,
                            EnrollmentRepository enrollments, MentorAssignmentRepository mentors,
                            EarlyWarningAlertRepository alerts, AuditService audit, OwnershipService ownership,
                            MailOutboxService mail, ObjectMapper mapper,
                            @Value("${acadex.tickets.upload-dir:${java.io.tmpdir}/acadex-ticket-uploads}") String uploadDir) {
        this.tickets = tickets; this.appointments = appointments; this.students = students; this.users = users;
        this.sections = sections; this.enrollments = enrollments; this.mentors = mentors; this.alerts = alerts;
        this.audit = audit; this.ownership = ownership; this.mail = mail; this.mapper = mapper;
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    @GetMapping("/tickets")
    public List<AcademicTicket> listTickets(@RequestParam(required = false) String status,
                                            @RequestParam(required = false) String category,
                                            @RequestParam(required = false) String search,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String courseCode) {
        AuthPrincipal p = requiredPrincipal();
        String term = (search != null && !search.isBlank()) ? search : q;
        return visibleTickets(p).stream()
                .filter(t -> status == null || status.isBlank() || "ALL".equalsIgnoreCase(status) || status.equalsIgnoreCase(t.getStatus()))
                .filter(t -> category == null || category.isBlank() || "ALL".equalsIgnoreCase(category) || category.equalsIgnoreCase(t.getCategory()))
                .filter(t -> courseCode == null || courseCode.isBlank() || courseCode.equalsIgnoreCase(t.getCourseCode()))
                .filter(t -> term == null || term.isBlank() || ticketMatches(t, term.trim().toLowerCase(Locale.ROOT)))
                .toList();
    }

    @GetMapping("/tickets/{id}")
    public AcademicTicket getTicket(@PathVariable Long id) { return visibleTicket(id, requiredPrincipal()); }

    @PostMapping(value = "/tickets", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    public AcademicTicket createTicketJson(@RequestBody Map<String, Object> body) {
        return createTicket(body, null);
    }

    @PostMapping(value = "/tickets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public AcademicTicket createTicketUpload(@RequestParam Map<String, String> body,
                                             @RequestPart(value = "file", required = false) MultipartFile file) {
        return createTicket(body, file);
    }

    private AcademicTicket createTicket(Map<String, ?> body, MultipartFile file) {
        AuthPrincipal p = requiredPrincipal();
        Student student;
        if ("STUDENT".equals(p.activeRole())) {
            student = students.findByUserId(p.userId()).or(() -> students.findByStudentIdIgnoreCase(p.username()))
                    .orElseThrow(() -> new NoSuchElementException("Student profile not found"));
        } else {
            Object rawStudentId = body.get("studentRegId");
            if (rawStudentId == null || rawStudentId.toString().isBlank()) throw new IllegalArgumentException("Student ID is required.");
            student = students.findByStudentIdIgnoreCase(rawStudentId.toString().trim())
                    .orElseThrow(() -> new NoSuchElementException("Student not found"));
        }
        String category = requiredText(body, "category").toUpperCase(Locale.ROOT);
        if (!TYPES.contains(category)) throw new IllegalArgumentException("Unsupported ticket type.");
        String reason = optionalText(body, "reason");
        String description = optionalText(body, "description");
        if (reason.isBlank()) reason = description;
        if (reason.isBlank()) throw new IllegalArgumentException("Request reason is required.");
        if (description.isBlank()) description = reason;
        String subject = optionalText(body, "subject");
        if (subject.isBlank()) subject = category.replace('_', ' ');
        if (subject.length() > 200 || reason.length() > 8000) throw new IllegalArgumentException("Ticket text exceeds the allowed length.");

        CourseSection section = resolveSection(body, student, p);
        AcademicTicket ticket = new AcademicTicket();
        ticket.setTicketCode("TKT-" + LocalDateTime.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        ticket.setStudent(student); ticket.setStudentName(student.getFullName()); ticket.setStudentRegId(student.getStudentId());
        ticket.setSection(section); ticket.setCourseCode(section == null ? null : section.getCourse().getCode());
        ticket.setCategory(category); ticket.setSubject(subject); ticket.setDescription(description); ticket.setReason(reason);
        ticket.setPriority("MEDIUM"); ticket.setStatus("SUBMITTED"); ticket.setStatusHistoryJson("[]");
        String requestedUrl = optionalText(body, "supportingDocUrl");
        if (!requestedUrl.isBlank()) {
            if (!(requestedUrl.startsWith("https://") || requestedUrl.startsWith("http://"))) throw new IllegalArgumentException("Supporting document link must use HTTP or HTTPS.");
            ticket.setSupportingDocUrl(requestedUrl.substring(0, Math.min(requestedUrl.length(), 300)));
        }
        ticket.setAssignee(route(student, section, category));
        appendHistory(ticket, null, "SUBMITTED", "Request submitted", p);
        if (file != null && !file.isEmpty()) ticket.setAttachmentPath(saveUpload(file));
        AcademicTicket saved = tickets.save(ticket);
        audit.record(null, "TICKET_CREATE", "ACADEMIC_TICKET", saved.getTicketCode(), "Student submitted " + category + " request.");
        return saved;
    }

    @PostMapping("/tickets/from-alert/{alertId}")
    @Transactional
    public Map<String, Object> createFromAlert(@PathVariable Long alertId) {
        AuthPrincipal p = requiredPrincipal();
        if (!ownership.isFacultyRole(p)) throw new org.springframework.security.access.AccessDeniedException("Faculty or mentor role required.");
        EarlyWarningAlert alert = alerts.findById(alertId).orElseThrow(() -> new NoSuchElementException("Alert not found"));
        boolean facultyOwns = alert.getSection().getFacultyUserId().equals(p.userId());
        boolean mentorOwns = mentors.findByMentorUserId(p.userId()).stream().anyMatch(m -> m.getStudent().getId().equals(alert.getStudent().getId()));
        if (!facultyOwns && !mentorOwns) throw new NoSuchElementException("Alert not found");
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("studentRegId", alert.getStudent().getStudentId()); input.put("sectionId", alert.getSection().getId());
        input.put("category", "COUNSELLING"); input.put("subject", "Counselling follow-up: " + alert.getAlertType());
        input.put("reason", alert.getMessage()); input.put("description", alert.getRecommendedAction() == null ? alert.getMessage() : alert.getRecommendedAction());
        AcademicTicket ticket = createTicket(input, null);
        return Map.of("ticket", ticket, "prefilledFromAlertId", alertId);
    }

    @GetMapping("/tickets/unassigned")
    public List<AcademicTicket> unassignedTickets() {
        requireAdmin();
        AuthPrincipal p = requiredPrincipal();
        return tickets.findByAssigneeIsNullOrderByCreatedAtDesc().stream().filter(t -> inAdminDepartment(t, p)).toList();
    }

    @PatchMapping("/tickets/{id}/assign")
    @Transactional
    public AcademicTicket assignTicket(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        requireAdmin();
        AcademicTicket ticket = tickets.findById(id).orElseThrow(() -> new NoSuchElementException("Ticket not found"));
        if (!inAdminDepartment(ticket, requiredPrincipal())) throw new NoSuchElementException("Ticket not found");
        Long userId = body.get("assigneeId") instanceof Number n ? n.longValue() : null;
        if (userId == null) throw new IllegalArgumentException("Assignee is required.");
        AppUser assignee = users.findById(userId).orElseThrow(() -> new NoSuchElementException("Assignee not found"));
        if (assignee.getRoles().stream().noneMatch(r -> Set.of("FACULTY", "MENTOR", "DEPT_ADMIN", "SYS_ADMIN").contains(r)))
            throw new IllegalArgumentException("Assignee must have a staff role.");
        ticket.setAssignee(assignee);
        AcademicTicket saved = tickets.save(ticket);
        audit.record(null, "TICKET_ASSIGN", "ACADEMIC_TICKET", ticket.getTicketCode(), "Ticket assigned to " + assignee.getUsername());
        return saved;
    }

    @PatchMapping("/tickets/{id}/decision")
    @Transactional
    public AcademicTicket decide(@PathVariable Long id, @RequestBody Map<String, String> body) {
        AuthPrincipal p = requiredPrincipal();
        requireStaff(p);
        AcademicTicket ticket = visibleTicket(id, p);
        String target = optionalText(body, "status").toUpperCase(Locale.ROOT);
        String reason = optionalText(body, "reason");
        String remark = optionalText(body, "facultyRemark");
        if (reason.isBlank()) reason = remark;
        if (target.isBlank()) throw new IllegalArgumentException("Decision status is required.");
        if ("REJECTED".equals(target) && reason.isBlank()) throw new IllegalArgumentException("A written reason is required to reject a request.");
        if (!validTransition(ticket.getStatus(), target)) throw new IllegalArgumentException("Invalid ticket status transition: " + ticket.getStatus() + " -> " + target);
        if (!reason.isBlank()) ticket.setFacultyRemark(reason);
        else if (!remark.isBlank()) ticket.setFacultyRemark(remark);
        if (body.containsKey("aiSuggestedReply")) ticket.setAiSuggestedReply(body.get("aiSuggestedReply"));
        String prior = ticket.getStatus(); ticket.setStatus(target);
        appendHistory(ticket, prior, target, reason.isBlank() ? remark : reason, p);
        AcademicTicket saved = tickets.save(ticket);
        mail.sendOrQueue(ticket.getStudent().getEmail(), "Acadex request update: " + ticket.getTicketCode(),
                "Your request " + ticket.getTicketCode() + " status changed from " + prior + " to " + target + "."
                        + (ticket.getFacultyRemark() == null ? "" : " Faculty note: " + ticket.getFacultyRemark()));
        audit.record(null, "TICKET_DECISION", "ACADEMIC_TICKET", saved.getTicketCode(), "Ticket status changed from " + prior + " to " + target + ".");
        return saved;
    }

    // Backward-compatible endpoint used by the original Faculty Requests view.
    @PatchMapping({"/tickets/{id}", "/tickets/{id}/status"})
    @Transactional
    public AcademicTicket updateTicket(@PathVariable Long id, @RequestBody Map<String, String> body) {
        AuthPrincipal p = requiredPrincipal(); requireStaff(p); AcademicTicket ticket = visibleTicket(id, p);
        String status = optionalText(body, "status").toUpperCase(Locale.ROOT);
        String remark = body.containsKey("facultyRemark") ? body.get("facultyRemark") : body.get("resolutionNote");
        if (!status.isBlank()) {
            if (!Set.of("SUBMITTED", "PENDING", "IN_REVIEW", "AWAITING_STUDENT", "APPROVED", "REJECTED", "RESCHEDULED", "CLOSED", "SCHEDULED").contains(status))
                throw new IllegalArgumentException("Invalid ticket status.");
            String prior = ticket.getStatus(); ticket.setStatus(status);
            if (!prior.equals(status)) appendHistory(ticket, prior, status, remark, p);
        }
        if (remark != null) ticket.setFacultyRemark(remark);
        if (body.containsKey("aiSuggestedReply")) ticket.setAiSuggestedReply(body.get("aiSuggestedReply"));
        if (body.containsKey("counsellingSlot") && body.get("counsellingSlot") != null && !body.get("counsellingSlot").isBlank()) {
            ticket.setCounsellingSlot(body.get("counsellingSlot").trim());
            ticket.setCounsellingRoom(optionalText(body, "counsellingRoom").isBlank() ? "AB4-Faculty-308" : body.get("counsellingRoom").trim());
            syncLegacyAppointment(ticket, body.get("counsellingSlot").trim(), ticket.getCounsellingRoom(), remark);
        }
        AcademicTicket saved = tickets.save(ticket);
        audit.record(null, "TICKET_UPDATE", "ACADEMIC_TICKET", saved.getTicketCode(), "Updated ticket " + saved.getTicketCode());
        return saved;
    }

    @PostMapping("/tickets/{id}/ai-draft")
    public Map<String, Object> generateAiDraft(@PathVariable Long id) {
        AuthPrincipal p = requiredPrincipal(); requireStaff(p); AcademicTicket t = visibleTicket(id, p);
        String draft = "AI-generated draft: Dear " + t.getStudentName() + ", your " + t.getCategory().replace('_', ' ').toLowerCase(Locale.ROOT)
                + " request (" + t.getTicketCode() + ") is under review. Please review this message before sending.";
        audit.record(null, "TICKET_DRAFT_REPLY", "ACADEMIC_TICKET", t.getTicketCode(), "Generated editable AI reply draft.");
        return Map.of("label", "AI-generated draft", "aiSuggestedReply", draft);
    }

    @GetMapping("/tickets/{id}/attachment")
    public ResponseEntity<Resource> attachment(@PathVariable Long id) {
        AcademicTicket ticket = visibleTicket(id, requiredPrincipal());
        if (ticket.getAttachmentPath() == null || ticket.getAttachmentPath().isBlank()) throw new NoSuchElementException("Attachment not found");
        Path path = uploadRoot.resolve(ticket.getAttachmentPath()).normalize();
        if (!path.startsWith(uploadRoot) || !Files.isRegularFile(path)) throw new NoSuchElementException("Attachment not found");
        String filename = path.getFileName().toString();
        MediaType type = MediaType.APPLICATION_OCTET_STREAM;
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) type = MediaType.APPLICATION_PDF;
        else if (lower.endsWith(".png")) type = MediaType.IMAGE_PNG;
        else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) type = MediaType.IMAGE_JPEG;
        else if (lower.endsWith(".docx")) type = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        return ResponseEntity.ok().contentType(type).header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + filename + "\"").body(new FileSystemResource(path));
    }

    // Legacy booking endpoint; newer clients use /api/counselling.
    @PostMapping("/tickets/{id}/counselling")
    @Transactional
    public AcademicTicket scheduleCounselling(@PathVariable Long id, @RequestBody Map<String, String> body) {
        AuthPrincipal p = requiredPrincipal(); requireStaff(p); AcademicTicket ticket = visibleTicket(id, p);
        String slot = body.getOrDefault("counsellingSlot", body.getOrDefault("appointmentSlot", "")).trim();
        if (slot.isBlank()) throw new IllegalArgumentException("Counselling slot date/time is required.");
        String room = body.getOrDefault("counsellingRoom", body.getOrDefault("room", "AB4-Faculty-308")).trim();
        ticket.setCounsellingSlot(slot); ticket.setCounsellingRoom(room.isBlank() ? "AB4-Faculty-308" : room);
        String previous = ticket.getStatus(); ticket.setStatus("RESCHEDULED");
        if (!previous.equals("RESCHEDULED")) appendHistory(ticket, previous, "RESCHEDULED", optionalText(body, "comment"), p);
        AcademicTicket saved = tickets.save(ticket); syncLegacyAppointment(saved, slot, saved.getCounsellingRoom(), body.get("comment"));
        audit.record(null, "TICKET_COUNSELLING", "ACADEMIC_TICKET", saved.getTicketCode(), "Booked counselling slot " + slot);
        return saved;
    }

    @GetMapping({"/counselling", "/counselling-appointments"})
    public List<CounsellingAppointment> listCounsellingAppointments() {
        AuthPrincipal p = requiredPrincipal();
        if (ownership.isAdminRole(p)) return appointments.findAllByOrderByCreatedAtDesc();
        if ("STUDENT".equals(p.activeRole())) {
            Student student = currentStudent(p); return appointments.findByStudent_IdOrderByScheduledAtAsc(student.getId());
        }
        return appointments.findScheduledByStaff(p.userId());
    }

    @PostMapping("/counselling")
    @Transactional
    public CounsellingAppointment createAppointment(@RequestBody Map<String, Object> body) {
        AuthPrincipal p = requiredPrincipal();
        Long ticketId = body.get("ticketId") instanceof Number n ? n.longValue() : null;
        if (ticketId == null) throw new IllegalArgumentException("Ticket ID is required.");
        AcademicTicket ticket = visibleTicket(ticketId, p);
        if (Set.of("REJECTED", "CLOSED").contains(ticket.getStatus())) throw new IllegalArgumentException("A closed or rejected ticket cannot receive a counselling appointment.");
        LocalDateTime start = parseDateTime(optionalText(body, "scheduledAt"));
        int duration = body.get("durationMinutes") instanceof Number n ? n.intValue() : 30;
        if (duration < 10 || duration > 240) throw new IllegalArgumentException("Appointment duration must be between 10 and 240 minutes.");
        AppUser assignee = ticket.getAssignee();
        if (assignee == null) throw new IllegalArgumentException("Ticket must be assigned before scheduling.");
        CounsellingAppointment appointment = appointments.findByTicket_Id(ticketId).orElseGet(CounsellingAppointment::new);
        assertNoConflict(assignee.getId(), start, duration, appointment.getId());
        appointment.setTicket(ticket); appointment.setStudent(ticket.getStudent()); appointment.setMentorOrFaculty(assignee);
        appointment.setStudentName(ticket.getStudentName()); appointment.setStudentRegId(ticket.getStudentRegId());
        appointment.setCourseCode(ticket.getCourseCode()); appointment.setScheduledAt(start); appointment.setDurationMinutes(duration);
        appointment.setAppointmentSlot(start + " (" + duration + " min)");
        appointment.setRoom(optionalText(body, "room").isBlank() ? "AB4-Faculty-308" : optionalText(body, "room"));
        appointment.setRoomOrLink(optionalText(body, "roomOrLink").isBlank() ? appointment.getRoom() : optionalText(body, "roomOrLink"));
        appointment.setStatus("REQUESTED"); appointment.setNotes(optionalText(body, "notes"));
        CounsellingAppointment saved = appointments.save(appointment);
        ticket.setCounsellingSlot(appointment.getAppointmentSlot()); ticket.setCounsellingRoom(appointment.getRoom()); tickets.save(ticket);
        audit.record(null, "COUNSELLING_BOOK", "COUNSELLING_APPOINTMENT", String.valueOf(saved.getId()), "Requested appointment for ticket " + ticket.getTicketCode());
        return saved;
    }

    @PatchMapping({"/counselling/{id}", "/counselling-appointments/{id}"})
    @Transactional
    public CounsellingAppointment updateAppointment(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        AuthPrincipal p = requiredPrincipal(); CounsellingAppointment a = appointments.findById(id).orElseThrow(() -> new NoSuchElementException("Appointment not found"));
        visibleTicket(a.getTicket().getId(), p);
        String status = optionalText(body, "status").toUpperCase(Locale.ROOT);
        String previousStatus = a.getStatus();
        if ("STUDENT".equals(p.activeRole()) && (!"CANCELLED".equals(status) || body.containsKey("scheduledAt") || body.containsKey("durationMinutes")))
            throw new org.springframework.security.access.AccessDeniedException("Students may only cancel their own requested appointments.");
        if (!status.isBlank() && !APPOINTMENT_STATUSES.contains(status)) throw new IllegalArgumentException("Invalid counselling appointment status.");
        LocalDateTime start = body.containsKey("scheduledAt") ? parseDateTime(optionalText(body, "scheduledAt")) : a.getScheduledAt();
        int duration = body.get("durationMinutes") instanceof Number n ? n.intValue() : a.getDurationMinutes();
        if (duration < 10 || duration > 240) throw new IllegalArgumentException("Appointment duration must be between 10 and 240 minutes.");
        if (start != null && (body.containsKey("scheduledAt") || body.containsKey("durationMinutes")))
            assertNoConflict(a.getMentorOrFaculty().getId(), start, duration, id);
        if (start != null) { a.setScheduledAt(start); a.setAppointmentSlot(start + " (" + duration + " min)"); }
        a.setDurationMinutes(duration);
        if (body.containsKey("roomOrLink")) a.setRoomOrLink(optionalText(body, "roomOrLink"));
        if (body.containsKey("room")) a.setRoom(optionalText(body, "room"));
        if (body.containsKey("notes")) a.setNotes(optionalText(body, "notes"));
        if (!status.isBlank()) a.setStatus(status);
        CounsellingAppointment saved = appointments.save(a);
        if (!status.isBlank() && !status.equalsIgnoreCase(previousStatus)) {
            mail.sendOrQueue(a.getStudent().getEmail(), "Counselling appointment update: " + a.getTicket().getTicketCode(),
                    "Your counselling appointment status is now " + status + ". " + Optional.ofNullable(a.getAppointmentSlot()).orElse(""));
        }
        audit.record(null, "COUNSELLING_" + (status.isBlank() ? "RESCHEDULE" : status), "COUNSELLING_APPOINTMENT", String.valueOf(id), "Updated counselling appointment for " + a.getTicket().getTicketCode());
        return saved;
    }

    // Compatibility for existing app callers. Ticket removal is intentionally disabled to keep the audit trail.
    @DeleteMapping("/tickets/{id}")
    public void deleteTicket(@PathVariable Long id) { throw new IllegalArgumentException("Tickets cannot be deleted; close or cancel the request instead."); }

    private CourseSection resolveSection(Map<String, ?> body, Student student, AuthPrincipal p) {
        Long sectionId = body.get("sectionId") instanceof Number n ? n.longValue() : null;
        String courseCode = optionalText(body, "courseCode");
        CourseSection section = sectionId == null ? null : sections.findById(sectionId).orElseThrow(() -> new NoSuchElementException("Section not found"));
        if (section == null && !courseCode.isBlank()) section = sections.findAll().stream()
                .filter(s -> s.getCourse().getCode().equalsIgnoreCase(courseCode.trim()))
                .filter(s -> enrollments.findByStudentIdAndSectionId(student.getId(), s.getId()).isPresent())
                .findFirst().orElseThrow(() -> new NoSuchElementException("Enrolled section not found"));
        if (section != null) {
            if ("STUDENT".equals(p.activeRole()) && enrollments.findByStudentIdAndSectionId(student.getId(), section.getId()).isEmpty())
                throw new NoSuchElementException("Section not found");
            if (ownership.isFacultyRole(p) && !section.getFacultyUserId().equals(p.userId())
                    && mentors.findByMentorUserId(p.userId()).stream().noneMatch(m -> m.getStudent().getId().equals(student.getId())))
                throw new NoSuchElementException("Section not found");
        }
        return section;
    }

    private AppUser route(Student student, CourseSection section, String category) {
        if ("COUNSELLING".equals(category)) {
            List<MentorAssignment> assigned = mentors.findAll().stream().filter(m -> m.getStudent().getId().equals(student.getId())).toList();
            if (!assigned.isEmpty()) return users.findById(assigned.get(0).getMentorUserId()).orElse(null);
        }
        if (section != null) return users.findById(section.getFacultyUserId()).orElse(null);
        return mentors.findAll().stream().filter(m -> m.getStudent().getId().equals(student.getId())).findFirst()
                .flatMap(m -> users.findById(m.getMentorUserId())).orElseGet(this::departmentAdmin);
    }

    private AppUser departmentAdmin() {
        List<AppUser> staff = users.findAll();
        return staff.stream().filter(u -> "DEPT_ADMIN".equals(u.getActiveRole())).findFirst()
                .or(() -> staff.stream().filter(u -> "SYS_ADMIN".equals(u.getActiveRole())).findFirst())
                .orElse(null);
    }

    private void assertNoConflict(Long staffId, LocalDateTime start, int duration, Long exceptId) {
        LocalDateTime end = start.plusMinutes(duration);
        boolean conflict = appointments.findActiveByStaffAndStatus(staffId, ACTIVE_APPOINTMENT_STATUSES).stream()
                .filter(a -> !Objects.equals(a.getId(), exceptId) && a.getScheduledAt() != null)
                .anyMatch(a -> start.isBefore(a.getScheduledAt().plusMinutes(a.getDurationMinutes())) && end.isAfter(a.getScheduledAt()));
        if (conflict) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT, "This faculty or mentor already has an appointment during that time.");
    }

    private AcademicTicket visibleTicket(Long id, AuthPrincipal p) {
        AcademicTicket t = tickets.findById(id).orElseThrow(() -> new NoSuchElementException("Ticket not found"));
        if (ownership.isAdminRole(p)) {
            if (!inAdminDepartment(t, p)) throw new NoSuchElementException("Ticket not found");
            return t;
        }
        if ("STUDENT".equals(p.activeRole())) {
            if (t.getStudent() == null || !Objects.equals(t.getStudent().getId(), currentStudent(p).getId())) throw new NoSuchElementException("Ticket not found");
            return t;
        }
        if (!ownership.isFacultyRole(p) || t.getAssignee() == null || !Objects.equals(t.getAssignee().getId(), p.userId()))
            throw new NoSuchElementException("Ticket not found");
        return t;
    }

    private List<AcademicTicket> visibleTickets(AuthPrincipal p) {
        if (ownership.isAdminRole(p)) return tickets.findAllByOrderByCreatedAtDesc().stream().filter(t -> inAdminDepartment(t, p)).toList();
        if ("STUDENT".equals(p.activeRole())) {
            String id = currentStudent(p).getStudentId();
            return tickets.findAllByOrderByCreatedAtDesc().stream().filter(t -> id.equalsIgnoreCase(t.getStudentRegId())).toList();
        }
        if (ownership.isFacultyRole(p)) return tickets.findByAssignee_IdOrderByCreatedAtDesc(p.userId());
        throw new org.springframework.security.access.AccessDeniedException("Ticket access denied.");
    }

    private Student currentStudent(AuthPrincipal p) {
        return students.findByUserId(p.userId()).or(() -> students.findByStudentIdIgnoreCase(p.username()))
                .orElseThrow(() -> new NoSuchElementException("Student profile not found"));
    }
    private AuthPrincipal requiredPrincipal() {
        AuthPrincipal p = ownership.currentPrincipal();
        if (p == null) throw new org.springframework.security.access.AccessDeniedException("Authentication required.");
        return p;
    }
    private void requireAdmin() { if (!ownership.isAdminRole(requiredPrincipal())) throw new org.springframework.security.access.AccessDeniedException("Department admin role required."); }
    private void requireStaff(AuthPrincipal p) {
        if (!ownership.isFacultyRole(p) && !ownership.isAdminRole(p)) throw new org.springframework.security.access.AccessDeniedException("Faculty or mentor role required.");
    }
    private boolean inAdminDepartment(AcademicTicket ticket, AuthPrincipal p) {
        if ("SYS_ADMIN".equals(p.activeRole())) return true;
        String department = users.findById(p.userId()).map(AppUser::getDepartment).orElse("");
        return ticket.getStudent() != null && department.equalsIgnoreCase(ticket.getStudent().getDepartment());
    }
    private boolean ticketMatches(AcademicTicket t, String term) {
        return strings(t.getTicketCode(), t.getStudentName(), t.getStudentRegId(), t.getSubject(), t.getCourseCode()).stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains(term));
    }
    private List<String> strings(String... values) { return Arrays.stream(values).filter(Objects::nonNull).toList(); }
    private String requiredText(Map<String, ?> body, String key) { String v = optionalText(body, key); if (v.isBlank()) throw new IllegalArgumentException(key + " is required."); return v; }
    private String optionalText(Map<String, ?> body, String key) { Object v = body.get(key); return v == null ? "" : v.toString().trim(); }
    private boolean validTransition(String from, String to) {
        return switch (from) {
            case "SUBMITTED" -> "IN_REVIEW".equals(to);
            case "IN_REVIEW" -> Set.of("AWAITING_STUDENT", "APPROVED", "REJECTED", "RESCHEDULED").contains(to);
            case "AWAITING_STUDENT" -> "IN_REVIEW".equals(to);
            case "APPROVED", "REJECTED", "RESCHEDULED" -> "CLOSED".equals(to);
            default -> false;
        };
    }
    private void appendHistory(AcademicTicket t, String from, String to, String remark, AuthPrincipal p) {
        try {
            List<Map<String, Object>> history = t.getStatusHistoryJson() == null || t.getStatusHistoryJson().isBlank()
                    ? new ArrayList<>() : mapper.readValue(t.getStatusHistoryJson(), new TypeReference<>() {});
            Map<String, Object> item = new LinkedHashMap<>(); item.put("timestamp", LocalDateTime.now().toString());
            item.put("fromStatus", from); item.put("toStatus", to); item.put("actor", p.username()); item.put("actorRole", p.activeRole());
            if (remark != null && !remark.isBlank()) item.put("remark", remark.trim());
            history.add(item); t.setStatusHistoryJson(mapper.writeValueAsString(history));
        } catch (IOException ex) { throw new IllegalStateException("Could not update ticket history.", ex); }
    }
    private String saveUpload(MultipartFile file) {
        String original = Optional.ofNullable(file.getOriginalFilename()).orElse("");
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!Set.of("pdf", "png", "jpg", "jpeg", "docx").contains(ext)) throw new IllegalArgumentException("Only PDF, PNG, JPG, JPEG, and DOCX files are allowed.");
        if (file.getSize() > 5L * 1024 * 1024) throw new IllegalArgumentException("Attachment must be 5 MB or smaller.");
        try {
            byte[] bytes = file.getBytes();
            if (looksExecutable(bytes) || ("pdf".equals(ext) && !starts(bytes, "%PDF-"))
                    || ("png".equals(ext) && !starts(bytes, new byte[]{(byte)137,80,78,71,13,10,26,10}))
                    || (("jpg".equals(ext) || "jpeg".equals(ext)) && !(bytes.length > 2 && (bytes[0]&255)==255 && (bytes[1]&255)==216))
                    || ("docx".equals(ext) && !starts(bytes, new byte[]{'P','K'})))
                throw new IllegalArgumentException("The attachment content does not match an allowed document type.");
            Files.createDirectories(uploadRoot);
            String stored = UUID.randomUUID() + "." + ext;
            Files.write(uploadRoot.resolve(stored), bytes, StandardOpenOption.CREATE_NEW);
            return stored;
        } catch (IOException ex) { throw new IllegalStateException("Could not store ticket attachment.", ex); }
    }
    private boolean starts(byte[] data, String prefix) { return data.length >= prefix.length() && new String(data, 0, prefix.length(), java.nio.charset.StandardCharsets.US_ASCII).equals(prefix); }
    private boolean starts(byte[] data, byte[] prefix) { if (data.length < prefix.length) return false; for (int i=0;i<prefix.length;i++) if(data[i]!=prefix[i]) return false; return true; }
    private boolean looksExecutable(byte[] data) {
        if (data.length >= 2 && data[0] == 'M' && data[1] == 'Z') return true;
        String head = new String(data, 0, Math.min(data.length, 512), java.nio.charset.StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        return head.startsWith("#!") || head.contains("<script") || head.contains("powershell") || head.contains("@echo off");
    }
    private LocalDateTime parseDateTime(String value) {
        if (value.isBlank()) throw new IllegalArgumentException("Appointment date and time are required.");
        try { return LocalDateTime.parse(value); } catch (Exception ignored) {
            try { return LocalDateTime.parse(value, OLD_SLOT); } catch (Exception ex) { throw new IllegalArgumentException("Use a valid appointment date and time."); }
        }
    }
    private void syncLegacyAppointment(AcademicTicket t, String slot, String room, String notes) {
        CounsellingAppointment a = appointments.findByTicket_Id(t.getId()).orElseGet(CounsellingAppointment::new);
        a.setTicket(t); a.setStudent(t.getStudent()); a.setMentorOrFaculty(t.getAssignee()); a.setStudentName(t.getStudentName());
        a.setStudentRegId(t.getStudentRegId()); a.setCourseCode(t.getCourseCode()); a.setAppointmentSlot(slot); a.setRoom(room);
        a.setRoomOrLink(room); a.setStatus("REQUESTED"); a.setNotes(notes == null || notes.isBlank() ? t.getSubject() : notes);
        String candidate = slot.length() >= 16 ? slot.substring(0, 16) : "";
        try { a.setScheduledAt(LocalDateTime.parse(candidate, OLD_SLOT)); } catch (Exception ignored) { /* Keep legacy free-form slot. */ }
        if (a.getScheduledAt() == null) a.setStatus("CANCELLED"); // never create an unbookable active slot without a parseable start
        appointments.save(a);
    }
}
