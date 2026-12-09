package com.Afrobad.Acadex.features.performance_analysis.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Response / request shapes of the Performance Analysis feature. */
public final class PerformanceDtos {

    private PerformanceDtos() {}

    public record ComponentInfo(String key, String label) {}

    /** One row of "My sections". */
    public record SectionOverview(
            String batch, String courseCode, String courseName, String department, boolean lab,
            String section, int students,
            BigDecimal avgAttendance, BigDecimal avgOverall,
            int urgent, int monitor, int onTrack, int noData
    ) {}

    public record DashboardSummary(
            String term,
            int studentsMonitored,
            int currentEnrollments,
            int studentsAtRisk,
            int academicSections
    ) {}

    public record Summary(
            int students, int withData, BigDecimal avgOverall,
            int urgent, int monitor, int onTrack, int noData, int needAttention
    ) {}

    public record ComponentAverage(String key, String label, BigDecimal avg) {}

    public record TopEntry(String studentId, String name, BigDecimal score) {}

    public record TopPerformers(String key, String label, List<TopEntry> students) {}

    public record SectionStudent(
            String studentId, String name, String email,
            Integer rank, BigDecimal overall,
            /** URGENT_REVIEW, MONITOR, ON_TRACK or NO_DATA */
            String level,
            Map<String, BigDecimal> scores,
            List<String> alerts, int missing
    ) {}

    public record EarlyWarningStudent(
            String department, String batch, String section,
            String courseCode, String courseName, boolean lab, String term,
            String studentId, String studentName, String email,
            String level, BigDecimal overall, BigDecimal attendance,
            List<String> alerts, Map<String, BigDecimal> scores
    ) {}

    public record SectionDetail(
            String batch, String courseCode, String courseName, boolean lab,
            String section, String term,
            List<ComponentInfo> components,
            Summary summary,
            List<ComponentAverage> averages,
            List<TopPerformers> topPerformers,
            List<SectionStudent> students
    ) {}

    public record ScoreBar(String key, String label, BigDecimal value, int alertBelow, int watchBelow) {}

    public record CourseProfile(
            String courseCode, String courseName, boolean lab,
            String batch, String section,
            List<ScoreBar> components,
            String level, List<String> alerts, String recommendation,
            BigDecimal overall, Integer rank, int sectionSize, int missing
    ) {}

    public record StudentInfo(
            String studentId, String fullName, String department,
            String batch, Integer currentSemester, String email
    ) {}

    public record StudentPerformanceResponse(
            StudentInfo student, String term, List<CourseProfile> courses
    ) {}

    public record EmailRequest(
            String studentId, String courseCode, String kind,
            String subject, String body, String appointmentAt
    ) {}

    public record EmailResult(String status, String message) {}
}
