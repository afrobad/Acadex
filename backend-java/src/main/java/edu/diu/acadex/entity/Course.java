package edu.diu.acadex.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "courses")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "course_type", nullable = false, length = 20)
    private String courseType = "THEORY";

    @Column(nullable = false, length = 30)
    private String section;

    @Column(nullable = false, length = 30)
    private String batch = "Batch 42";

    @Column(nullable = false, length = 50)
    private String semester;

    @Column(name = "credit_hours", nullable = false, precision = 3, scale = 1)
    private BigDecimal creditHours = BigDecimal.valueOf(3.0);

    @Column(nullable = false, length = 100)
    private String department = "Software Engineering";

    @Column(name = "faculty_user_id")
    private Long facultyUserId;

    @Column(name = "faculty_name", nullable = false, length = 120)
    private String facultyName = "Rahat Uddin Azad";

    @Column(length = 60)
    private String room;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCourseType() { return courseType; }
    public void setCourseType(String courseType) { this.courseType = courseType; }
    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }
    public String getBatch() { return batch; }
    public void setBatch(String batch) { this.batch = batch; }
    public String getSemester() { return semester; }
    public void setSemester(String semester) { this.semester = semester; }
    public BigDecimal getCreditHours() { return creditHours; }
    public void setCreditHours(BigDecimal creditHours) { this.creditHours = creditHours; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public Long getFacultyUserId() { return facultyUserId; }
    public void setFacultyUserId(Long facultyUserId) { this.facultyUserId = facultyUserId; }
    public String getFacultyName() { return facultyName; }
    public void setFacultyName(String facultyName) { this.facultyName = facultyName; }
    public String getRoom() { return room; }
    public void setRoom(String room) { this.room = room; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
