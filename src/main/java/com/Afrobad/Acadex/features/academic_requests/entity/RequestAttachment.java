package com.Afrobad.Acadex.features.academic_requests.entity;
import jakarta.persistence.*; import lombok.*; import java.time.LocalDateTime;
@Entity @Table(name="academic_request_attachments") @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RequestAttachment {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="request_id",nullable=false) private AcademicRequest request;
 @Column(nullable=false,length=255) private String originalName;
 @Column(nullable=false,length=500) private String storagePath;
 @Column(nullable=false,length=100) private String contentType;
 @Column(nullable=false) private long sizeBytes;
 @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
 @PrePersist void onCreate(){createdAt=LocalDateTime.now();}
}
