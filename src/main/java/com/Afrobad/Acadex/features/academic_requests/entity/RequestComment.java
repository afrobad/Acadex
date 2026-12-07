package com.Afrobad.Acadex.features.academic_requests.entity;
import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import jakarta.persistence.*; import lombok.*; import java.time.LocalDateTime;
@Entity @Table(name="academic_request_comments") @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RequestComment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="request_id",nullable=false) private AcademicRequest request;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="faculty_id",nullable=false) private Faculty faculty;
 @Column(nullable=false,columnDefinition="TEXT") private String comment;
 @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
 @PrePersist void onCreate(){createdAt=LocalDateTime.now();}
}
