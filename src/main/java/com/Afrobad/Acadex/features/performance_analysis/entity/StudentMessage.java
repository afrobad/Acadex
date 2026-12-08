package com.Afrobad.Acadex.features.performance_analysis.entity;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.course_registration.entity.Course;
import com.Afrobad.Acadex.features.course_registration.entity.Student;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Record of every counselling / feedback email a faculty member sends. */
@Entity
@Table(name = "student_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "faculty_id", nullable = false)
    private Faculty faculty;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    /** COUNSELLING or FEEDBACK */
    @Column(nullable = false, length = 20)
    private String kind;

    @Column(nullable = false, length = 200)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "appointment_at")
    private LocalDateTime appointmentAt;

    /** SENT, FAILED or NOT_CONFIGURED */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(length = 300)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
