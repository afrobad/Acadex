package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "marks", uniqueConstraints = {
    @UniqueConstraint(name = "uk_marks_course_student", columnNames = {"course_id", "student_id"})
})
public class Mark {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(name = "enrollment_id")
    private Long enrollmentId;

    @Column(name = "assessment_id")
    private Long assessmentId;

    @Column(name = "obtained_marks", precision = 5, scale = 2)
    private BigDecimal obtainedMarks;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal attendance = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal quiz = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal assignment = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal midterm = BigDecimal.ZERO;

    @Column(name = "final_exam", nullable = false, precision = 5, scale = 2)
    private BigDecimal finalExam = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal presentation = BigDecimal.ZERO;

    @Column(name = "lab_task", nullable = false, precision = 5, scale = 2)
    private BigDecimal labTask = BigDecimal.ZERO;

    @Column(name = "lab_report", nullable = false, precision = 5, scale = 2)
    private BigDecimal labReport = BigDecimal.ZERO;

    @Column(name = "lab_performance", nullable = false, precision = 5, scale = 2)
    private BigDecimal labPerformance = BigDecimal.ZERO;

    @Column(name = "lab_evaluation", nullable = false, precision = 5, scale = 2)
    private BigDecimal labEvaluation = BigDecimal.ZERO;

    @Column(name = "final_pending", nullable = false)
    private boolean finalPending = false;

    @Column(name = "total_marks", nullable = false, precision = 5, scale = 2)
    private BigDecimal totalMarks = BigDecimal.ZERO;

    @Column(name = "letter_grade", nullable = false, length = 5)
    private String letterGrade = "F";

    @Column(name = "grade_point", nullable = false, precision = 3, scale = 2)
    private BigDecimal gradePoint = BigDecimal.ZERO;

    @Column(length = 255)
    private String remarks;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public Long getEnrollmentId() { return enrollmentId; }
    public void setEnrollmentId(Long enrollmentId) { this.enrollmentId = enrollmentId; }
    public Long getAssessmentId() { return assessmentId; }
    public void setAssessmentId(Long assessmentId) { this.assessmentId = assessmentId; }
    public BigDecimal getObtainedMarks() { return obtainedMarks; }
    public void setObtainedMarks(BigDecimal obtainedMarks) { this.obtainedMarks = obtainedMarks; }
    public BigDecimal getAttendance() { return attendance; }
    public void setAttendance(BigDecimal attendance) { this.attendance = attendance; }
    public BigDecimal getQuiz() { return quiz; }
    public void setQuiz(BigDecimal quiz) { this.quiz = quiz; }
    public BigDecimal getAssignment() { return assignment; }
    public void setAssignment(BigDecimal assignment) { this.assignment = assignment; }
    public BigDecimal getMidterm() { return midterm; }
    public void setMidterm(BigDecimal midterm) { this.midterm = midterm; }
    public BigDecimal getFinalExam() { return finalExam; }
    public void setFinalExam(BigDecimal finalExam) { this.finalExam = finalExam; }
    public BigDecimal getPresentation() { return presentation; }
    public void setPresentation(BigDecimal presentation) { this.presentation = presentation; }
    public BigDecimal getLabTask() { return labTask; }
    public void setLabTask(BigDecimal labTask) { this.labTask = labTask; }
    public BigDecimal getLabReport() { return labReport; }
    public void setLabReport(BigDecimal labReport) { this.labReport = labReport; }
    public BigDecimal getLabPerformance() { return labPerformance; }
    public void setLabPerformance(BigDecimal labPerformance) { this.labPerformance = labPerformance; }
    public BigDecimal getLabEvaluation() { return labEvaluation; }
    public void setLabEvaluation(BigDecimal labEvaluation) { this.labEvaluation = labEvaluation; }
    public boolean isFinalPending() { return finalPending; }
    public void setFinalPending(boolean finalPending) { this.finalPending = finalPending; }
    public BigDecimal getTotalMarks() { return totalMarks; }
    public void setTotalMarks(BigDecimal totalMarks) { this.totalMarks = totalMarks; }
    public String getLetterGrade() { return letterGrade; }
    public void setLetterGrade(String letterGrade) { this.letterGrade = letterGrade; }
    public BigDecimal getGradePoint() { return gradePoint; }
    public void setGradePoint(BigDecimal gradePoint) { this.gradePoint = gradePoint; }
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
