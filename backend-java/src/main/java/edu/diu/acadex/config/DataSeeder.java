package edu.diu.acadex.config;

import edu.diu.acadex.entity.*;
import edu.diu.acadex.repository.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/**
 * Idempotent Java-side safety seeder and password reconciler for synthetic dev users.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final CourseRepository courseRepository;
    private final AssessmentPlanRepository planRepository;
    private final CourseSectionRepository sectionRepository;
    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(AppUserRepository userRepository,
                      CourseRepository courseRepository,
                      AssessmentPlanRepository planRepository,
                      CourseSectionRepository sectionRepository,
                      StudentRepository studentRepository,
                      PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.planRepository = planRepository;
        this.sectionRepository = sectionRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        String encodedDefault = passwordEncoder.encode("acadex123");

        AppUser rahat = ensureUser("rahat.azad", "rahat.azad@diu.edu.bd", "Rahat Uddin Azad", "FACULTY",
                Set.of("FACULTY", "MENTOR", "DEPT_ADMIN"), encodedDefault);
        AppUser imran = ensureUser("imran.mahmud", "imran.mahmud@diu.edu.bd", "Dr. Imran Mahmud", "FACULTY",
                Set.of("FACULTY"), encodedDefault);
        ensureUser("mentor.swe", "mentor.swe@diu.edu.bd", "Farhana Akter Mentor", "MENTOR",
                Set.of("MENTOR"), encodedDefault);
        ensureUser("dept.admin", "dept.admin@diu.edu.bd", "SWE Department Admin", "DEPT_ADMIN",
                Set.of("DEPT_ADMIN", "FACULTY"), encodedDefault);
        ensureUser("sys.admin", "sys.admin@diu.edu.bd", "Acadex System Admin", "SYS_ADMIN",
                Set.of("SYS_ADMIN", "DEPT_ADMIN"), encodedDefault);

        ensureUser("241-35-459", "aporajita.459@diu.edu.bd", "Aporajita Sanyal Pooja", "STUDENT",
                Set.of("STUDENT"), encodedDefault);
        ensureUser("241-35-385", "taif.385@diu.edu.bd", "Taif Al Nafin", "STUDENT",
                Set.of("STUDENT"), encodedDefault);
        ensureUser("241-35-088", "raisul.088@diu.edu.bd", "Raisul Islam Khan", "STUDENT",
                Set.of("STUDENT"), encodedDefault);

        if (courseRepository.count() == 0) {
            Course se331 = saveCourse("SE 331", "Software Engineering Design Capstone Project", "THEORY", "B2", "AB4-702", rahat);
            Course se332 = saveCourse("SE 332", "Information System Security", "THEORY", "B2", "AB4-605", rahat);
            saveCourse("SE 333", "Software Quality Assurance Lab", "LAB", "A1", "KT-512", imran);
            ensureSection(se331, "B2", "Fall 2026", rahat);
            ensureSection(se332, "B2", "Fall 2026", rahat);
        }

        if (studentRepository.count() == 0) {
            seedStudent("241-35-459", "Aporajita Sanyal Pooja", "aporajita.459@diu.edu.bd");
            seedStudent("241-35-385", "Taif Al Nafin", "taif.385@diu.edu.bd");
            seedStudent("241-35-088", "Raisul Islam Khan", "raisul.088@diu.edu.bd");
        }
    }

    private AppUser ensureUser(String username, String email, String fullName, String activeRole, Set<String> roles, String encodedDefault) {
        return userRepository.findByUsernameIgnoreCase(username).map(u -> {
            // Reconcile SQL placeholder BCrypt hash if needed so dev login with "acadex123" always succeeds
            if (!passwordEncoder.matches("acadex123", u.getPasswordHash()) && u.getPasswordHash().contains("N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy")) {
                u.setPasswordHash(encodedDefault);
                return userRepository.save(u);
            }
            return u;
        }).orElseGet(() -> {
            AppUser u = new AppUser();
            u.setUsername(username);
            u.setEmail(email);
            u.setFullName(fullName);
            u.setActiveRole(activeRole);
            u.setRoles(new LinkedHashSet<>(roles));
            u.setPasswordHash(encodedDefault);
            return userRepository.save(u);
        });
    }

    private Course saveCourse(String code, String title, String type, String section, String room, AppUser faculty) {
        Course c = new Course();
        c.setCode(code);
        c.setTitle(title);
        c.setCourseType(type);
        c.setSection(section);
        c.setBatch("Batch 42");
        c.setSemester("Fall 2026");
        c.setCreditHours(BigDecimal.valueOf(3.0));
        c.setDepartment("Software Engineering");
        c.setFacultyUserId(faculty.getId());
        c.setFacultyName(faculty.getFullName());
        c.setRoom(room);
        Course saved = courseRepository.save(c);

        AssessmentPlan plan = new AssessmentPlan();
        plan.setCourse(saved);
        planRepository.save(plan);
        return saved;
    }

    private void ensureSection(Course course, String sectionName, String semester, AppUser faculty) {
        sectionRepository.findByCourseIdAndSectionNameAndSemester(course.getId(), sectionName, semester)
                .orElseGet(() -> {
                    CourseSection sec = new CourseSection();
                    sec.setCourse(course);
                    sec.setSectionName(sectionName);
                    sec.setBatch(course.getBatch());
                    sec.setSemester(semester);
                    sec.setFacultyUserId(faculty.getId());
                    sec.setFacultyName(faculty.getFullName());
                    sec.setRoom(course.getRoom());
                    return sectionRepository.save(sec);
                });
    }

    private void seedStudent(String id, String name, String email) {
        Student s = new Student();
        s.setStudentId(id);
        s.setFullName(name);
        s.setEmail(email);
        s.setBatch("Batch 42");
        s.setSemester("Fall 2026");
        s.setSection("B2");
        s.setDepartment("Software Engineering");
        studentRepository.save(s);
    }
}
