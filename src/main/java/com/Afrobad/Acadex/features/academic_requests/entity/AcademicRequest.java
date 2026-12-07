package com.Afrobad.Acadex.features.academic_requests.entity;

import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.course_registration.entity.Student;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity @Table(name="academic_requests", indexes={@Index(name="idx_request_student",columnList="student_id"),@Index(name="idx_request_assignee_status",columnList="assigned_faculty_id,status")})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AcademicRequest {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="student_id",nullable=false) private Student student;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="assigned_faculty_id") private Faculty assignedFaculty;
 @Column(nullable=false,length=160) private String subject;
 @Column(nullable=false,length=40) private String category;
 @Column(nullable=false,columnDefinition="TEXT") private String description;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) @Builder.Default private RequestStatus status=RequestStatus.SUBMITTED;
 @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
 @Column(nullable=false) private LocalDateTime updatedAt;
 @PrePersist void onCreate(){createdAt=updatedAt=LocalDateTime.now();}
 @PreUpdate void onUpdate(){updatedAt=LocalDateTime.now();}
}
