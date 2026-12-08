package com.Afrobad.Acadex.features.performance_analysis.entity;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.course_registration.entity.Course;

import jakarta.persistence.*;
import lombok.*;

/**
 * A faculty member teaching one section of one course for one batch.
 * section is "A".."J" for theory courses and "A1","A2".."J1","J2" for lab courses.
 */
@Entity
@Table(
    name = "course_assignments",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_course_assignment",
        columnNames = {"faculty_id", "course_id", "batch", "section", "academic_year", "semester"}
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "faculty_id", nullable = false)
    private Faculty faculty;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(nullable = false, length = 20)
    private String batch;

    @Column(nullable = false, length = 10)
    private String section;

    @Column(name = "academic_year", nullable = false, length = 20)
    private String academicYear;

    @Column(nullable = false, length = 30)
    private String semester;
}
