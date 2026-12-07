package com.Afrobad.Acadex.features.academic_requests.entity;
import com.Afrobad.Acadex.features.authentication.entity.Faculty; import com.Afrobad.Acadex.features.course_registration.entity.Student;
import jakarta.persistence.*; import lombok.*; import java.time.LocalDateTime;
@Entity @Table(name="counselling_appointments",indexes=@Index(name="idx_appointment_student_start",columnList="student_id,starts_at")) @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CounsellingAppointment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="student_id",nullable=false) private Student student;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="faculty_id",nullable=false) private Faculty faculty;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="request_id") private AcademicRequest request;
 @Column(name="starts_at",nullable=false) private LocalDateTime startsAt;
 @Column(nullable=false,length=120) private String location;
 @Column(nullable=false,length=24) @Builder.Default private String status="SCHEDULED";
 @Column(length=1000) private String notes;
}
