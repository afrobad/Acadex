package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "recommendation_letters")
public class RecommendationLetter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ref_number", nullable = false, unique = true, length = 50)
    private String refNumber;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "student_id")
    private Student student;

    @Column(name = "faculty_user_id")
    private Long facultyUserId;

    @Column(name = "section_id")
    private Long sectionId;

    @Column(name = "student_name", nullable = false, length = 120)
    private String studentName;

    @Column(name = "student_reg_id", nullable = false, length = 30)
    private String studentRegId;

    @Column(name = "recipient_institution", nullable = false, length = 200)
    private String recipientInstitution;

    @Column(name = "program_name", nullable = false, length = 160)
    private String programName;

    @Column(nullable = false, length = 80)
    private String purpose;

    @Column(columnDefinition = "TEXT")
    private String achievements;

    @Column(name = "highlights_notes", columnDefinition = "TEXT")
    private String highlightsNotes;

    @Column(name = "faculty_remarks", columnDefinition = "TEXT")
    private String facultyRemarks;

    @Column(name = "draft_text", columnDefinition = "LONGTEXT")
    private String draftText;

    @Column(name = "final_text", columnDefinition = "LONGTEXT")
    private String finalText;

    @Column(name = "letter_body", nullable = false, columnDefinition = "LONGTEXT")
    private String letterBody;

    @Column(nullable = false, length = 30)
    private String status = "DRAFT";

    @Column(name = "verification_code", unique = true, length = 80)
    private String verificationCode;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "issued_by", nullable = false, length = 120)
    private String issuedBy = "Rahat Uddin Azad";

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRefNumber() { return refNumber; }
    public void setRefNumber(String refNumber) { this.refNumber = refNumber; }
    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }
    public Long getFacultyUserId() { return facultyUserId; }
    public void setFacultyUserId(Long facultyUserId) { this.facultyUserId = facultyUserId; }
    public Long getSectionId() { return sectionId; }
    public void setSectionId(Long sectionId) { this.sectionId = sectionId; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public String getStudentRegId() { return studentRegId; }
    public void setStudentRegId(String studentRegId) { this.studentRegId = studentRegId; }
    public String getRecipientInstitution() { return recipientInstitution; }
    public void setRecipientInstitution(String recipientInstitution) { this.recipientInstitution = recipientInstitution; }
    public String getProgramName() { return programName; }
    public void setProgramName(String programName) { this.programName = programName; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }
    public String getAchievements() { return achievements; }
    public void setAchievements(String achievements) { this.achievements = achievements; }
    public String getHighlightsNotes() { return highlightsNotes; }
    public void setHighlightsNotes(String highlightsNotes) { this.highlightsNotes = highlightsNotes; }
    public String getFacultyRemarks() { return facultyRemarks; }
    public void setFacultyRemarks(String facultyRemarks) { this.facultyRemarks = facultyRemarks; }
    public String getDraftText() { return draftText; }
    public void setDraftText(String draftText) { this.draftText = draftText; }
    public String getFinalText() { return finalText; }
    public void setFinalText(String finalText) { this.finalText = finalText; }
    public String getLetterBody() { return letterBody; }
    public void setLetterBody(String letterBody) { this.letterBody = letterBody; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getVerificationCode() { return verificationCode; }
    public void setVerificationCode(String verificationCode) { this.verificationCode = verificationCode; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public String getIssuedBy() { return issuedBy; }
    public void setIssuedBy(String issuedBy) { this.issuedBy = issuedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
