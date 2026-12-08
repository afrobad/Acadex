package com.Afrobad.Acadex.features.performance_analysis.entity;

import com.Afrobad.Acadex.features.course_registration.entity.StudentCourse;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Assessment results of one student in one enrolled course, as percentages (0-100).
 * Theory courses use quiz1..assignment; lab courses use assessment1..labReport.
 * attendance is used by both. A null value means "not held / not recorded yet".
 */
@Entity
@Table(
    name = "course_performance",
    uniqueConstraints = @UniqueConstraint(name = "uk_course_performance_enrollment", columnNames = "student_course_id")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoursePerformance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_course_id", nullable = false)
    private StudentCourse studentCourse;

    // theory
    @Column(name = "quiz1", precision = 5, scale = 2) private BigDecimal quiz1;
    @Column(name = "quiz2", precision = 5, scale = 2) private BigDecimal quiz2;
    @Column(name = "quiz3", precision = 5, scale = 2) private BigDecimal quiz3;
    @Column(name = "midterm", precision = 5, scale = 2) private BigDecimal midterm;
    @Column(name = "presentation", precision = 5, scale = 2) private BigDecimal presentation;
    @Column(name = "assignment", precision = 5, scale = 2) private BigDecimal assignment;

    // lab
    @Column(name = "assessment1", precision = 5, scale = 2) private BigDecimal assessment1;
    @Column(name = "assessment2", precision = 5, scale = 2) private BigDecimal assessment2;
    @Column(name = "assessment3", precision = 5, scale = 2) private BigDecimal assessment3;
    @Column(name = "lab_performance", precision = 5, scale = 2) private BigDecimal labPerformance;
    @Column(name = "lab_evaluation", precision = 5, scale = 2) private BigDecimal labEvaluation;
    @Column(name = "lab_report", precision = 5, scale = 2) private BigDecimal labReport;

    // both
    @Column(name = "attendance", precision = 5, scale = 2) private BigDecimal attendance;

    @Column(name = "missing_assessments", nullable = false)
    @Builder.Default
    private Integer missingAssessments = 0;
}
