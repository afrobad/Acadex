package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "assessments")
public class Assessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "section_id", nullable = false)
    private CourseSection section;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "assessment_type", nullable = false, length = 40)
    private String assessmentType;

    @Column(name = "component_key", nullable = false, length = 40)
    private String componentKey = "quiz";

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "total_marks", nullable = false, precision = 5, scale = 2)
    private BigDecimal totalMarks;

    @Column(name = "is_pending", nullable = false)
    private boolean pending = false;

    @Column(name = "held_date")
    private LocalDate heldDate;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public CourseSection getSection() { return section; }
    public void setSection(CourseSection section) { this.section = section; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public String getAssessmentType() { return assessmentType; }
    public void setAssessmentType(String assessmentType) { this.assessmentType = assessmentType; }
    public String getComponentKey() { return componentKey; }
    public void setComponentKey(String componentKey) { this.componentKey = componentKey; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public BigDecimal getTotalMarks() { return totalMarks; }
    public void setTotalMarks(BigDecimal totalMarks) { this.totalMarks = totalMarks; }
    public boolean isPending() { return pending; }
    public void setPending(boolean pending) { this.pending = pending; }
    public LocalDate getHeldDate() { return heldDate; }
    public void setHeldDate(LocalDate heldDate) { this.heldDate = heldDate; }
}
