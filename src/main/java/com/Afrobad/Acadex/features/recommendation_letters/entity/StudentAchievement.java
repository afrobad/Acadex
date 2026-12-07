package com.Afrobad.Acadex.features.recommendation_letters.entity;
import com.Afrobad.Acadex.features.course_registration.entity.Student; import jakarta.persistence.*; import lombok.*; import java.time.LocalDate;
@Entity @Table(name="student_achievements",indexes=@Index(name="idx_achievement_student",columnList="student_id")) @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StudentAchievement {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="student_id",nullable=false) private Student student;
 @Column(nullable=false,length=160) private String title;
 @Column(nullable=false,length=60) private String category;
 @Column(length=2000) private String description;
 private LocalDate achievedOn;
 @Column(length=160) private String awardedBy;
}
