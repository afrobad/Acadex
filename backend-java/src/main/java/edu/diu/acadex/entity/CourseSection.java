package edu.diu.acadex.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "sections", uniqueConstraints = {
    @UniqueConstraint(name = "uk_section_course_sem", columnNames = {"course_id", "section_name", "semester"})
})
public class CourseSection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "section_name", nullable = false, length = 30)
    private String sectionName;

    @Column(nullable = false, length = 30)
    private String batch = "Batch 42";

    @Column(nullable = false, length = 50)
    private String semester = "Fall 2026";

    @Column(name = "faculty_user_id", nullable = false)
    private Long facultyUserId;

    @Column(name = "faculty_name", nullable = false, length = 120)
    private String facultyName;

    @Column(length = 60)
    private String room;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public String getSectionName() { return sectionName; }
    public void setSectionName(String sectionName) { this.sectionName = sectionName; }
    public String getBatch() { return batch; }
    public void setBatch(String batch) { this.batch = batch; }
    public String getSemester() { return semester; }
    public void setSemester(String semester) { this.semester = semester; }
    public Long getFacultyUserId() { return facultyUserId; }
    public void setFacultyUserId(Long facultyUserId) { this.facultyUserId = facultyUserId; }
    public String getFacultyName() { return facultyName; }
    public void setFacultyName(String facultyName) { this.facultyName = facultyName; }
    public String getRoom() { return room; }
    public void setRoom(String room) { this.room = room; }
}
