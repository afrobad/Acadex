package edu.diu.acadex.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "assessment_plans")
public class AssessmentPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "course_id", nullable = false, unique = true)
    @JsonIgnore
    private Course course;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal quiz = BigDecimal.valueOf(15.00);

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal assignment = BigDecimal.valueOf(5.00);

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal midterm = BigDecimal.valueOf(25.00);

    @Column(name = "final_exam", nullable = false, precision = 5, scale = 2)
    private BigDecimal finalExam = BigDecimal.valueOf(40.00);

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal presentation = BigDecimal.valueOf(8.00);

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal attendance = BigDecimal.valueOf(7.00);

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
    public BigDecimal getAttendance() { return attendance; }
    public void setAttendance(BigDecimal attendance) { this.attendance = attendance; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    @Transient
    public String getCourseCode() {
        return course != null ? course.getCode() : null;
    }

    @Transient
    public BigDecimal getTotalWeight() {
        return quiz.add(assignment).add(midterm).add(finalExam).add(presentation).add(attendance);
    }
}
