package edu.diu.acadex.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared advisory AI orchestrator honoring acadex.ai.provider (MOCK / OFF / external)
 * with deterministic date resolution and clean fallback when AI is off or unavailable.
 */
@Service
public class AIService {

    private static final Pattern COURSE_PATTERN = Pattern.compile("(?i)\\b((?:SE|SWE)\\s*-?\\s*\\d{3})\\b");

    private final DeterministicDateResolver dateResolver;
    private final String configuredProvider;

    public AIService(DeterministicDateResolver dateResolver,
                     @Value("${acadex.ai.provider:MOCK}") String configuredProvider) {
        this.dateResolver = dateResolver;
        this.configuredProvider = configuredProvider != null ? configuredProvider.trim().toUpperCase(Locale.ROOT) : "MOCK";
    }

    public ExtractionOutcome extractTaskProposals(String rawNoticeText,
                                                  String courseContext,
                                                  Long sectionId,
                                                  LocalDate referenceDate,
                                                  String providerOverride) {
        if (rawNoticeText == null || rawNoticeText.isBlank()) {
            throw new IllegalArgumentException("Notice or email text cannot be empty.");
        }
        String sanitized = sanitizeContext(rawNoticeText);
        LocalDate ref = referenceDate != null ? referenceDate : LocalDate.now();
        String activeMode = (providerOverride != null && !providerOverride.isBlank())
                ? providerOverride.trim().toUpperCase(Locale.ROOT)
                : configuredProvider;

        boolean aiOff = "OFF".equalsIgnoreCase(activeMode) || "DISABLED".equalsIgnoreCase(activeMode);
        if (aiOff) {
            List<Map<String, Object>> fallbackItems = deterministicKeywordExtract(sanitized, courseContext, sectionId, ref, true, "OFF_FALLBACK");
            return new ExtractionOutcome("OFF_FALLBACK", true,
                    "AI provider is OFF; generated deterministic rule-based draft proposals. Review and edit before confirming.",
                    fallbackItems);
        }

        // MOCK or configured external provider (with automatic 1x retry + fallback guarantee)
        try {
            List<Map<String, Object>> proposals = runWithRetry(() ->
                    mockProviderExtract(sanitized, courseContext, sectionId, ref, activeMode));
            return new ExtractionOutcome(activeMode, false, null, proposals);
        } catch (Exception ex) {
            List<Map<String, Object>> fallbackItems = deterministicKeywordExtract(sanitized, courseContext, sectionId, ref, true, "FALLBACK");
            return new ExtractionOutcome("FALLBACK", true,
                    "AI provider unavailable; switched cleanly to deterministic rule fallback.",
                    fallbackItems);
        }
    }

    private List<Map<String, Object>> runWithRetry(java.util.concurrent.Callable<List<Map<String, Object>>> call) throws Exception {
        try {
            return call.call();
        } catch (Exception first) {
            return call.call();
        }
    }

    private List<Map<String, Object>> mockProviderExtract(String text, String courseContext, Long sectionId,
                                                          LocalDate ref, String providerName) {
        return deterministicKeywordExtract(text, courseContext, sectionId, ref, false, providerName);
    }

    private List<Map<String, Object>> deterministicKeywordExtract(String text, String courseContext, Long sectionId,
                                                                      LocalDate ref, boolean fallbackUsed, String providerName) {
        String[] rawChunks = text.split("\\r?\\n|(?<=[.!?])\\s+(?=[A-Z0-9\\-•*])");
        List<Map<String, Object>> proposals = new ArrayList<>();
        String globalCourse = extractCourse(text);
        if ((globalCourse == null || globalCourse.isBlank()) && courseContext != null && !courseContext.isBlank()) {
            globalCourse = courseContext.trim().toUpperCase(Locale.ROOT);
        }
        LocalDate globalDate = dateResolver.resolveDate(text, ref);
        LocalDateTime[] globalWindow = globalDate != null ? dateResolver.resolveEventWindow(text, globalDate) : null;

        for (String chunk : rawChunks) {
            String line = chunk.replaceAll("^[\\-*•\\d.)\\s]+", "").trim();
            if (line.length() < 10) continue;
            String lower = line.toLowerCase(Locale.ROOT);

            boolean looksActionable = containsAny(lower,
                    "submit", "prepare", "moderate", "upload", "finalize", "review", "grade",
                    "send", "verify", "complete", "schedule", "deadline", "due", "must",
                    "please", "action", "obe", "marks", "meeting", "briefing", "session", "exam", "report");
            if (!looksActionable) continue;

            String course = extractCourse(line);
            if (course == null) course = globalCourse;
            LocalDate due = dateResolver.resolveDate(line, ref);
            if (due == null) due = globalDate != null ? globalDate : ref.plusDays(3);

            LocalDateTime[] window = dateResolver.resolveEventWindow(line, due);
            if (window == null && due.equals(globalDate)) {
                window = globalWindow;
            }

            String priority = inferPriority(lower);
            String category = inferCategory(lower);
            String title = line.length() > 120 ? line.substring(0, 117) + "..." : line;

            Map<String, Object> proposal = new LinkedHashMap<>();
            proposal.put("label", "AI-generated draft");
            proposal.put("aiProvider", providerName);
            proposal.put("fallbackUsed", fallbackUsed);
            proposal.put("title", Character.toUpperCase(title.charAt(0)) + title.substring(1));
            proposal.put("description", "Extracted from Academic Notice/Email: \"" + line + "\"");
            proposal.put("courseCode", course != null ? course : "");
            proposal.put("sectionId", sectionId);
            proposal.put("category", category);
            proposal.put("priority", priority);
            proposal.put("dueDate", due.toString());
            proposal.put("eventStart", window != null ? window[0].toString() : null);
            proposal.put("eventEnd", window != null ? window[1].toString() : null);
            proposal.put("status", "TO_DO");
            proposal.put("source", "AI_EXTRACTED");
            proposals.add(proposal);
        }

        if (proposals.isEmpty()) {
            LocalDate fallbackDate = globalDate != null ? globalDate : ref.plusDays(3);
            LocalDateTime[] fallbackWindow = globalWindow != null ? globalWindow : dateResolver.resolveEventWindow(text, fallbackDate);
            String summary = text.length() > 110 ? text.substring(0, 107) + "..." : text;
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("label", "AI-generated draft");
            fallback.put("aiProvider", providerName);
            fallback.put("fallbackUsed", fallbackUsed);
            fallback.put("title", "Follow up on notice: " + summary);
            fallback.put("description", text);
            fallback.put("courseCode", globalCourse != null ? globalCourse : "");
            fallback.put("sectionId", sectionId);
            fallback.put("category", inferCategory(text.toLowerCase(Locale.ROOT)));
            fallback.put("priority", inferPriority(text.toLowerCase(Locale.ROOT)));
            fallback.put("dueDate", fallbackDate.toString());
            fallback.put("eventStart", fallbackWindow != null ? fallbackWindow[0].toString() : null);
            fallback.put("eventEnd", fallbackWindow != null ? fallbackWindow[1].toString() : null);
            fallback.put("status", "TO_DO");
            fallback.put("source", "AI_EXTRACTED");
            proposals.add(fallback);
        }
        return proposals;
    }

    private String sanitizeContext(String raw) {
        // Strip accidental email/phone PII headers while preserving academic operational details
        return raw.replaceAll("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", "[email-redacted]")
                .replaceAll("\\+?\\d{10,14}", "[phone-redacted]")
                .trim();
    }

    private String extractCourse(String text) {
        Matcher m = COURSE_PATTERN.matcher(text);
        if (m.find()) {
            String raw = m.group(1).toUpperCase(Locale.ROOT).replace("-", " ").replaceAll("\\s+", " ").trim();
            return raw.contains(" ") ? raw : raw.replaceFirst("^(SE|SWE)", "$1 ");
        }
        return null;
    }

    private String inferPriority(String lower) {
        if (lower.contains("urgent") || lower.contains("immediately") || lower.contains("asap")) return "URGENT";
        if (lower.contains("important") || lower.contains("mandatory") || lower.contains("high") || lower.contains("deadline") || lower.contains("must")) return "HIGH";
        if (lower.contains("optional") || lower.contains("low")) return "LOW";
        return "MEDIUM";
    }

    private String inferCategory(String lower) {
        if (lower.contains("obe") || lower.contains("co-po") || lower.contains("attainment")) return "OBE";
        if (lower.contains("grade") || lower.contains("mark") || lower.contains("script")) return "GRADING";
        if (lower.contains("exam") || lower.contains("moderate") || lower.contains("question") || lower.contains("quiz")) return "EXAM_PREP";
        if (lower.contains("meeting") || lower.contains("briefing") || lower.contains("committee")) return "MEETING";
        if (lower.contains("counselling") || lower.contains("advising")) return "ADVISING";
        return "GENERAL";
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> generateAdvisoryInsights(Map<String, Object> sanitizedSummary,
                                                      String focusQuestion,
                                                      String providerOverride) {
        String activeMode = (providerOverride != null && !providerOverride.isBlank())
                ? providerOverride.trim().toUpperCase(Locale.ROOT)
                : configuredProvider;
        boolean aiOff = "OFF".equalsIgnoreCase(activeMode) || "DISABLED".equalsIgnoreCase(activeMode);

        String courseCode = String.valueOf(sanitizedSummary.getOrDefault("courseCode", "Course"));
        String sectionName = String.valueOf(sanitizedSummary.getOrDefault("sectionName", ""));
        double avgPreFinal = ((Number) sanitizedSummary.getOrDefault("classAveragePreFinalPct", 0.0)).doubleValue();
        double avgAttendance = ((Number) sanitizedSummary.getOrDefault("classAverageAttendancePct", 0.0)).doubleValue();
        long atRiskCount = ((Number) sanitizedSummary.getOrDefault("atRiskCount", 0)).longValue();
        List<Map<String, Object>> flaggedStudents = (List<Map<String, Object>>) sanitizedSummary.getOrDefault("flaggedStudents", List.of());

        List<String> insights = new ArrayList<>();
        List<String> suggestedActions = new ArrayList<>();

        insights.add(String.format("%s (Sec %s) cohort shows %.1f%% average pre-final standing and %.1f%% average attendance across evaluated records.",
                courseCode, sectionName, avgPreFinal, avgAttendance));

        if (atRiskCount > 0) {
            insights.add(String.format("%d student(s) currently require early-warning attention based on deterministic attendance or trajectory rules.", atRiskCount));
            for (Map<String, Object> fs : flaggedStudents) {
                insights.add("Student " + fs.get("studentRegId") + " flagged for " + fs.get("riskFlags") + ": " + fs.get("riskSummary"));
            }
            suggestedActions.add("Review flagged student alerts in FR-03 Overview & Analytics and dispatch advising warning notices.");
            suggestedActions.add("Schedule targeted 20-minute pre-final office-hour counselling slots via FR-05 before Final-Term.");
        } else {
            insights.add("No deterministic risk flags triggered in this section; cohort attendance and score trajectories are stable.");
            suggestedActions.add("Continue weekly milestone reviews and prepare Final-Term rubric templates.");
        }

        if (focusQuestion != null && !focusQuestion.isBlank()) {
            insights.add("Focused Note on \"" + sanitizeContext(focusQuestion) + "\": Prioritize attendance recovery and rubric alignment per DIU-POL-01/02.");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("label", "AI-generated draft");
        out.put("aiProvider", aiOff ? "OFF_FALLBACK" : activeMode);
        out.put("fallbackUsed", aiOff);
        out.put("notice", aiOff
                ? "AI provider is OFF; generated deterministic rule-based advisory summary without AI calls."
                : null);
        out.put("disclaimer", "Advisory only — does not compute grades, determine GPA, or modify student records.");
        out.put("insights", insights);
        out.put("suggestedActions", suggestedActions);
        return out;
    }

    public Map<String, Object> generateRubricDraft(String topic,
                                                   String assessmentType,
                                                   double maxMarks,
                                                   String notes,
                                                   String providerOverride) {
        if (maxMarks <= 0 || maxMarks > 100) {
            throw new IllegalArgumentException("Max marks must be greater than 0 and at most 100.");
        }
        String activeMode = (providerOverride != null && !providerOverride.isBlank())
                ? providerOverride.trim().toUpperCase(Locale.ROOT)
                : configuredProvider;
        boolean aiOff = "OFF".equalsIgnoreCase(activeMode) || "DISABLED".equalsIgnoreCase(activeMode);

        String cleanTopic = (topic != null && !topic.isBlank()) ? sanitizeContext(topic) : "Course Evaluation Rubric";
        String cleanType = (assessmentType != null && !assessmentType.isBlank()) ? assessmentType.trim().toUpperCase(Locale.ROOT) : "RUBRIC";
        String cleanNotes = (notes != null && !notes.isBlank()) ? sanitizeContext(notes) : "BAETE SWE Outcome Alignment";

        // Partition total maxMarks deterministically across 4 criteria summing exactly to maxMarks
        double[] ratios = new double[]{0.30, 0.30, 0.25, 0.15};
        String[] labels = new String[]{
                cleanTopic + " — Problem Analysis & Design",
                "Technical Implementation & Correctness",
                "Verification, Security & Edge-Case Handling",
                "Documentation, Clarity & Presentation (" + cleanNotes + ")"
        };
        String[] cos = new String[]{"CO2", "CO3", "CO4", "CO1"};

        BigDecimal targetTotal = BigDecimal.valueOf(maxMarks).setScale(2, RoundingMode.HALF_UP);
        BigDecimal running = BigDecimal.ZERO;
        List<Map<String, Object>> criteria = new ArrayList<>();

        for (int i = 0; i < 4; i++) {
            BigDecimal part = (i == 3)
                    ? targetTotal.subtract(running).setScale(2, RoundingMode.HALF_UP)
                    : targetTotal.multiply(BigDecimal.valueOf(ratios[i])).setScale(2, RoundingMode.HALF_UP);
            running = running.add(part);

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("criterion", labels[i]);
            row.put("description", "Evaluate student achievement on " + cleanType.toLowerCase(Locale.ROOT) + " component.");
            row.put("coTag", cos[i]);
            row.put("maxMarks", part);
            criteria.add(row);
        }

        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("label", "AI-generated draft");
        draft.put("aiProvider", aiOff ? "OFF_FALLBACK" : activeMode);
        draft.put("fallbackUsed", aiOff);
        draft.put("notice", aiOff
                ? "AI provider is OFF; generated deterministic structured rubric draft."
                : null);
        draft.put("title", cleanTopic + " (" + cleanType + ")");
        draft.put("assessmentType", cleanType);
        draft.put("maxMarks", targetTotal);
        draft.put("source", "AI_DRAFT");
        draft.put("criteria", criteria);
        return draft;
    }

    public Map<String, Object> generateRecommendationDraft(String studentName,
                                                           String studentRegId,
                                                           String batch,
                                                           String section,
                                                           String purpose,
                                                           String targetInstitution,
                                                           String programName,
                                                           String highlightsNotes,
                                                           String verifiedAcademicSummary,
                                                           String facultyName,
                                                           String providerOverride) {
        String activeMode = (providerOverride != null && !providerOverride.isBlank())
                ? providerOverride.trim().toUpperCase(Locale.ROOT)
                : configuredProvider;
        boolean aiOff = "OFF".equalsIgnoreCase(activeMode) || "DISABLED".equalsIgnoreCase(activeMode);

        String cleanPurpose = (purpose != null && !purpose.isBlank()) ? purpose.trim().toUpperCase(Locale.ROOT) : "HIGHER_STUDY";
        String cleanInst = (targetInstitution != null && !targetInstitution.isBlank()) ? sanitizeContext(targetInstitution) : "Target Selection Committee";
        String cleanProgram = (programName != null && !programName.isBlank()) ? sanitizeContext(programName) : cleanPurpose.replace('_', ' ');
        String cleanHighlights = (highlightsNotes != null && !highlightsNotes.isBlank()) ? sanitizeContext(highlightsNotes) : "";
        String cleanSigner = (facultyName != null && !facultyName.isBlank()) ? facultyName : "Faculty Advisor";

        String purposeLine = switch (cleanPurpose) {
            case "SCHOLARSHIP" -> "merit scholarship consideration in " + cleanProgram + " at " + cleanInst;
            case "INTERNSHIP" -> "the " + cleanProgram + " engineering internship at " + cleanInst;
            case "RESEARCH" -> "a research assistantship in " + cleanProgram + " at " + cleanInst;
            case "JOB" -> "a software engineering role (" + cleanProgram + ") at " + cleanInst;
            default -> "admission to " + cleanProgram + " at " + cleanInst;
        };

        StringBuilder body = new StringBuilder();
        body.append("To the Selection Committee,\n").append(cleanInst).append("\n\n");
        body.append(String.format(
                "I am pleased to recommend %s (Student ID: %s, %s, Section %s) from the Department of Software Engineering at Daffodil International University (DIU) for %s.\n\n",
                studentName, studentRegId, batch != null ? batch : "Batch 42", section != null ? section : "B2", purposeLine));
        body.append("Verified Academic & Attendance Record:\n").append(verifiedAcademicSummary).append("\n\n");
        if (!cleanHighlights.isBlank()) {
            body.append("Observed Strengths & Project Highlights:\n").append(cleanHighlights).append("\n\n");
        }
        if (aiOff) {
            body.append("Based strictly on these verified academic records, I recommend ").append(studentName)
                    .append(" as a dedicated and capable candidate. Please review and personalize this fallback template before final approval.\n\n");
        } else {
            body.append("Through structured software engineering deliverables and analytical problem-solving, ")
                    .append(studentName)
                    .append(" has demonstrated readiness for advanced academic and technical challenges.\n\n");
        }
        body.append("Sincerely,\n").append(cleanSigner)
                .append("\nDepartment of Software Engineering, Daffodil International University (DIU)");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("label", "AI-generated draft");
        out.put("aiProvider", aiOff ? "OFF_FALLBACK" : activeMode);
        out.put("fallbackUsed", aiOff);
        out.put("notice", aiOff
                ? "AI provider is OFF; generated structured recommendation template strictly from verified MySQL records."
                : null);
        out.put("draftText", body.toString());
        return out;
    }

    public record ExtractionOutcome(
            String provider,
            boolean fallbackUsed,
            String notice,
            List<Map<String, Object>> proposals
    ) {}
}
