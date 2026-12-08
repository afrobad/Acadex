package edu.diu.acadex.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AgentService {

    private static final String DEFAULT_SESSION = "default-workspace";
    private static final Set<String> POLICY_STOP_WORDS = Set.of(
            "what", "is", "the", "for", "and", "are", "how", "can", "does", "with", "about", "in", "on", "of", "to",
            "policy", "policies", "document", "documents", "diu", "swe", "rule", "rules", "when", "where", "explain", "tell", "me"
    );

    private final CourseRepository courseRepository;
    private final AssessmentPlanRepository planRepository;
    private final StudentRepository studentRepository;
    private final MarkRepository markRepository;
    private final AcademicTicketRepository ticketRepository;
    private final FacultyTaskRepository taskRepository;
    private final ScheduleSlotRepository scheduleRepository;
    private final PolicyDocumentRepository policyRepository;
    private final AssessmentTemplateRepository assessmentRepository;
    private final RecommendationLetterRepository recommendationRepository;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository chatRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AgentService(CourseRepository courseRepository,
                        AssessmentPlanRepository planRepository,
                        StudentRepository studentRepository,
                        MarkRepository markRepository,
                        AcademicTicketRepository ticketRepository,
                        FacultyTaskRepository taskRepository,
                        ScheduleSlotRepository scheduleRepository,
                        PolicyDocumentRepository policyRepository,
                        AssessmentTemplateRepository assessmentRepository,
                        RecommendationLetterRepository recommendationRepository,
                        ChatSessionRepository sessionRepository,
                        ChatMessageRepository chatRepository,
                        AuditService auditService) {
        this.courseRepository = courseRepository;
        this.planRepository = planRepository;
        this.studentRepository = studentRepository;
        this.markRepository = markRepository;
        this.ticketRepository = ticketRepository;
        this.taskRepository = taskRepository;
        this.scheduleRepository = scheduleRepository;
        this.policyRepository = policyRepository;
        this.assessmentRepository = assessmentRepository;
        this.recommendationRepository = recommendationRepository;
        this.sessionRepository = sessionRepository;
        this.chatRepository = chatRepository;
        this.auditService = auditService;
    }

    public List<ChatSession> listSessions() {
        return sessionRepository.findAllByOrderByUpdatedAtDesc();
    }

    @Transactional
    public ChatSession createSession(String title, String courseCode) {
        ChatSession s = new ChatSession();
        s.setSessionKey("sess-" + UUID.randomUUID().toString().substring(0, 8));
        s.setTitle(title != null && !title.isBlank() ? title.trim() : "Faculty Operations Session");
        s.setCourseCode(courseCode != null && !courseCode.isBlank() ? courseCode.trim().toUpperCase(Locale.ROOT) : "SE 331");
        ChatSession saved = sessionRepository.save(s);

        ChatMessage greeting = new ChatMessage();
        greeting.setSessionId(saved.getSessionKey());
        greeting.setSender("AGENT");
        greeting.setDetectedIntent("SYSTEM_GREETING");
        greeting.setActionSummary("Opened course-context session (" + saved.getCourseCode() + ")");
        greeting.setMessageText("Session ready for **" + saved.getTitle() + "** (Course Context: `" + saved.getCourseCode() + "`). Ask about policies, marks, tickets, tasks, or routine.");
        chatRepository.save(greeting);
        return saved;
    }

    @Transactional
    public void deleteSession(String sessionKeyOrId) {
        Optional<ChatSession> byKey = sessionRepository.findBySessionKey(sessionKeyOrId);
        if (byKey.isPresent()) {
            chatRepository.deleteBySessionId(byKey.get().getSessionKey());
            sessionRepository.delete(byKey.get());
            return;
        }
        try {
            Long id = Long.parseLong(sessionKeyOrId);
            sessionRepository.findById(id).ifPresent(s -> {
                chatRepository.deleteBySessionId(s.getSessionKey());
                sessionRepository.delete(s);
            });
        } catch (NumberFormatException ignored) {}
    }

    public List<ChatMessage> getHistory(String sessionId) {
        String sid = (sessionId == null || sessionId.isBlank()) ? DEFAULT_SESSION : sessionId;
        return chatRepository.findBySessionIdOrderByCreatedAtAscIdAsc(sid);
    }

    @Transactional
    public void clearHistory(String sessionId) {
        String sid = (sessionId == null || sessionId.isBlank()) ? DEFAULT_SESSION : sessionId;
        chatRepository.deleteBySessionId(sid);
        ChatMessage greeting = new ChatMessage();
        greeting.setSessionId(sid);
        greeting.setSender("AGENT");
        greeting.setDetectedIntent("SYSTEM_GREETING");
        greeting.setActionSummary("Started fresh Acadex command session");
        greeting.setMessageText("Ready for your next command, Rahat Uddin Azad · Faculty. Tell Acadex what you need — it understands, acts, and gets it done.");
        chatRepository.save(greeting);
    }

    @Transactional
    public Map<String, Object> processCommand(String prompt, String sessionId) {
        return processCommand(prompt, sessionId, null);
    }

    @Transactional
    public Map<String, Object> processCommand(String prompt, String sessionId, String courseContext) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Command prompt cannot be empty");
        }
        String sid = (sessionId == null || sessionId.isBlank()) ? DEFAULT_SESSION : sessionId;
        String cleanPrompt = prompt.trim();
        String lower = cleanPrompt.toLowerCase(Locale.ROOT);

        // Ensure ChatSession exists and update timestamp
        ChatSession session = sessionRepository.findBySessionKey(sid).orElseGet(() -> {
            ChatSession cs = new ChatSession();
            cs.setSessionKey(sid);
            cs.setTitle("Faculty Operations Session");
            cs.setCourseCode(courseContext != null ? courseContext : "SE 331");
            return sessionRepository.save(cs);
        });
        if (courseContext != null && !courseContext.isBlank()) {
            session.setCourseCode(courseContext);
        }
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);

        String effectiveCourse = (courseContext != null && !courseContext.isBlank())
                ? courseContext
                : session.getCourseCode();

        ChatMessage userMsg = new ChatMessage();
        userMsg.setSessionId(sid);
        userMsg.setSender("USER");
        userMsg.setMessageText(cleanPrompt);
        chatRepository.save(userMsg);

        AgentOutcome outcome = routeIntent(cleanPrompt, lower, effectiveCourse);

        ChatMessage agentMsg = new ChatMessage();
        agentMsg.setSessionId(sid);
        agentMsg.setSender("AGENT");
        agentMsg.setMessageText(outcome.reply);
        agentMsg.setDetectedIntent(outcome.intent);
        agentMsg.setActionSummary(outcome.actionSummary);
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("navigateTab", outcome.navigateTab != null ? outcome.navigateTab : "");
            meta.put("suggestedPrompts", outcome.suggestedPrompts);
            meta.put("requiresConfirmation", outcome.requiresConfirmation);
            meta.put("courseContext", effectiveCourse != null ? effectiveCourse : "");
            if (outcome.confirmationPayload != null) {
                meta.put("confirmationPayload", outcome.confirmationPayload);
            }
            agentMsg.setMetadataJson(objectMapper.writeValueAsString(meta));
        } catch (Exception ignored) {}
        chatRepository.save(agentMsg);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("sessionId", sid);
        response.put("courseContext", effectiveCourse);
        response.put("userMessage", userMsg);
        response.put("agentMessage", agentMsg);
        response.put("intent", outcome.intent);
        response.put("actionSummary", outcome.actionSummary);
        response.put("navigateTab", outcome.navigateTab);
        response.put("requiresConfirmation", outcome.requiresConfirmation);
        response.put("confirmationPayload", outcome.confirmationPayload);
        response.put("data", outcome.data);
        response.put("suggestedPrompts", outcome.suggestedPrompts);
        return response;
    }

    @Transactional
    public Map<String, Object> confirmAction(Map<String, Object> payload, String sessionId) {
        String sid = (sessionId == null || sessionId.isBlank()) ? DEFAULT_SESSION : sessionId;
        boolean approved = Boolean.parseBoolean(String.valueOf(payload.getOrDefault("approved", "true")));
        String actionType = String.valueOf(payload.getOrDefault("actionType", ""));

        AgentOutcome outcome;
        if (!approved) {
            auditService.record("Rahat Uddin Azad", "HITL_CANCELLED", "AGENT_ACTION", actionType,
                    "Cancelled proposed action: " + payload.getOrDefault("title", actionType));
            outcome = new AgentOutcome(
                    "HITL_CANCELLED",
                    "Action cancelled. No changes were written to MySQL.",
                    "Cancelled sensitive action",
                    "overview", false, null, null,
                    List.of("Brief me on open tickets and tasks")
            );
        } else {
            outcome = executeConfirmedAction(actionType, payload);
        }

        ChatMessage agentMsg = new ChatMessage();
        agentMsg.setSessionId(sid);
        agentMsg.setSender("AGENT");
        agentMsg.setMessageText(outcome.reply);
        agentMsg.setDetectedIntent(outcome.intent);
        agentMsg.setActionSummary(outcome.actionSummary);
        try {
            agentMsg.setMetadataJson(objectMapper.writeValueAsString(Map.of(
                    "navigateTab", outcome.navigateTab != null ? outcome.navigateTab : "",
                    "suggestedPrompts", outcome.suggestedPrompts,
                    "requiresConfirmation", false
            )));
        } catch (Exception ignored) {}
        chatRepository.save(agentMsg);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("agentMessage", agentMsg);
        response.put("intent", outcome.intent);
        response.put("actionSummary", outcome.actionSummary);
        response.put("navigateTab", outcome.navigateTab);
        response.put("data", outcome.data);
        return response;
    }

    private AgentOutcome executeConfirmedAction(String actionType, Map<String, Object> payload) {
        return switch (actionType) {
            case "SEND_WARNING_NOTICE" -> {
                String studentRegId = String.valueOf(payload.getOrDefault("studentRegId", ""));
                String studentName = String.valueOf(payload.getOrDefault("studentName", "Student"));
                String courseCode = String.valueOf(payload.getOrDefault("courseCode", "SE 331"));
                String draftNotice = String.valueOf(payload.getOrDefault("draftContent", ""));

                FacultyTask followUp = new FacultyTask();
                followUp.setTitle("Follow up on warning notice for " + studentName + " (" + studentRegId + ")");
                followUp.setDescription(draftNotice);
                followUp.setCourseCode(courseCode);
                followUp.setCategory("ADVISING");
                followUp.setPriority("HIGH");
                followUp.setStatus("TO_DO");
                followUp.setSource("AI_EXTRACTED");
                followUp.setDueDate(LocalDate.now().plusDays(3));
                followUp.setCreatedByAgent(true);
                FacultyTask savedTask = taskRepository.save(followUp);

                auditService.record("Rahat Uddin Azad (HITL Confirmed)", "WARNING_NOTICE_ISSUED", "STUDENT",
                        studentRegId, "Issued warning notice to " + studentName + " (" + studentRegId + ") for " + courseCode);

                yield new AgentOutcome(
                        "WARNING_NOTICE_SENT",
                        "Confirmed & logged official warning notice for **" + studentName + "** (`" + studentRegId + "`) in **" + courseCode + "**, and created follow-up task **#" + savedTask.getId() + "**.",
                        "Confirmed warning notice for " + studentRegId,
                        "tasks", false, null, savedTask,
                        List.of("Show my pending tasks", "Show pending tickets")
                );
            }
            case "TICKET_STATUS_CHANGE" -> {
                String ticketCode = String.valueOf(payload.getOrDefault("ticketCode", ""));
                String targetStatus = String.valueOf(payload.getOrDefault("targetStatus", "APPROVED"));
                String remark = String.valueOf(payload.getOrDefault("note", "Confirmed via Acadex HITL."));
                AcademicTicket ticket = ticketRepository.findByTicketCodeIgnoreCase(ticketCode)
                        .orElseThrow(() -> new NoSuchElementException("Ticket not found: " + ticketCode));
                ticket.setStatus(targetStatus);
                ticket.setFacultyRemark(remark);
                AcademicTicket saved = ticketRepository.save(ticket);
                auditService.record("Rahat Uddin Azad (HITL Confirmed)", "TICKET_" + targetStatus, "ACADEMIC_TICKET",
                        saved.getTicketCode(), "Confirmed status " + targetStatus + " for " + saved.getTicketCode());
                yield new AgentOutcome(
                        "TICKET_" + targetStatus,
                        "Confirmed: Ticket **" + saved.getTicketCode() + "** is now `" + saved.getStatus() + "`.",
                        "Confirmed " + saved.getTicketCode() + " -> " + saved.getStatus(),
                        "tickets", false, null, saved,
                        List.of("Show pending tickets")
                );
            }
            case "MARK_UPDATE" -> {
                Long courseId = Long.parseLong(String.valueOf(payload.get("courseId")));
                Long studentId = Long.parseLong(String.valueOf(payload.get("studentId")));
                String field = String.valueOf(payload.get("field"));
                BigDecimal value = new BigDecimal(String.valueOf(payload.get("value")));

                Course course = courseRepository.findById(courseId).orElseThrow();
                AssessmentPlan plan = planRepository.findByCourseId(courseId).orElse(null);
                Student student = studentRepository.findById(studentId).orElseThrow();
                Mark mark = markRepository.findByCourseIdAndStudentId(courseId, studentId)
                        .orElseGet(() -> {
                            Mark m = new Mark();
                            m.setCourse(course);
                            m.setStudent(student);
                            return m;
                        });
                switch (field) {
                    case "Attendance" -> mark.setAttendance(value);
                    case "Quiz" -> mark.setQuiz(value);
                    case "Assignment" -> mark.setAssignment(value);
                    case "Presentation" -> mark.setPresentation(value);
                    case "Final Exam" -> mark.setFinalExam(value);
                    default -> mark.setMidterm(value);
                }
                GradingUtil.validateAndRecalculate(mark, plan);
                Mark saved = markRepository.save(mark);
                auditService.record("Rahat Uddin Azad (HITL Confirmed)", "MARK_UPDATE", "MARK",
                        course.getCode() + ":" + student.getStudentId(),
                        String.format("Confirmed %s = %s for %s (%s) in %s -> Total %s (%s)",
                                field, value, student.getFullName(), student.getStudentId(),
                                course.getCode(), saved.getTotalMarks(), saved.getLetterGrade()));
                yield new AgentOutcome(
                        "MARK_UPDATED",
                        String.format("Confirmed: Updated **%s** to `%s` for **%s** (`%s`) in **%s**. New total: **%s / 100** (**%s**, GP %s).",
                                field, value, student.getFullName(), student.getStudentId(),
                                course.getCode(), saved.getTotalMarks(), saved.getLetterGrade(), saved.getGradePoint()),
                        "Confirmed mark update for " + student.getStudentId(),
                        "marks", false, null, saved,
                        List.of("Show gradebook for " + course.getCode())
                );
            }
            default -> new AgentOutcome("HITL_UNKNOWN", "Unknown confirmation action.", "No action taken",
                    "overview", false, null, null, List.of("Brief me"));
        };
    }

    private AgentOutcome routeIntent(String prompt, String lower, String courseContext) {
        if (containsAny(lower, "prerequisite", "course registration", "register course", "enroll course", "early warning", "performance chart", "at-risk", "at risk", "login screen", "register user")) {
            return new AgentOutcome(
                    "SCOPE_EXCLUDED",
                    "This workspace strictly excludes FR-01 (Authentication/Login), FR-02 (Course Registration/Prerequisites), and FR-03 (Performance Analytics/Early Warning Charts). I can help with Gradebook Marks, Academic Tickets, Tasks, Routine, Recommendation Letters, Templates, and DIU Policy RAG.",
                    "Out-of-scope request declined",
                    "overview", false, null, null,
                    List.of("Brief me on pending tickets and tasks", "Check my free slots on Tuesday", "What is the DIU makeup exam policy?")
            );
        }

        if (containsAny(lower, "warning notice", "warning letter", "warn student", "attendance warning", "academic warning")) {
            return prepareWarningNoticeHitl(prompt, lower, courseContext);
        }

        Matcher ticketMatcher = Pattern.compile("(TKT-\\d{4}-\\d+)", Pattern.CASE_INSENSITIVE).matcher(prompt);
        if (ticketMatcher.find()) {
            return handleTicketByCode(ticketMatcher.group(1).toUpperCase(Locale.ROOT), prompt, lower);
        }

        if (containsAny(lower, "recommendation", "reference letter", "lor ", "endorse")) {
            return handleRecommendationDraft(prompt, lower);
        }

        if (containsAny(lower, "quiz", "rubric", "midterm paper", "assessment", "template", "marking sheet")
                && containsAny(lower, "create", "generate", "make", "draft", "prepare", "build")) {
            return handleAssessmentCreation(prompt, lower, courseContext);
        }

        if (containsAny(lower, "add task", "create task", "new task", "remind me", "todo:")
                || (containsAny(lower, "task") && containsAny(lower, "add", "create", "remind"))) {
            return handleTaskCreation(prompt, lower, courseContext);
        }
        if (containsAny(lower, "complete task", "finish task", "mark task", "close task")) {
            return handleTaskCompletion(prompt);
        }

        if (containsAny(lower, "mark", "marks", "gradebook", "midterm", "final", "quiz", "presentation", "attendance", "assignment")
                && containsAny(lower, "set ", "update ", "change ", "give ", "record ", "enter ")) {
            return prepareMarkUpdateHitl(prompt, lower, courseContext);
        }
        if (containsAny(lower, "marks", "gradebook", "grades for", "scores for") && !containsAny(lower, "policy", "scale", "distribution")) {
            return handleMarksLookup(prompt, courseContext);
        }

        if (containsAny(lower, "free slot", "free time", "available slot", "when am i free", "open slot")) {
            return handleFreeSlots(lower);
        }
        if (containsAny(lower, "schedule ", "add slot", "book slot", "office hours")
                && containsAny(lower, "sunday", "monday", "tuesday", "wednesday", "thursday", "saturday", "to ")) {
            return handleAddScheduleSlot(prompt, lower, courseContext);
        }
        if (containsAny(lower, "schedule", "timetable", "classes", "office hour", "routine")) {
            return handleScheduleLookup(lower);
        }

        if (containsAny(lower, "policy", "rule", "regulation", "makeup", "recheck", "obe", "co-po", "grading scale", "gpa scale", "guideline", "parking", "hostel", "tuition", "fee")) {
            return handlePolicyQuery(prompt);
        }

        if (containsAny(lower, "ticket", "tickets", "inbox", "requests")) {
            return handleListTickets(lower);
        }

        if (containsAny(lower, "task", "tasks", "deadline", "deadlines", "to-do", "todo")) {
            return handleListTasks(lower);
        }

        return handleWorkspaceBriefing(courseContext);
    }

    private AgentOutcome prepareWarningNoticeHitl(String prompt, String lower, String courseContext) {
        Student student = findStudentInPrompt(prompt);
        if (student == null) {
            student = studentRepository.findAll().stream().findFirst().orElse(null);
        }
        if (student == null) {
            return new AgentOutcome("STUDENT_NOT_FOUND", "No student found to prepare a warning notice.",
                    "Student lookup failed", "overview", false, null, null, List.of("Show gradebook for SE 331"));
        }
        String courseCode = extractCourseCode(prompt);
        if (courseCode == null) courseCode = courseContext != null ? courseContext : "SE 331";
        String reason = lower.contains("attendance") ? "low attendance below DIU threshold"
                : lower.contains("assignment") ? "missing assignment submissions"
                : "coursework compliance & attendance follow-up";

        String draftNotice = String.format(
                "OFFICIAL ACADEMIC NOTICE — DEPT. OF SOFTWARE ENGINEERING, DIU\n"
                + "To: %s (ID: %s, %s, Section %s)\n"
                + "Course: %s | Faculty: Rahat Uddin Azad\n\n"
                + "This is an advisory notice regarding %s in %s. Please meet me during scheduled office hours (AB4-Faculty-308) within 3 working days so we can review your progress.\n\n"
                + "Regards,\nRahat Uddin Azad",
                student.getFullName(), student.getStudentId(), student.getBatch(), student.getSection(), courseCode, reason, courseCode);

        Map<String, Object> hitl = new LinkedHashMap<>();
        hitl.put("actionType", "SEND_WARNING_NOTICE");
        hitl.put("title", "Confirm Student Warning Notice");
        hitl.put("summary", "Issue warning notice to " + student.getFullName() + " (" + student.getStudentId() + ") for " + courseCode);
        hitl.put("studentRegId", student.getStudentId());
        hitl.put("studentName", student.getFullName());
        hitl.put("courseCode", courseCode);
        hitl.put("draftContent", draftNotice);

        return new AgentOutcome(
                "HITL_CONFIRMATION_REQUIRED",
                "I prepared a draft warning notice for **" + student.getFullName() + "** (`" + student.getStudentId() + "`). Review and confirm before executing.",
                "Awaiting confirmation to issue warning notice",
                "tasks", true, hitl, null, List.of()
        );
    }

    private AgentOutcome handleTicketByCode(String code, String prompt, String lower) {
        Optional<AcademicTicket> opt = ticketRepository.findByTicketCodeIgnoreCase(code);
        if (opt.isEmpty()) {
            return new AgentOutcome("TICKET_NOT_FOUND",
                    "I could not find ticket `" + code + "` in the database.",
                    "Ticket lookup failed for " + code, "tickets", false, null, null,
                    List.of("List pending tickets", "Brief me on pending work"));
        }
        AcademicTicket ticket = opt.get();
        if (containsAny(lower, "approve", "resolve", "accept", "reject", "decline")) {
            String targetStatus = containsAny(lower, "reject", "decline") ? "REJECTED" : "APPROVED";
            String remark = targetStatus.equals("APPROVED")
                    ? "Approved via Acadex AI Agent by Rahat Uddin Azad."
                    : "Rejected via Acadex AI Agent after policy verification.";
            if (lower.contains("note:") || lower.contains("remark:") || lower.contains("reason:")) {
                int idx = Math.max(lower.indexOf("note:"), Math.max(lower.indexOf("remark:"), lower.indexOf("reason:")));
                remark = prompt.substring(prompt.indexOf(':', idx) + 1).trim();
            }
            Map<String, Object> hitl = new LinkedHashMap<>();
            hitl.put("actionType", "TICKET_STATUS_CHANGE");
            hitl.put("title", "Confirm Ticket " + targetStatus);
            hitl.put("summary", "Change " + ticket.getTicketCode() + " (" + ticket.getStudentName() + ") to " + targetStatus);
            hitl.put("ticketCode", ticket.getTicketCode());
            hitl.put("targetStatus", targetStatus);
            hitl.put("note", remark);
            hitl.put("draftContent", "Ticket: " + ticket.getTicketCode() + " — " + ticket.getSubject() + "\nNew Status: " + targetStatus + "\nFaculty Remark: " + remark);

            return new AgentOutcome(
                    "HITL_CONFIRMATION_REQUIRED",
                    "Please confirm changing **" + ticket.getTicketCode() + "** (*" + ticket.getSubject() + "*) to `" + targetStatus + "`.",
                    "Awaiting confirmation for " + ticket.getTicketCode(),
                    "tickets", true, hitl, ticket, List.of()
            );
        }
        if (containsAny(lower, "draft", "reply", "suggest")) {
            String draft = generateTicketReply(ticket);
            ticket.setAiSuggestedReply(draft);
            ticketRepository.save(ticket);
            auditService.record("Acadex AI Agent", "TICKET_DRAFT_REPLY", "ACADEMIC_TICKET", ticket.getTicketCode(),
                    "Generated AI reply draft for " + ticket.getTicketCode());
            return new AgentOutcome("TICKET_DRAFT_REPLY",
                    "Updated AI reply draft for **" + ticket.getTicketCode() + "**:\n\n\"" + draft + "\"",
                    "Drafted reply for " + ticket.getTicketCode(), "tickets", false, null, ticket,
                    List.of("Approve " + ticket.getTicketCode(), "List pending tickets"));
        }

        return new AgentOutcome("TICKET_DETAILS",
                "**" + ticket.getTicketCode() + "** — " + ticket.getSubject() + "\nStudent: " + ticket.getStudentName()
                        + " (" + ticket.getStudentRegId() + ") | Course: " + ticket.getCourseCode()
                        + " | Priority: " + ticket.getPriority() + " | Status: " + ticket.getStatus(),
                "Fetched ticket " + ticket.getTicketCode(), "tickets", false, null, ticket,
                List.of("Approve " + ticket.getTicketCode(), "Draft reply for " + ticket.getTicketCode()));
    }

    private AgentOutcome handleTaskCreation(String prompt, String lower, String courseContext) {
        String title = prompt
                .replaceAll("(?i)^(please\\s+)?(add|create|new)\\s+(a\\s+)?task\\s*[:\\-]?\\s*", "")
                .replaceAll("(?i)^remind\\s+me\\s+to\\s+", "")
                .trim();
        if (title.isBlank()) title = "Follow up on faculty action item";

        String priority = "MEDIUM";
        if (lower.contains("urgent")) priority = "URGENT";
        else if (lower.contains("high")) priority = "HIGH";
        else if (lower.contains("low")) priority = "LOW";

        String courseCode = extractCourseCode(prompt);
        if (courseCode == null) courseCode = courseContext;
        LocalDate dueDate = extractDueDate(lower);

        String cleanedTitle = title
                .replaceAll("(?i)\\s+(with\\s+)?priority\\s+(urgent|high|medium|low)", "")
                .replaceAll("(?i)\\s+(due|by)\\s+(\\d{4}-\\d{2}-\\d{2}|today|tomorrow|friday|sunday|monday|tuesday|wednesday|thursday)", "")
                .trim();
        if (!cleanedTitle.isBlank()) title = Character.toUpperCase(cleanedTitle.charAt(0)) + cleanedTitle.substring(1);

        FacultyTask task = new FacultyTask();
        task.setTitle(title);
        task.setDescription("Created via Acadex AI Command: \"" + prompt + "\"");
        task.setCourseCode(courseCode);
        task.setCategory(guessTaskCategory(lower));
        task.setPriority(priority);
        task.setStatus("TO_DO");
        task.setSource("AI_EXTRACTED");
        task.setDueDate(dueDate);
        task.setCreatedByAgent(true);
        FacultyTask saved = taskRepository.save(task);

        auditService.record("Acadex AI Agent", "TASK_CREATE", "FACULTY_TASK", String.valueOf(saved.getId()),
                "Created task #" + saved.getId() + ": " + saved.getTitle());

        return new AgentOutcome("TASK_CREATED",
                "Created task **#" + saved.getId() + "**: *" + saved.getTitle() + "* (Priority: `" + saved.getPriority() + "`"
                        + (saved.getDueDate() != null ? ", Due: `" + saved.getDueDate() + "`" : "")
                        + (saved.getCourseCode() != null ? ", Course: `" + saved.getCourseCode() + "`" : "") + ").",
                "Created task #" + saved.getId(), "tasks", false, null, saved,
                List.of("Show my pending tasks", "Brief me on pending tickets"));
    }

    private AgentOutcome handleTaskCompletion(String prompt) {
        Matcher m = Pattern.compile("\\b(\\d+)\\b").matcher(prompt);
        if (m.find()) {
            Long id = Long.parseLong(m.group(1));
            Optional<FacultyTask> opt = taskRepository.findById(id);
            if (opt.isPresent()) {
                FacultyTask task = opt.get();
                task.setStatus("DONE");
                taskRepository.save(task);
                auditService.record("Acadex AI Agent", "TASK_COMPLETE", "FACULTY_TASK", String.valueOf(id),
                        "Moved task #" + id + " to DONE: " + task.getTitle());
                return new AgentOutcome("TASK_COMPLETED",
                        "Moved task **#" + id + "** (*" + task.getTitle() + "*) to `DONE`.",
                        "Completed task #" + id, "tasks", false, null, task,
                        List.of("Show remaining tasks"));
            }
        }
        return new AgentOutcome("TASK_NOT_FOUND",
                "Please specify a valid numeric task ID (for example: `Complete task 3`).",
                "Task completion needs numeric ID", "tasks", false, null, null,
                List.of("Show my pending tasks"));
    }

    private AgentOutcome prepareMarkUpdateHitl(String prompt, String lower, String courseContext) {
        String courseCode = extractCourseCode(prompt);
        if (courseCode == null) courseCode = courseContext;
        Course course = courseCode != null
                ? courseRepository.findByCodeIgnoreCase(courseCode).orElse(null)
                : courseRepository.findAll().stream().findFirst().orElse(null);
        if (course == null) {
            return new AgentOutcome("COURSE_NOT_FOUND", "No matching course found for mark update.",
                    "Course not found", "marks", false, null, null, List.of("Show gradebook for SE 331"));
        }

        Student student = findStudentInPrompt(prompt);
        if (student == null) {
            return new AgentOutcome("STUDENT_NOT_FOUND",
                    "Please include a student ID (e.g. `241-35-459`) or student name to update marks.",
                    "Student not identified", "marks", false, null, null,
                    List.of("Set midterm 22 for 241-35-103 in SE 332", "Show gradebook for SE 331"));
        }

        Matcher numMatcher = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(
                prompt.replaceAll("\\d{3}-\\d{2}-\\d{3}", "").replaceAll("(?i)(?:SE|SWE)\\s*\\d{3}", "")
        );
        if (!numMatcher.find()) {
            return new AgentOutcome("MARK_VALUE_MISSING",
                    "Please specify the numeric mark value (e.g. `Set midterm 22 for 241-35-103 in SE 332`).",
                    "Mark value missing", "marks", false, null, null, List.of("Show gradebook for " + course.getCode()));
        }
        BigDecimal value = new BigDecimal(numMatcher.group(1));

        String fieldUpdated;
        if (lower.contains("attendance")) fieldUpdated = "Attendance";
        else if (lower.contains("quiz")) fieldUpdated = "Quiz";
        else if (lower.contains("assignment")) fieldUpdated = "Assignment";
        else if (lower.contains("presentation")) fieldUpdated = "Presentation";
        else if (lower.contains("final")) fieldUpdated = "Final Exam";
        else fieldUpdated = "Midterm";

        Map<String, Object> hitl = new LinkedHashMap<>();
        hitl.put("actionType", "MARK_UPDATE");
        hitl.put("title", "Confirm Gradebook Mark Revision");
        hitl.put("summary", String.format("Update %s to %s for %s (%s) in %s", fieldUpdated, value, student.getFullName(), student.getStudentId(), course.getCode()));
        hitl.put("courseId", course.getId());
        hitl.put("studentId", student.getId());
        hitl.put("field", fieldUpdated);
        hitl.put("value", value);
        hitl.put("draftContent", String.format("Course: %s (%s)\nStudent: %s (%s)\nComponent: %s -> %s\nValidates against course assessment plan & recalculates DIU Grade.",
                course.getCode(), course.getSection(), student.getFullName(), student.getStudentId(), fieldUpdated, value));

        return new AgentOutcome(
                "HITL_CONFIRMATION_REQUIRED",
                String.format("Please confirm updating **%s** to `%s` for **%s** (`%s`) in **%s**.",
                        fieldUpdated, value, student.getFullName(), student.getStudentId(), course.getCode()),
                "Awaiting confirmation for mark update",
                "marks", true, hitl, null, List.of()
        );
    }

    private AgentOutcome handleMarksLookup(String prompt, String courseContext) {
        String courseCode = extractCourseCode(prompt);
        if (courseCode == null) courseCode = courseContext;
        if (courseCode != null) {
            Course course = courseRepository.findByCodeIgnoreCase(courseCode).orElse(null);
            if (course != null) {
                List<Mark> marks = markRepository.findByCourseIdOrderByStudentStudentIdAsc(course.getId());
                StringBuilder sb = new StringBuilder("Gradebook for **" + course.getCode() + " (" + course.getSection() + ")**:\n");
                for (Mark m : marks) {
                    sb.append(String.format("- `%s` **%s**: Total **%s** (%s, GP %s)\n",
                            m.getStudent().getStudentId(), m.getStudent().getFullName(),
                            m.getTotalMarks(), m.getLetterGrade(), m.getGradePoint()));
                }
                return new AgentOutcome("MARKS_LIST", sb.toString(),
                        "Loaded gradebook for " + course.getCode(), "marks", false, null, marks,
                        List.of("Set midterm 22 for 241-35-103 in " + course.getCode()));
            }
        }
        Student student = findStudentInPrompt(prompt);
        if (student != null) {
            List<Mark> marks = markRepository.findByStudentId(student.getId());
            StringBuilder sb = new StringBuilder("Recorded marks for **" + student.getFullName() + "** (`" + student.getStudentId() + "`):\n");
            for (Mark m : marks) {
                sb.append(String.format("- **%s**: Quiz %s | Asgn %s | Mid %s | Final %s | Pres %s | Att %s => **%s (%s)**\n",
                        m.getCourse().getCode(), m.getQuiz(), m.getAssignment(), m.getMidterm(),
                        m.getFinalExam(), m.getPresentation(), m.getAttendance(), m.getTotalMarks(), m.getLetterGrade()));
            }
            return new AgentOutcome("STUDENT_MARKS", sb.toString(),
                    "Fetched marks for " + student.getStudentId(), "marks", false, null, marks,
                    List.of("Draft a recommendation letter for " + student.getFullName()));
        }
        return new AgentOutcome("MARKS_HINT",
                "Open the **Marks & Gradebook** tab to edit 6-category marks, upload `.xlsx`/`.xls`/`.csv`, parse OCR text, or export Excel/PDF grade sheets.",
                "Gradebook ready", "marks", false, null, courseRepository.findAll(),
                List.of("Show gradebook for SE 331", "Show gradebook for SE 332"));
    }

    private AgentOutcome handleFreeSlots(String lower) {
        String day = extractDayOfWeek(lower);
        List<ScheduleSlot> booked = scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(day);
        List<String> windows = List.of("08:30-10:00", "10:00-11:30", "11:30-13:00", "13:00-14:30", "14:30-16:00", "16:00-17:30");
        List<String> free = new ArrayList<>();
        for (String w : windows) {
            String[] parts = w.split("-");
            boolean overlaps = booked.stream().anyMatch(s -> timesOverlap(parts[0], parts[1], s.getStartTime(), s.getEndTime()));
            if (!overlaps) free.add(w);
        }
        String reply = free.isEmpty()
                ? "You have no standard 90-minute free windows on **" + day + "**."
                : "Available free slots on **" + day + "**: `" + String.join("`, `", free) + "`.";
        return new AgentOutcome("FREE_SLOTS", reply,
                "Checked free slots on " + day, "schedule", false, null, Map.of("day", day, "freeSlots", free, "booked", booked),
                List.of("Schedule office hours on " + day + " 16:00 to 17:30 in AB4-Faculty-308", "Show weekly routine"));
    }

    private AgentOutcome handleAddScheduleSlot(String prompt, String lower, String courseContext) {
        String day = extractDayOfWeek(lower);
        Matcher timeMatcher = Pattern.compile("(\\d{1,2}:\\d{2})\\s*(?:to|\\-)\\s*(\\d{1,2}:\\d{2})").matcher(prompt);
        if (!timeMatcher.find()) {
            return new AgentOutcome("SCHEDULE_TIME_MISSING",
                    "Please specify start and end time (e.g. `Schedule office hours on Thursday 14:30 to 16:00 in AB4-Faculty-308`).",
                    "Missing time range", "schedule", false, null, null,
                    List.of("Check my free slots on Thursday"));
        }
        String start = normalizeTime(timeMatcher.group(1));
        String end = normalizeTime(timeMatcher.group(2));

        List<ScheduleSlot> existing = scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(day);
        boolean conflict = existing.stream().anyMatch(s -> timesOverlap(start, end, s.getStartTime(), s.getEndTime()));
        if (conflict) {
            return new AgentOutcome("SCHEDULE_CONFLICT",
                    "Conflict detected on **" + day + "** between `" + start + "` and `" + end + "`. Check free slots first.",
                    "Schedule conflict on " + day, "schedule", false, null, existing,
                    List.of("Check my free slots on " + day));
        }

        String room = "AB4-Faculty-308";
        Matcher roomMatcher = Pattern.compile("(?i)(?:in|at|room)\\s+([A-Z0-9\\-]+)").matcher(prompt);
        if (roomMatcher.find()) room = roomMatcher.group(1).toUpperCase(Locale.ROOT);

        String courseCode = extractCourseCode(prompt);
        if (courseCode == null && !lower.contains("office")) courseCode = courseContext;
        String slotType = lower.contains("lab") ? "LAB"
                : lower.contains("meeting") ? "MEETING"
                : lower.contains("office") ? "OFFICE_HOURS"
                : "LECTURE";

        ScheduleSlot slot = new ScheduleSlot();
        slot.setDayOfWeek(day);
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setCourseCode(courseCode);
        slot.setTitle(courseCode != null ? courseCode + " Session" : (slotType.equals("OFFICE_HOURS") ? "Faculty Office Hours" : "Scheduled Faculty Session"));
        slot.setSlotType(slotType);
        slot.setRoom(room);
        slot.setSection("B2");
        slot.setNotes("Added via Acadex AI Agent");
        ScheduleSlot saved = scheduleRepository.save(slot);

        auditService.record("Acadex AI Agent", "SCHEDULE_ADD", "SCHEDULE_SLOT", String.valueOf(saved.getId()),
                "Scheduled " + saved.getTitle() + " on " + day + " " + start + "-" + end + " at " + room);

        return new AgentOutcome("SCHEDULE_ADDED",
                "Booked **" + saved.getTitle() + "** on **" + day + "** from `" + start + "` to `" + end + "` in `" + room + "`.",
                "Added schedule slot on " + day, "schedule", false, null, saved,
                List.of("Show schedule for " + day));
    }

    private AgentOutcome handleScheduleLookup(String lower) {
        String day = extractDayOfWeekIfExplicit(lower);
        if (day != null) {
            List<ScheduleSlot> slots = scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(day);
            if (slots.isEmpty()) {
                return new AgentOutcome("SCHEDULE_DAY", "No slots scheduled on **" + day + "**.",
                        "Checked " + day + " schedule", "schedule", false, null, slots,
                        List.of("Show weekly routine"));
            }
            StringBuilder sb = new StringBuilder("Schedule for **" + day + "**:\n");
            for (ScheduleSlot s : slots) {
                sb.append(String.format("- `%s-%s` **%s** (%s) — Room `%s`\n",
                        s.getStartTime(), s.getEndTime(), s.getTitle(), s.getSlotType(), s.getRoom()));
            }
            return new AgentOutcome("SCHEDULE_DAY", sb.toString(),
                    "Loaded " + day + " schedule", "schedule", false, null, slots,
                    List.of("Check free slots on " + day));
        }
        List<ScheduleSlot> all = scheduleRepository.findAllByOrderByDayOfWeekAscStartTimeAsc();
        return new AgentOutcome("SCHEDULE_WEEK",
                "You currently have **" + all.size() + "** scheduled weekly blocks for Batch 42 Section B2 (`SE 331`, `SE 332`, meetings & counselling).",
                "Loaded weekly schedule", "schedule", false, null, all,
                List.of("Check my free slots on Tuesday", "What is my schedule on Sunday?"));
    }

    private AgentOutcome handleRecommendationDraft(String prompt, String lower) {
        Student student = findStudentInPrompt(prompt);
        if (student == null) {
            return new AgentOutcome("STUDENT_NOT_FOUND",
                    "Tell me which student to recommend (e.g. `Draft a recommendation letter for Nusrat Jahan Mim for MSc at ETH Zurich`).",
                    "Student not identified", "recommendations", false, null, null,
                    List.of("Draft a recommendation letter for Nusrat Jahan Mim for MSc at ETH Zurich"));
        }

        String institution = "Graduate Admissions Committee";
        Matcher atMatcher = Pattern.compile("(?i)(?:at|to|for)\\s+([A-Z][A-Za-z0-9\\s&.,()\\-]{2,60})$").matcher(prompt);
        if (atMatcher.find()) institution = atMatcher.group(1).trim();

        String program = lower.contains("internship") ? "Software Engineering Internship"
                : lower.contains("scholarship") ? "Graduate Merit Scholarship"
                : "M.Sc. in Software Engineering / Computer Science";
        String purpose = lower.contains("internship") ? "INTERNSHIP"
                : lower.contains("scholarship") ? "SCHOLARSHIP"
                : lower.contains("job") ? "JOB_APPLICATION"
                : "GRADUATE_STUDY";

        List<Mark> studentMarks = markRepository.findByStudentId(student.getId());
        String perfHighlight = studentMarks.isEmpty()
                ? "demonstrated consistent software engineering rigor in DIU SWE coursework"
                : studentMarks.stream()
                        .map(m -> String.format("%s (%s): %s/100, %s (GP %s)",
                                m.getCourse().getCode(), m.getCourse().getTitle(),
                                m.getTotalMarks(), m.getLetterGrade(), m.getGradePoint()))
                        .reduce((a, b) -> a + "; " + b)
                        .orElse("");

        String refNumber = String.format("REC-DIU-2026-%03d", recommendationRepository.count() + 42);
        String body = String.format(
                "To the Selection Committee,\n%s\n\n"
                + "I am pleased to recommend %s (Student ID: %s, %s, Section %s) from the Department of Software Engineering at Daffodil International University (DIU) for %s at %s.\n\n"
                + "In my courses, %s achieved: %s.\n\n"
                + "I strongly endorse %s's application without reservation.\n\n"
                + "Sincerely,\nRahat Uddin Azad\nFaculty Member, Department of Software Engineering\nDaffodil International University (DIU)\nVerification Code: %s",
                institution, student.getFullName(), student.getStudentId(), student.getBatch(), student.getSection(),
                program, institution, student.getFullName(), perfHighlight, student.getFullName(), refNumber);

        RecommendationLetter letter = new RecommendationLetter();
        letter.setRefNumber(refNumber);
        letter.setStudent(student);
        letter.setStudentName(student.getFullName());
        letter.setStudentRegId(student.getStudentId());
        letter.setRecipientInstitution(institution);
        letter.setProgramName(program);
        letter.setPurpose(purpose);
        letter.setAchievements(perfHighlight);
        letter.setFacultyRemarks("Drafted with live MySQL marks via Acadex AI Agent.");
        letter.setLetterBody(body);
        letter.setStatus("DRAFT");
        letter.setIssuedBy("Rahat Uddin Azad");
        RecommendationLetter saved = recommendationRepository.save(letter);

        auditService.record("Acadex AI Agent", "LETTER_DRAFT", "RECOMMENDATION_LETTER", saved.getRefNumber(),
                "Drafted recommendation letter " + saved.getRefNumber() + " for " + student.getFullName());

        return new AgentOutcome("RECOMMENDATION_DRAFTED",
                "Drafted official DIU recommendation letter **" + saved.getRefNumber() + "** for **" + student.getFullName()
                        + "** (`" + student.getStudentId() + "`) using live MySQL marks.",
                "Drafted letter " + saved.getRefNumber(), "recommendations", false, null, saved,
                List.of("Show pending tickets", "Brief me on pending tasks"));
    }

    private AgentOutcome handleAssessmentCreation(String prompt, String lower, String courseContext) {
        String courseCode = extractCourseCode(prompt);
        if (courseCode == null) courseCode = courseContext != null ? courseContext : "SE 331";
        String type = lower.contains("rubric") ? "RUBRIC"
                : lower.contains("midterm") ? "MIDTERM"
                : lower.contains("final") ? "FINAL_EXAM"
                : "QUIZ";
        int totalMarks = type.equals("MIDTERM") ? 25 : (type.equals("FINAL_EXAM") ? 40 : 15);
        int duration = type.equals("MIDTERM") ? 90 : (type.equals("FINAL_EXAM") ? 120 : 25);

        String code = "ASM-" + courseCode.replace(" ", "") + "-" + (assessmentRepository.count() + 10);
        String questionsJson = "[{\"qNo\":1,\"marks\":" + (totalMarks / 3) + ",\"co\":\"CO2\",\"question\":\"Analyze core engineering trade-offs for " + courseCode + ".\"},"
                + "{\"qNo\":2,\"marks\":" + (totalMarks / 3) + ",\"co\":\"CO3\",\"question\":\"Design a compliant architecture/security solution for " + courseCode + ".\"},"
                + "{\"qNo\":3,\"marks\":" + (totalMarks - 2 * (totalMarks / 3)) + ",\"co\":\"CO4\",\"question\":\"Evaluate risks and verification strategies.\"}]";

        AssessmentTemplate tpl = new AssessmentTemplate();
        tpl.setTemplateCode(code);
        tpl.setTitle(courseCode + " " + type.replace("_", " ") + " (AI Generated)");
        tpl.setCourseCode(courseCode);
        tpl.setAssessmentType(type);
        tpl.setTotalMarks(totalMarks);
        tpl.setDurationMinutes(duration);
        tpl.setObeMapping("CO2-CO4 -> PO2, PO3 | Bloom C4-C5");
        tpl.setInstructions("Generated from prompt: " + prompt);
        tpl.setQuestionsJson(questionsJson);
        AssessmentTemplate saved = assessmentRepository.save(tpl);

        auditService.record("Acadex AI Agent", "TEMPLATE_CREATE", "ASSESSMENT_TEMPLATE", saved.getTemplateCode(),
                "Generated " + type + " template " + saved.getTemplateCode() + " for " + courseCode);

        return new AgentOutcome("ASSESSMENT_CREATED",
                "Created **" + saved.getTitle() + "** (`" + saved.getTemplateCode() + "`, " + totalMarks + " marks, "
                        + duration + " mins). Export as `.xlsx` or `.pdf` in **Assessments & Templates**.",
                "Created template " + saved.getTemplateCode(), "assessments", false, null, saved,
                List.of("Show my pending tasks", "Brief me on pending tickets"));
    }

    private AgentOutcome handlePolicyQuery(String prompt) {
        Map<String, Object> rag = queryPolicyRag(prompt);
        if (!Boolean.TRUE.equals(rag.get("found"))) {
            return new AgentOutcome("POLICY_NOT_FOUND",
                    "Not found in uploaded university policy documents.",
                    "No matching policy clause found", "policies", false, null, List.of(),
                    List.of("What is the DIU makeup exam policy?", "Explain the DIU grading scale"));
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> top = (List<Map<String, Object>>) rag.get("citations");
        StringBuilder sb = new StringBuilder("**Policy RAG Citations:**\n");
        for (Map<String, Object> c : top) {
            sb.append(String.format("- **[%s • %s — %s]** (%s): %s\n",
                    c.get("docCode"), c.get("section"), c.get("title"), c.get("effectiveTerm"), c.get("excerpt")));
        }
        return new AgentOutcome("POLICY_ANSWER", sb.toString(),
                "Cited " + top.size() + " policy section(s)", "policies", false, null, top,
                List.of("List pending tickets", "What is the script recheck procedure?"));
    }

    public Map<String, Object> queryPolicyRag(String question) {
        List<String> keywords = Arrays.stream(question.toLowerCase(Locale.ROOT).split("[^a-z0-9\\-]+"))
                .filter(w -> w.length() >= 2 && !POLICY_STOP_WORDS.contains(w))
                .distinct()
                .toList();

        int minRequiredHits = keywords.isEmpty() ? 1 : Math.max(1, (int) Math.ceil(keywords.size() * 0.6));
        List<Map<String, Object>> citations = new ArrayList<>();

        for (PolicyDocument doc : policyRepository.findAllByOrderByDocCodeAsc()) {
            String[] sections = doc.getContent().split("\\r?\\n");
            for (String sec : sections) {
                String haystack = (doc.getTitle() + " " + doc.getSummary() + " " + sec).toLowerCase(Locale.ROOT);
                long hits = keywords.stream().filter(haystack::contains).count();
                if (hits >= minRequiredHits) {
                    Matcher secMatcher = Pattern.compile("(Section\\s+\\d+(?:\\.\\d+)?(?:\\s*\\([^)]+\\))?)").matcher(sec);
                    String sectionLabel = secMatcher.find() ? secMatcher.group(1) : "General Clause";
                    Map<String, Object> cite = new LinkedHashMap<>();
                    cite.put("docCode", doc.getDocCode());
                    cite.put("title", doc.getTitle());
                    cite.put("section", sectionLabel);
                    cite.put("effectiveTerm", doc.getEffectiveTerm());
                    cite.put("excerpt", sec.trim());
                    cite.put("score", hits);
                    citations.add(cite);
                }
            }
        }

        citations.sort((a, b) -> Long.compare((Long) b.get("score"), (Long) a.get("score")));
        List<Map<String, Object>> top = citations.stream().limit(3).toList();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("question", question);
        if (top.isEmpty()) {
            response.put("found", false);
            response.put("answer", "Not found in uploaded university policy documents.");
            response.put("citations", List.of());
        } else {
            StringBuilder answer = new StringBuilder();
            for (Map<String, Object> c : top) {
                answer.append(String.format("[%s • %s — %s]: %s\n\n",
                        c.get("docCode"), c.get("section"), c.get("title"), c.get("excerpt")));
            }
            response.put("found", true);
            response.put("answer", answer.toString().trim());
            response.put("citations", top);
        }
        return response;
    }

    private AgentOutcome handleListTickets(String lower) {
        List<AcademicTicket> tickets = lower.contains("pending") || lower.contains("open")
                ? ticketRepository.findByStatusOrderByCreatedAtDesc("PENDING")
                : lower.contains("urgent")
                ? ticketRepository.findByPriorityOrderByCreatedAtDesc("URGENT")
                : ticketRepository.findAllByOrderByCreatedAtDesc();

        if (tickets.isEmpty()) {
            return new AgentOutcome("TICKETS_LIST", "No matching academic tickets found.",
                    "Listed tickets (0)", "tickets", false, null, tickets, List.of("Brief me on workspace status"));
        }
        StringBuilder sb = new StringBuilder("Found **" + tickets.size() + "** academic ticket(s):\n");
        for (AcademicTicket t : tickets) {
            sb.append(String.format("- `%s` [%s/%s] **%s** — %s (%s)\n",
                    t.getTicketCode(), t.getStatus(), t.getPriority(), t.getSubject(), t.getStudentName(), t.getCourseCode()));
        }
        String firstCode = tickets.get(0).getTicketCode();
        return new AgentOutcome("TICKETS_LIST", sb.toString(),
                "Listed " + tickets.size() + " ticket(s)", "tickets", false, null, tickets,
                List.of("Approve " + firstCode, "Draft reply for " + firstCode));
    }

    private AgentOutcome handleListTasks(String lower) {
        List<FacultyTask> tasks = lower.contains("done")
                ? taskRepository.findByStatusOrderByDueDateAscIdDesc("DONE")
                : taskRepository.findAllByOrderByDueDateAscIdDesc().stream()
                        .filter(t -> !"DONE".equalsIgnoreCase(t.getStatus())).toList();

        StringBuilder sb = new StringBuilder("Active Faculty Tasks (**" + tasks.size() + "**):\n");
        for (FacultyTask t : tasks) {
            sb.append(String.format("- **#%d** [%s | %s] %s%s\n",
                    t.getId(), t.getStatus(), t.getPriority(), t.getTitle(),
                    t.getDueDate() != null ? " (Due " + t.getDueDate() + ")" : ""));
        }
        return new AgentOutcome("TASKS_LIST", sb.toString(),
                "Listed " + tasks.size() + " task(s)", "tasks", false, null, tasks,
                List.of("Add task: Moderate SE 332 final script due 2026-12-18 priority high"));
    }

    private AgentOutcome handleWorkspaceBriefing(String courseContext) {
        long openTickets = ticketRepository.countByStatusIn(List.of("PENDING", "IN_REVIEW", "AWAITING_STUDENT"));
        long pendingTasks = taskRepository.countByStatusNot("DONE");
        long courses = courseRepository.count();
        long letters = recommendationRepository.count();

        String reply = String.format(
                "**Faculty Operations Briefing — Rahat Uddin Azad · Faculty (DIU SWE, Batch 42, Section B2)**\n"
                + "- **Active Courses:** %d (`SE 331`, `SE 332` | Context: `%s`)\n"
                + "- **Active Tickets:** %d awaiting review/decision\n"
                + "- **Pending Kanban Tasks:** %d open deadlines\n"
                + "- **Recommendation Letters:** %d in workspace\n\n"
                + "Sensitive actions (warning notices, ticket decisions, mark revisions) require Human-in-the-Loop confirmation before writing to MySQL.",
                courses, courseContext != null ? courseContext : "SE 331", openTickets, pendingTasks, letters);

        return new AgentOutcome("WORKSPACE_BRIEFING", reply,
                "Generated live workspace briefing", "overview", false, null,
                Map.of("openTickets", openTickets, "pendingTasks", pendingTasks, "courses", courses, "letters", letters),
                List.of("Show pending tickets", "Draft warning notice for 241-35-103 in SE 332", "Check my free slots on Tuesday", "What is the DIU makeup exam policy?"));
    }

    private String generateTicketReply(AcademicTicket t) {
        return switch (t.getCategory()) {
            case "MAKEUP_QUIZ", "MISSED_MIDTERM" -> String.format("Dear %s, per DIU Policy DIU-POL-02 (Section 4.2), your %s application (%s) for %s is under review. Please attend office hours at AB4-Faculty-308 with original supporting documents.", t.getStudentName(), t.getCategory().replace("_", " ").toLowerCase(), t.getTicketCode(), t.getCourseCode());
            case "ASSIGNMENT_EXTENSION" -> String.format("Dear %s, I have reviewed your %s extension request (%s) for %s. Submit your updated artifact before the revised grace window.", t.getStudentName(), t.getCourseCode(), t.getTicketCode(), t.getCourseCode());
            case "COUNSELLING", "RESCHEDULE" -> String.format("Dear %s, your counselling/reschedule request (%s) for %s is queued. Check your confirmed slot in AB4-Faculty-308.", t.getStudentName(), t.getTicketCode(), t.getCourseCode());
            default -> String.format("Dear %s, your ticket %s regarding %s has been updated by Rahat Uddin Azad.", t.getStudentName(), t.getTicketCode(), t.getCourseCode() != null ? t.getCourseCode() : "your coursework");
        };
    }

    private Student findStudentInPrompt(String prompt) {
        Matcher idMatcher = Pattern.compile("(\\d{3}-\\d{2}-\\d{3})").matcher(prompt);
        if (idMatcher.find()) {
            Optional<Student> byId = studentRepository.findByStudentIdIgnoreCase(idMatcher.group(1));
            if (byId.isPresent()) return byId.get();
        }
        String lower = prompt.toLowerCase(Locale.ROOT);
        for (Student s : studentRepository.findAll()) {
            String full = s.getFullName().toLowerCase(Locale.ROOT);
            if (lower.contains(full)) return s;
            for (String part : full.split("\\s+")) {
                if (part.length() >= 4 && lower.contains(part)) return s;
            }
        }
        return null;
    }

    private String extractCourseCode(String prompt) {
        Matcher m = Pattern.compile("(?i)\\b((?:SE|SWE)\\s*-?\\s*\\d{3})\\b").matcher(prompt);
        if (m.find()) {
            String raw = m.group(1).toUpperCase(Locale.ROOT).replace("-", " ").replaceAll("\\s+", " ").trim();
            if (!raw.contains(" ")) raw = raw.replaceFirst("^(SE|SWE)", "$1 ");
            return raw;
        }
        return null;
    }

    private LocalDate extractDueDate(String lower) {
        Matcher m = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})").matcher(lower);
        if (m.find()) {
            try { return LocalDate.parse(m.group(1)); } catch (Exception ignored) {}
        }
        LocalDate now = LocalDate.now();
        if (lower.contains("today")) return now;
        if (lower.contains("tomorrow")) return now.plusDays(1);
        if (lower.contains("friday")) return nextOrSame(now, DayOfWeek.FRIDAY);
        if (lower.contains("sunday")) return nextOrSame(now, DayOfWeek.SUNDAY);
        if (lower.contains("monday")) return nextOrSame(now, DayOfWeek.MONDAY);
        if (lower.contains("tuesday")) return nextOrSame(now, DayOfWeek.TUESDAY);
        if (lower.contains("wednesday")) return nextOrSame(now, DayOfWeek.WEDNESDAY);
        if (lower.contains("thursday")) return nextOrSame(now, DayOfWeek.THURSDAY);
        return now.plusDays(3);
    }

    private LocalDate nextOrSame(LocalDate from, DayOfWeek target) {
        int diff = (target.getValue() - from.getDayOfWeek().getValue() + 7) % 7;
        return from.plusDays(diff == 0 ? 7 : diff);
    }

    private String guessTaskCategory(String lower) {
        if (containsAny(lower, "grade", "mark", "script")) return "GRADING";
        if (containsAny(lower, "obe", "co-po", "mapping")) return "OBE";
        if (containsAny(lower, "exam", "quiz", "midterm", "final", "moderate", "rubric")) return "EXAM_PREP";
        if (containsAny(lower, "advise", "student", "ticket", "counselling")) return "ADVISING";
        return "GENERAL";
    }

    private String extractDayOfWeek(String lower) {
        String explicit = extractDayOfWeekIfExplicit(lower);
        if (explicit != null) return explicit;
        DayOfWeek dow = LocalDate.now().getDayOfWeek();
        return dow == DayOfWeek.FRIDAY ? "SUNDAY" : dow.name();
    }

    private String extractDayOfWeekIfExplicit(String lower) {
        for (String d : List.of("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "SATURDAY")) {
            if (lower.contains(d.toLowerCase(Locale.ROOT))) return d;
        }
        if (lower.contains("today")) {
            DayOfWeek dow = LocalDate.now().getDayOfWeek();
            return dow == DayOfWeek.FRIDAY ? "SUNDAY" : dow.name();
        }
        if (lower.contains("tomorrow")) {
            DayOfWeek dow = LocalDate.now().plusDays(1).getDayOfWeek();
            return dow == DayOfWeek.FRIDAY ? "SUNDAY" : dow.name();
        }
        return null;
    }

    private boolean timesOverlap(String s1, String e1, String s2, String e2) {
        return toMinutes(s1) < toMinutes(e2) && toMinutes(s2) < toMinutes(e1);
    }

    private int toMinutes(String hhmm) {
        String[] p = hhmm.split(":");
        return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
    }

    private String normalizeTime(String t) {
        String[] p = t.split(":");
        return String.format("%02d:%02d", Integer.parseInt(p[0]), Integer.parseInt(p[1]));
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    private record AgentOutcome(
            String intent,
            String reply,
            String actionSummary,
            String navigateTab,
            boolean requiresConfirmation,
            Map<String, Object> confirmationPayload,
            Object data,
            List<String> suggestedPrompts
    ) {}
}
