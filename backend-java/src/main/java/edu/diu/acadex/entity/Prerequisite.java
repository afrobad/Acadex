package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "prerequisites", uniqueConstraints = {
    @UniqueConstraint(name = "uk_prereq_pair", columnNames = {"course_id", "required_course_id"})
})
public class Prerequisite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "required_course_id", nullable = false)
    private Course requiredCourse;

    @Column(name = "minimum_grade_point", nullable = false, precision = 3, scale = 2)
    private BigDecimal minimumGradePoint = BigDecimal.valueOf(2.00);

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public Course getRequiredCourse() { return requiredCourse; }
    public void setRequiredCourse(Course requiredCourse) { this.requiredCourse = requiredCourse; }
    public BigDecimal getMinimumGradePoint() { return minimumGradePoint; }
    public void setMinimumGradePoint(BigDecimal minimumGradePoint) { this.minimumGradePoint = minimumGradePoint; }
}
