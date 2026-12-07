package com.Afrobad.Acadex.features.recommendation_letters.entity;
import com.Afrobad.Acadex.features.authentication.entity.Faculty; import com.Afrobad.Acadex.features.course_registration.entity.Student; import jakarta.persistence.*; import lombok.*; import java.time.LocalDateTime;
@Entity @Table(name="recommendation_letters",indexes=@Index(name="idx_letter_student_faculty",columnList="student_id,faculty_id")) @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RecommendationLetter {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="student_id",nullable=false) private Student student;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="faculty_id",nullable=false) private Faculty faculty;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private LetterType type;
 @Column(nullable=false,length=160) private String purpose;
 @Column(nullable=false,columnDefinition="TEXT") private String content;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) @Builder.Default private LetterStatus status=LetterStatus.DRAFT;
 @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
 @Column(nullable=false) private LocalDateTime updatedAt;
 @PrePersist void onCreate(){createdAt=updatedAt=LocalDateTime.now();}
 @PreUpdate void onUpdate(){updatedAt=LocalDateTime.now();}
}
