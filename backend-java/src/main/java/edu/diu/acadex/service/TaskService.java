package edu.diu.acadex.service;

import edu.diu.acadex.entity.CourseSection;
import edu.diu.acadex.entity.FacultyTask;
import edu.diu.acadex.repository.CounsellingAppointmentRepository;
import edu.diu.acadex.repository.CourseSectionRepository;
import edu.diu.acadex.repository.FacultyTaskRepository;
import edu.diu.acadex.repository.ScheduleSlotRepository;
import edu.diu.acadex.security.JwtAuthFilter.AuthPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TaskService {

    private static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "URGENT");
    private static final Set<String> VALID_STATUSES = Set.of("TO_DO", "IN_PROGRESS", "DONE");

    private final FacultyTaskRepository taskRepository;
    private final CourseSectionRepository sectionRepository;
    private final ScheduleSlotRepository scheduleSlotRepository;
    private final CounsellingAppointmentRepository appointmentRepository;
    private final OwnershipService ownershipService;
    private final AIService aiService;
    private final AuditService auditService;
    private final boolean googleCalendarEnabled;

    public TaskService(FacultyTaskRepository taskRepository,
                       CourseSectionRepository sectionRepository,
                       ScheduleSlotRepository scheduleSlotRepository,
                       CounsellingAppointmentRepository appointmentRepository,
                       OwnershipService ownershipService,
                       AIService aiService,
                       AuditService auditService,
                       @Value("${acadex.calendar.google.enabled:false}") boolean googleCalendarEnabled) {
        this.taskRepository = taskRepository;
        this.sectionRepository = sectionRepository;
        this.scheduleSlotRepository = scheduleSlotRepository;
        this.appointmentRepository = appointmentRepository;
        this.ownershipService = ownershipService;
        this.aiService = aiService;
        this.auditService = auditService;
        this.googleCalendarEnabled = googleCalendarEnabled;
    }

    @Transactional(readOnly = true)
    public List<FacultyTask> listTasks(String status, String priority, Boolean overdueOnly) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<FacultyTask> base = (p != null && !ownershipService.isAdminRole(p))
                ? taskRepository.findByFacultyUserIdOrderByDueDateAscIdDesc(p.userId())
                : taskRepository.findAllByOrderByDueDateAscIdDesc();

        LocalDate today = LocalDate.now();
        return base.stream()
                .filter(t -> status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)
                        || status.trim().equalsIgnoreCase(t.getStatus()))
                .filter(t -> priority == null || priority.isBlank() || "ALL".equalsIgnoreCase(priority)
                        || priority.trim().equalsIgnoreCase(t.getPriority()))
                .filter(t -> !Boolean.TRUE.equals(overdueOnly)
                        || (t.getDueDate() != null && t.getDueDate().isBefore(today) && !"DONE".equalsIgnoreCase(t.getStatus())))
                .collect(Collectors.toList());
    }

    @Transactional
    public FacultyTask createManualTask(FacultyTask payload) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        validateTaskFields(payload);
        if (payload.getSectionId() != null) {
            verifyOwnedSection(payload.getSectionId(), p);
        }
        payload.setId(null);
        if (p != null) {
            payload.setFacultyUserId(p.userId());
        }
        if (payload.getStatus() == null || payload.getStatus().isBlank()) payload.setStatus("TO_DO");
        if (payload.getPriority() == null || payload.getPriority().isBlank()) payload.setPriority("MEDIUM");
        if (payload.getCategory() == null || payload.getCategory().isBlank()) payload.setCategory("GENERAL");
        if (payload.getSource() == null || payload.getSource().isBlank()) payload.setSource("MANUAL");

        FacultyTask saved = taskRepository.save(payload);
        auditService.record(p != null ? p.username() : "system", "TASK_CREATE", "FACULTY_TASK",
                String.valueOf(saved.getId()), "Created task: " + saved.getTitle());
        return saved;
    }

    public List<Map<String, Object>> extractFromNotice(String rawText, String courseCode, Long sectionId,
                                                     LocalDate referenceDate, String providerOverride) {
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (sectionId != null) {
            CourseSection sec = verifyOwnedSection(sectionId, p);
            if (courseCode == null || courseCode.isBlank()) {
                courseCode = sec.getCourse().getCode();
            }
        }
        AIService.ExtractionOutcome outcome = aiService.extractTaskProposals(
                rawText, courseCode, sectionId, referenceDate, providerOverride);

        if (outcome.notice() != null && !outcome.notice().isBlank()) {
            outcome.proposals().forEach(item -> item.put("aiNotice", outcome.notice()));
        }
        return outcome.proposals();
    }

    @Transactional
    public Map<String, Object> confirmExtractedTasks(List<FacultyTask> proposals, boolean syncCalendar) {
        if (proposals == null || proposals.isEmpty()) {
            throw new IllegalArgumentException("At least one task proposal must be selected to confirm.");
        }
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<FacultyTask> validated = new ArrayList<>();

        for (FacultyTask item : proposals) {
            validateTaskFields(item);
            if (item.getSectionId() != null) {
                verifyOwnedSection(item.getSectionId(), p);
            }
            FacultyTask entity = new FacultyTask();
            if (p != null) entity.setFacultyUserId(p.userId());
            entity.setSectionId(item.getSectionId());
            entity.setTitle(item.getTitle().trim());
            entity.setDescription(item.getDescription());
            entity.setCourseCode(item.getCourseCode());
            entity.setCategory(item.getCategory() != null && !item.getCategory().isBlank() ? item.getCategory().trim().toUpperCase(Locale.ROOT) : "GENERAL");
            entity.setPriority(normalizePriority(item.getPriority()));
            entity.setStatus(normalizeStatus(item.getStatus()));
            entity.setDueDate(item.getDueDate());
            entity.setEventStart(item.getEventStart());
            entity.setEventEnd(item.getEventEnd());
            entity.setSource("AI_EXTRACTED");
            entity.setCreatedByAgent(true);
            entity.setCalendarSynced(syncCalendar && googleCalendarEnabled && (item.getEventStart() != null || item.getDueDate() != null));
            validated.add(entity);
        }

        List<FacultyTask> saved = taskRepository.saveAll(validated);
        String calendarMsg = syncCalendar
                ? (googleCalendarEnabled
                ? "Synced scheduled task events to Google Calendar."
                : "Google Calendar is not configured; tasks saved to your local Acadex schedule.")
                : "Tasks saved to MySQL without external calendar sync.";

        auditService.record(p != null ? p.username() : "system",
                "TASK_CONFIRM",
                "FACULTY_TASK",
                saved.stream().map(t -> String.valueOf(t.getId())).collect(Collectors.joining(",")),
                "Confirmed and saved " + saved.size() + " AI-extracted task(s) to MySQL (" + calendarMsg + ")");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("savedCount", saved.size());
        result.put("calendarSynced", googleCalendarEnabled && syncCalendar);
        result.put("calendarMessage", calendarMsg);
        result.put("tasks", saved);
        return result;
    }

    @Transactional(readOnly = true)
    public FacultyTask getOwnedTask(Long id) {
        return requireOwnedTask(id);
    }

    @Transactional
    public FacultyTask updateTaskFull(Long id, FacultyTask payload) {
        FacultyTask task = requireOwnedTask(id);
        validateTaskFields(payload);
        task.setTitle(payload.getTitle().trim());
        task.setDescription(payload.getDescription());
        task.setCourseCode(payload.getCourseCode());
        if (payload.getSectionId() != null) {
            verifyOwnedSection(payload.getSectionId(), ownershipService.currentPrincipal());
        }
        task.setSectionId(payload.getSectionId());
        if (payload.getCategory() != null && !payload.getCategory().isBlank()) {
            task.setCategory(payload.getCategory().trim().toUpperCase(Locale.ROOT));
        }
        task.setPriority(normalizePriority(payload.getPriority()));
        task.setStatus(normalizeStatus(payload.getStatus()));
        task.setDueDate(payload.getDueDate());
        task.setEventStart(payload.getEventStart());
        task.setEventEnd(payload.getEventEnd());
        return taskRepository.save(task);
    }

    @Transactional
    public FacultyTask patchTask(Long id, Map<String, String> body) {
        FacultyTask task = requireOwnedTask(id);
        if (body.containsKey("status") && body.get("status") != null && !body.get("status").isBlank()) {
            task.setStatus(normalizeStatus(body.get("status")));
        }
        if (body.containsKey("priority") && body.get("priority") != null && !body.get("priority").isBlank()) {
            task.setPriority(normalizePriority(body.get("priority")));
        }
        if (body.containsKey("title") && body.get("title") != null) {
            String t = body.get("title").trim();
            if (t.isBlank()) throw new IllegalArgumentException("Task title cannot be empty.");
            task.setTitle(t);
        }
        if (body.containsKey("description")) {
            task.setDescription(body.get("description"));
        }
        if (body.containsKey("dueDate")) {
            String d = body.get("dueDate");
            task.setDueDate(d != null && !d.isBlank() ? LocalDate.parse(d.trim()) : null);
        }
        if (body.containsKey("eventStart")) {
            String es = body.get("eventStart");
            task.setEventStart(es != null && !es.isBlank() ? LocalDateTime.parse(es.trim()) : null);
        }
        if (body.containsKey("eventEnd")) {
            String ee = body.get("eventEnd");
            task.setEventEnd(ee != null && !ee.isBlank() ? LocalDateTime.parse(ee.trim()) : null);
        }
        if (task.getEventStart() != null && task.getEventEnd() != null && task.getEventEnd().isBefore(task.getEventStart())) {
            throw new IllegalArgumentException("Event end time must not be earlier than start time.");
        }

        FacultyTask saved = taskRepository.save(task);
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system", "TASK_STATUS", "FACULTY_TASK", String.valueOf(id),
                "Updated task #" + id + " (" + saved.getTitle() + ") -> " + saved.getStatus());
        return saved;
    }

    @Transactional
    public void deleteTask(Long id) {
        FacultyTask task = requireOwnedTask(id);
        taskRepository.delete(task);
        AuthPrincipal p = ownershipService.currentPrincipal();
        auditService.record(p != null ? p.username() : "system", "TASK_DELETE", "FACULTY_TASK", String.valueOf(id),
                "Deleted task #" + id + " (" + task.getTitle() + ")");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getScheduleFeed() {
        AuthPrincipal p = ownershipService.currentPrincipal();
        List<FacultyTask> myTasks = listTasks(null, null, false);
        LocalDate today = LocalDate.now();
        long overdueCount = myTasks.stream()
                .filter(t -> t.getDueDate() != null && t.getDueDate().isBefore(today) && !"DONE".equalsIgnoreCase(t.getStatus()))
                .count();

        List<?> slots = scheduleSlotRepository.findAllByOrderByDayOfWeekAscStartTimeAsc().stream()
                .filter(s -> p == null || ownershipService.isAdminRole(p)
                        || s.getFacultyUserId() == null || Objects.equals(s.getFacultyUserId(), p.userId()))
                .collect(Collectors.toList());

        List<?> appts = p != null && !ownershipService.isAdminRole(p)
                ? appointmentRepository.findScheduledByStaff(p.userId())
                : appointmentRepository.findAllByOrderByCreatedAtDesc();

        Map<String, Object> feed = new LinkedHashMap<>();
        feed.put("tasks", myTasks);
        feed.put("overdueCount", overdueCount);
        feed.put("scheduleSlots", slots);
        feed.put("appointments", appts);
        feed.put("calendarIntegrationEnabled", googleCalendarEnabled);
        return feed;
    }

    private FacultyTask requireOwnedTask(Long id) {
        FacultyTask task = taskRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Task not found: " + id));
        AuthPrincipal p = ownershipService.currentPrincipal();
        if (p != null && !ownershipService.isAdminRole(p)
                && (task.getFacultyUserId() == null || !Objects.equals(task.getFacultyUserId(), p.userId()))) {
            throw new NoSuchElementException("Task not found");
        }
        return task;
    }

    private CourseSection verifyOwnedSection(Long sectionId, AuthPrincipal p) {
        CourseSection sec = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new NoSuchElementException("Section not found"));
        if (p != null && !ownershipService.isAdminRole(p) && !Objects.equals(sec.getFacultyUserId(), p.userId())) {
            throw new NoSuchElementException("Section not found");
        }
        return sec;
    }

    private void validateTaskFields(FacultyTask t) {
        if (t == null || t.getTitle() == null || t.getTitle().isBlank()) {
            throw new IllegalArgumentException("Task title cannot be empty.");
        }
        if (t.getTitle().length() > 200) {
            throw new IllegalArgumentException("Task title cannot exceed 200 characters.");
        }
        normalizePriority(t.getPriority());
        normalizeStatus(t.getStatus());
        if (t.getEventStart() != null && t.getEventEnd() != null && t.getEventEnd().isBefore(t.getEventStart())) {
            throw new IllegalArgumentException("Event end time cannot precede start time.");
        }
    }

    private String normalizePriority(String raw) {
        if (raw == null || raw.isBlank()) return "MEDIUM";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_PRIORITIES.contains(up)) {
            throw new IllegalArgumentException("Invalid priority '" + raw + "'. Allowed: LOW, MEDIUM, HIGH, URGENT.");
        }
        return up;
    }

    private String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) return "TO_DO";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(up)) {
            throw new IllegalArgumentException("Invalid status '" + raw + "'. Allowed: TO_DO, IN_PROGRESS, DONE.");
        }
        return up;
    }
}
