package edu.diu.acadex.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "counselling_appointments")
public class CounsellingAppointment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "ticket_id") @JsonIgnore
    private AcademicTicket ticket;
    @ManyToOne(fetch = FetchType.EAGER) @JoinColumn(name = "student_id")
    private Student student;
    @ManyToOne(fetch = FetchType.EAGER) @JoinColumn(name = "mentor_or_faculty_id")
    private AppUser mentorOrFaculty;
    @Column(name = "student_name", nullable = false, length = 120)
    private String studentName;
    @Column(name = "student_reg_id", nullable = false, length = 30)
    private String studentRegId;
    @Column(name = "course_code", length = 30)
    private String courseCode;
    @Column(name = "appointment_slot", nullable = false, length = 120)
    private String appointmentSlot;
    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;
    @Column(name = "duration_minutes", nullable = false)
    private Integer durationMinutes = 30;
    @Column(nullable = false, length = 60)
    private String room = "AB4-Faculty-308";
    @Column(name = "room_or_link", length = 160)
    private String roomOrLink;
    @Column(nullable = false, length = 30)
    private String status = "REQUESTED";
    @Column(columnDefinition = "TEXT")
    private String notes;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @PrePersist protected void onCreate() { if (createdAt == null) createdAt = LocalDateTime.now(); }
    public Long getId() { return id; } public void setId(Long v) { id = v; }
    public AcademicTicket getTicket() { return ticket; } public void setTicket(AcademicTicket v) { ticket = v; }
    public Student getStudent() { return student; } public void setStudent(Student v) { student = v; }
    public AppUser getMentorOrFaculty() { return mentorOrFaculty; } public void setMentorOrFaculty(AppUser v) { mentorOrFaculty = v; }
    public String getStudentName() { return studentName; } public void setStudentName(String v) { studentName = v; }
    public String getStudentRegId() { return studentRegId; } public void setStudentRegId(String v) { studentRegId = v; }
    public String getCourseCode() { return courseCode; } public void setCourseCode(String v) { courseCode = v; }
    public String getAppointmentSlot() { return appointmentSlot; } public void setAppointmentSlot(String v) { appointmentSlot = v; }
    public LocalDateTime getScheduledAt() { return scheduledAt; } public void setScheduledAt(LocalDateTime v) { scheduledAt = v; }
    public Integer getDurationMinutes() { return durationMinutes; } public void setDurationMinutes(Integer v) { durationMinutes = v; }
    public String getRoom() { return room; } public void setRoom(String v) { room = v; }
    public String getRoomOrLink() { return roomOrLink; } public void setRoomOrLink(String v) { roomOrLink = v; }
    public String getStatus() { return status; } public void setStatus(String v) { status = v; }
    public String getNotes() { return notes; } public void setNotes(String v) { notes = v; }
    public LocalDateTime getCreatedAt() { return createdAt; } public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}
