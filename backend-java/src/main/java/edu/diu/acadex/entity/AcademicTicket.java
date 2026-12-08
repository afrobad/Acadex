package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "academic_tickets")
public class AcademicTicket {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_code", nullable = false, unique = true, length = 30)
    private String ticketCode;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "student_id")
    private Student student;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "section_id")
    private CourseSection section;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "assignee_id")
    private AppUser assignee;

    @Column(name = "student_name", nullable = false, length = 120)
    private String studentName;
    @Column(name = "student_reg_id", nullable = false, length = 30)
    private String studentRegId;
    @Column(name = "course_code", length = 30)
    private String courseCode;
    @Column(nullable = false, length = 50)
    private String category;
    @Column(nullable = false, length = 200)
    private String subject;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;
    @Column(columnDefinition = "TEXT")
    private String reason;
    @Column(name = "supporting_doc_url", length = 300)
    private String supportingDocUrl;
    @Column(name = "attachment_path", length = 300)
    private String attachmentPath;
    @Column(nullable = false, length = 20)
    private String priority = "MEDIUM";
    @Column(nullable = false, length = 30)
    private String status = "SUBMITTED";
    @Column(name = "status_history_json", columnDefinition = "LONGTEXT")
    private String statusHistoryJson = "[]";
    @Column(name = "ai_suggested_reply", columnDefinition = "TEXT")
    private String aiSuggestedReply;
    @Column(name = "faculty_remark", columnDefinition = "TEXT")
    private String facultyRemark;
    @Column(name = "counselling_slot", length = 120)
    private String counsellingSlot;
    @Column(name = "counselling_room", length = 60)
    private String counsellingRoom;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PrePersist protected void onCreate() { LocalDateTime now = LocalDateTime.now(); if (createdAt == null) createdAt = now; updatedAt = now; }
    @PreUpdate protected void onUpdate() { updatedAt = LocalDateTime.now(); }

    public Long getId() { return id; } public void setId(Long v) { id = v; }
    public String getTicketCode() { return ticketCode; } public void setTicketCode(String v) { ticketCode = v; }
    public Student getStudent() { return student; } public void setStudent(Student v) { student = v; }
    public CourseSection getSection() { return section; } public void setSection(CourseSection v) { section = v; }
    public AppUser getAssignee() { return assignee; } public void setAssignee(AppUser v) { assignee = v; }
    public String getStudentName() { return studentName; } public void setStudentName(String v) { studentName = v; }
    public String getStudentRegId() { return studentRegId; } public void setStudentRegId(String v) { studentRegId = v; }
    public String getCourseCode() { return courseCode; } public void setCourseCode(String v) { courseCode = v; }
    public String getCategory() { return category; } public void setCategory(String v) { category = v; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getDescription() { return description; } public void setDescription(String v) { description = v; }
    public String getReason() { return reason; } public void setReason(String v) { reason = v; }
    public String getSupportingDocUrl() { return supportingDocUrl; } public void setSupportingDocUrl(String v) { supportingDocUrl = v; }
    public String getAttachmentPath() { return attachmentPath; } public void setAttachmentPath(String v) { attachmentPath = v; }
    public String getPriority() { return priority; } public void setPriority(String v) { priority = v; }
    public String getStatus() { return status; } public void setStatus(String v) { status = v; }
    public String getStatusHistoryJson() { return statusHistoryJson; } public void setStatusHistoryJson(String v) { statusHistoryJson = v; }
    public String getAiSuggestedReply() { return aiSuggestedReply; } public void setAiSuggestedReply(String v) { aiSuggestedReply = v; }
    public String getFacultyRemark() { return facultyRemark; } public void setFacultyRemark(String v) { facultyRemark = v; }
    public String getCounsellingSlot() { return counsellingSlot; } public void setCounsellingSlot(String v) { counsellingSlot = v; }
    public String getCounsellingRoom() { return counsellingRoom; } public void setCounsellingRoom(String v) { counsellingRoom = v; }
    public LocalDateTime getCreatedAt() { return createdAt; } public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; } public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
}
