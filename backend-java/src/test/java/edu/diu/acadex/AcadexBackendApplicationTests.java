package edu.diu.acadex;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.Document;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AcadexBackendApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String loginToken(String username, String password, String role) throws Exception {
        String body = role != null
                ? String.format("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}", username, password, role)
                : String.format("{\"username\":\"%s\",\"password\":\"%s\"}", username, password);
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
        return node.get("token").asText();
    }

    @Test
    void authRegistrationAdminEnrollmentStudentPortalRoleSwitchAndRbacWork() throws Exception {
        // 1. Register new student
        MvcResult regRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":\"241-35-991\",\"fullName\":\"Zarin Tasnim\",\"email\":\"zarin.991@diu.edu.bd\",\"password\":\"secret123\",\"batch\":\"Batch 42\",\"section\":\"B2\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.activeRole").value("STUDENT"))
                .andExpect(jsonPath("$.student.newlyRegistered").value(true))
                .andReturn();
        String studentToken = objectMapper.readTree(regRes.getResponse().getContentAsString()).get("token").asText();

        // 2. Student forbidden (403) from admin and faculty endpoints
        mockMvc.perform(get("/api/admin/students").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/marks").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        // 3. Admin logs in, sees newly registered student, and assigns them to SE 331
        String adminToken = loginToken("dept.admin", "acadex123", "DEPT_ADMIN");
        mockMvc.perform(get("/api/admin/students").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].studentId", hasItem("241-35-991")));

        mockMvc.perform(post("/api/admin/sections/assign")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentRegId\":\"241-35-991\",\"courseCode\":\"SE 331\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseCode").value("SE 331"));

        // 4. Student logs in and sees SE 331 in Student Portal Dashboard
        String freshStudentToken = loginToken("241-35-991", "secret123", null);
        mockMvc.perform(get("/api/student/dashboard").header("Authorization", "Bearer " + freshStudentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.student.studentId").value("241-35-991"))
                .andExpect(jsonPath("$.enrolledCourses[*].courseCode", hasItem("SE 331")));

        // 5. Multi-role switching (Rahat switches from FACULTY to DEPT_ADMIN)
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        mockMvc.perform(post("/api/auth/switch-role")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"DEPT_ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.activeRole").value("DEPT_ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void crossOwnerFacultyAccessReturns404() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");

        // SE 333 belongs to Dr. Imran Mahmud -> Rahat must receive 404
        mockMvc.perform(get("/api/courses/SE 333/plan").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        mockMvc.perform(get("/api/marks").param("courseCode", "SE 333").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        // Student 241-35-105 is only in SE 333 (Imran's section) -> Rahat must receive 404
        mockMvc.perform(get("/api/students/241-35-105").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void fr04PlanValidationMarksValidationCsvOcrAndExportsWork() throws Exception {
        String token = loginToken("rahat.azad", "acadex123", "FACULTY");

        mockMvc.perform(post("/api/courses/SE 331/plan")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quiz\":20,\"assignment\":10,\"midterm\":25,\"finalExam\":40,\"presentation\":8,\"attendance\":7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.message", containsString("100")));

        mockMvc.perform(post("/api/marks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseCode\":\"SE 331\",\"studentRegId\":\"241-35-459\",\"quiz\":99,\"assignment\":5,\"midterm\":20,\"finalExam\":30,\"presentation\":7,\"attendance\":6}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message", containsString("quiz")));

        String csv = "Student ID,Quiz,Assignment,Midterm,Final,Presentation,Attendance\n"
                + "241-35-459,14,5,23,36,8,7\n"
                + "999-00-000,10,4,15,20,5,5\n";
        MockMultipartFile csvFile = new MockMultipartFile("file", "marks.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/marks/auto-upload").file(csvFile).param("courseCode", "SE 331")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1))
                .andExpect(jsonPath("$.rejected").value(1));

        mockMvc.perform(get("/api/marks/export/xlsx").param("courseCode", "SE 331")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".xlsx")));

        mockMvc.perform(get("/api/marks/export/pdf").param("courseCode", "SE 331")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }

    @Test
    void fr05ThroughFr08AndAuditLogsWorkWithJwt() throws Exception {
        String token = loginToken("rahat.azad", "acadex123", "FACULTY");

        mockMvc.perform(patch("/api/tickets/2")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SCHEDULED\",\"facultyRemark\":\"Come discuss SRS\",\"counsellingSlot\":\"2026-12-15 14:30-15:00\",\"counsellingRoom\":\"AB4-Faculty-308\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        mockMvc.perform(post("/api/tasks/extract")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Urgent: Moderate SE 332 final question paper by 2026-12-18.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courseCode").value("SE 332"));

        mockMvc.perform(post("/api/chat/send")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"default-workspace\",\"courseCode\":\"SE 332\",\"message\":\"What is the 72 hours makeup exam policy?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agentMessage.messageText", containsString("DIU-POL-02")));

        mockMvc.perform(get("/api/templates/1/export/xlsx").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Public verifier stays open without auth
        mockMvc.perform(get("/api/recommendations/verify/REC-DIU-2026-041"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));

        mockMvc.perform(get("/api/recommendations/verify/REC-DIU-INVALID-999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(3))));
    }

    @Test
    void fr03PreFinalRankingsRiskFlagsWarningEmailsAndExportsWorkDeterministically() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");

        // 1. Hand-checked pre-final math on SE 331 (Section 1): Final-Term (40) is pending, so score is out of 60
        mockMvc.perform(get("/api/analytics/sections/1").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseCode").value("SE 331"))
                .andExpect(jsonPath("$.finalPending").value(true))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-459')].rank", hasItem(1)))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-459')].preFinalScore", hasItem(56.0)))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-459')].preFinalMax", hasItem(60.0)))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-459')].preFinalPercentage", hasItem(93.33)))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-102')].rank", hasItem(2)))
                // 241-35-103 has 55.0% attendance (<60%) -> AT_RISK + LOW_ATTENDANCE
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-103')].attendancePercentage", hasItem(55.0)))
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-103')].riskStatus", hasItem("AT_RISK")))
                // 241-35-104 dropped from Quiz/Assign 80% -> Midterm 44% & Presentation 37.5% -> AT_RISK + DECLINING_PERFORMANCE
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-104')].riskStatus", hasItem("AT_RISK")))
                // 241-35-107 has incomplete attendance & marks -> Insufficient Data with 0 alerts
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-107')].riskStatus", hasItem("Insufficient Data")))
                .andExpect(jsonPath("$.alerts[?(@.studentRegId=='241-35-107')]", hasSize(0)));

        // 2. Dispatch warning email for Alert #1 (241-35-103 55% attendance), save follow-up note, and verify outbox
        mockMvc.perform(post("/api/analytics/alerts/1/send-email")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alert.emailSent").value(true))
                .andExpect(jsonPath("$.emailOutbox.recipientEmail").value("mahmudul.103@diu.edu.bd"))
                .andExpect(jsonPath("$.emailOutbox.status").value("QUEUED_LOCAL"));

        mockMvc.perform(patch("/api/analytics/alerts/1")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INVALID_STATE\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/analytics/alerts/1")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"REVIEWED\",\"followUpNote\":\"Parent & advisor notified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVIEWED"))
                .andExpect(jsonPath("$.followUpNote").value("Parent & advisor notified"));

        mockMvc.perform(post("/api/analytics/alerts/2/create-ticket")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.courseCode").value("SE 331"))
                .andExpect(jsonPath("$.alert.status").value("FOLLOWED_UP"));

        // 3. Cross-owner faculty must receive 404 for another faculty's section (Section 3 = SE 333)
        mockMvc.perform(get("/api/analytics/sections/3").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        // 4. Role-scoped Mentor and Student endpoints
        String mentorToken = loginToken("mentor.swe", "acadex123", "MENTOR");
        mockMvc.perform(get("/api/analytics/mentor/advisees").header("Authorization", "Bearer " + mentorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.advisees[*].studentRegId", hasItem("241-35-103")))
                .andExpect(jsonPath("$.advisees[*].studentRegId", not(hasItem("241-35-105"))));

        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");
        mockMvc.perform(get("/api/analytics/student/my-progress").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.student.studentId").value("241-35-459"))
                .andExpect(jsonPath("$.currentCourses[0].rankDisplay").value("1st"));

        mockMvc.perform(get("/api/analytics/sections/1").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 5. Excel & PDF section exports
        mockMvc.perform(get("/api/analytics/sections/1/export/xlsx").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".xlsx")));

        mockMvc.perform(get("/api/analytics/sections/1/export/pdf").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }

    @Test
    void fr04CentralizedMultiFormatPreviewConfirmRoundTripRollbackAndRbacWork() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");

        // 1. Entry grid loads only section 1 enrolled students (excludes 241-35-105 from section 3)
        mockMvc.perform(get("/api/marks/entry").param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.section.courseCode").value("SE 331"))
                .andExpect(jsonPath("$.students[*].studentRegId", hasItem("241-35-459")))
                .andExpect(jsonPath("$.students[*].studentRegId", not(hasItem("241-35-105"))));

        // 2. Reject unsupported file format & missing headers
        MockMultipartFile txtFile = new MockMultipartFile("file", "bad.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/marks/upload-preview").file(txtFile).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message", containsString("Unsupported")));

        // 3. Preview CSV with row-wise validation errors (exact 1-based row numbers) and zero DB mutation
        String invalidCsv = "Student ID,Quiz,Assignment,Midterm,Final,Presentation,Attendance\n"
                + "241-35-459,15,5,25,0,8,7\n"
                + "241-35-385,99,4.5,20,0,7,6.5\n"
                + "241-35-105,12,4,18,0,6,6\n";
        MockMultipartFile badCsv = new MockMultipartFile("file", "bad.csv", "text/csv", invalidCsv.getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/marks/upload-preview").file(badCsv).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.validCount").value(1))
                .andExpect(jsonPath("$.errorCount").value(2))
                .andExpect(jsonPath("$.validationErrors[0].rowNumber").value(3))
                .andExpect(jsonPath("$.validationErrors[1].rowNumber").value(4));

        // 4. Confirm-save rollback: submitting 1 valid + 1 invalid row saves NOTHING to MySQL
        mockMvc.perform(post("/api/marks/confirm-save")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"courseCode\":\"SE 331\",\"assessmentType\":\"ALL\",\"mode\":\"CSV\",\"rows\":["
                                + "{\"rowNumber\":2,\"studentRegId\":\"241-35-459\",\"quiz\":15,\"assignment\":5,\"midterm\":25,\"finalExam\":0,\"presentation\":8,\"attendance\":7},"
                                + "{\"rowNumber\":3,\"studentRegId\":\"241-35-385\",\"quiz\":99,\"assignment\":4.5,\"midterm\":20,\"finalExam\":0,\"presentation\":7,\"attendance\":6.5}"
                                + "]}"))
                .andExpect(status().isBadRequest());

        // 241-35-459 remains at original seeded quiz=14 (not overwritten by failed batch)
        mockMvc.perform(get("/api/marks/entry").param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.students[?(@.studentRegId=='241-35-459')].quiz", hasItem(14.0)));

        // 5. PDF and PNG (Mock OCR) upload previews succeed cleanly
        ByteArrayOutputStream pdfBytes = new ByteArrayOutputStream();
        Document pdfDoc = new Document();
        PdfWriter.getInstance(pdfDoc, pdfBytes);
        pdfDoc.open();
        pdfDoc.add(new Paragraph("Student ID   Quiz  Asgn  Mid  Final  Pres  Att"));
        pdfDoc.add(new Paragraph("241-35-459   15.0  5.0   24.0  0     8.0   7.0"));
        pdfDoc.close();
        MockMultipartFile pdfFile = new MockMultipartFile("file", "sheet.pdf", "application/pdf", pdfBytes.toByteArray());
        mockMvc.perform(multipart("/api/marks/upload-preview").file(pdfFile).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PDF"))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.rows[0].projectedTotal").value(59.0));

        byte[] dummyPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile pngFile = new MockMultipartFile("file", "photo.png", "image/png", dummyPng);
        mockMvc.perform(multipart("/api/marks/upload-preview").file(pngFile).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("IMAGE_MOCK_OCR"))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.parserNotice", containsString("Mock OCR")));

        // 6. Confirm atomic save, hand-checked math, FR-03 sync & Audit Log
        mockMvc.perform(post("/api/marks/confirm-save")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"courseCode\":\"SE 331\",\"assessmentType\":\"ALL\",\"mode\":\"CSV\",\"rows\":["
                                + "{\"rowNumber\":2,\"studentRegId\":\"241-35-459\",\"quiz\":15,\"assignment\":5,\"midterm\":25,\"finalExam\":0,\"presentation\":8,\"attendance\":7,\"remarks\":\"Confirmed batch\"}"
                                + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.savedCount").value(1))
                .andExpect(jsonPath("$.rows[0].totalMarks").value(60.0))
                .andExpect(jsonPath("$.rows[0].letterGrade").value("B"));

        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].actionType", hasItem("MARKS_CONFIRMED_CSV")));

        // 7. Round-trip CSV & XLSX export followed by upload-preview re-import
        MvcResult csvRes = mockMvc.perform(get("/api/marks/export/csv").param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".csv")))
                .andReturn();
        MockMultipartFile reimportCsv = new MockMultipartFile("file", "roundtrip.csv", "text/csv", csvRes.getResponse().getContentAsByteArray());
        mockMvc.perform(multipart("/api/marks/upload-preview").file(reimportCsv).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.errorCount").value(0));

        MvcResult xlsxRes = mockMvc.perform(get("/api/marks/export/xlsx").param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andReturn();
        MockMultipartFile reimportXlsx = new MockMultipartFile("file", "roundtrip.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxRes.getResponse().getContentAsByteArray());
        mockMvc.perform(multipart("/api/marks/upload-preview").file(reimportXlsx).param("sectionId", "1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.errorCount").value(0));

        // 8. Cross-owner 404 & Student 403
        mockMvc.perform(get("/api/marks/entry").param("sectionId", "3")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/marks/confirm-save")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"rows\":[]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void fr05StudentTicketUploadRoutesToFacultyAndRejectsExecutables() throws Exception {
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");
        MockMultipartFile pdf = new MockMultipartFile("file", "support.pdf", "application/pdf", "%PDF-1.4\nSynthetic support document".getBytes(StandardCharsets.US_ASCII));
        MvcResult created = mockMvc.perform(multipart("/api/tickets").file(pdf)
                        .param("category", "MAKEUP_QUIZ").param("courseCode", "SE 331")
                        .param("subject", "Make-up Quiz request").param("reason", "Synthetic medical absence explanation.")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.assignee.username").value("rahat.azad"))
                .andExpect(jsonPath("$.attachmentPath").isNotEmpty())
                .andReturn();
        long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        MockMultipartFile exe = new MockMultipartFile("file", "payload.exe", "application/octet-stream", new byte[]{'M', 'Z', 0, 1});
        mockMvc.perform(multipart("/api/tickets").file(exe)
                        .param("category", "MAKEUP_QUIZ").param("courseCode", "SE 331")
                        .param("subject", "Unsafe upload").param("reason", "Test executable rejection.")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tickets/" + id).header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.studentRegId").value("241-35-459"));
    }

    @Test
    void fr05CrossStudentTicketAccessIs404AndDecisionRequiresValidStateAndReason() throws Exception {
        String ownerToken = loginToken("241-35-459", "acadex123", "STUDENT");
        MvcResult created = mockMvc.perform(post("/api/tickets").header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"MAKEUP_QUIZ\",\"courseCode\":\"SE 331\",\"subject\":\"Quiz request\",\"reason\":\"Documented absence for quiz.\"}"))
                .andExpect(status().isOk()).andReturn();
        long id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(patch("/api/tickets/" + id + "/decision").header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isForbidden());
        String otherToken = loginToken("241-35-385", "acadex123", "STUDENT");
        mockMvc.perform(get("/api/tickets/" + id).header("Authorization", "Bearer " + otherToken)).andExpect(status().isNotFound());
        String otherFacultyToken = loginToken("imran.mahmud", "acadex123", "FACULTY");
        mockMvc.perform(get("/api/tickets/" + id).header("Authorization", "Bearer " + otherFacultyToken)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/tickets/unassigned").header("Authorization", "Bearer " + otherToken)).andExpect(status().isForbidden());

        String facultyToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        mockMvc.perform(patch("/api/tickets/" + id + "/decision").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/tickets/" + id + "/decision").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_REVIEW\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/tickets/" + id + "/decision").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REJECTED\",\"reason\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/tickets/" + id + "/decision").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REJECTED\",\"reason\":\"Request lacked the required supporting record.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        String adminToken = loginToken("dept.admin", "acadex123", "DEPT_ADMIN");
        mockMvc.perform(get("/api/admin/email-outbox").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].recipientEmail", hasItem("aporajita.459@diu.edu.bd")));
        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + facultyToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].actionType", hasItem("TICKET_DECISION")));
    }

    @Test
    void fr05CounsellingAppointmentOverlappingSlotReturnsConflict() throws Exception {
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");
        long first = createMakeupTicket(studentToken, "First counselling request");
        long second = createMakeupTicket(studentToken, "Second counselling request");
        String facultyToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        String slot = "2026-12-22T10:30:00";
        String firstBody = "{\"ticketId\":" + first + ",\"scheduledAt\":\"" + slot + "\",\"durationMinutes\":30}";
        String secondBody = "{\"ticketId\":" + second + ",\"scheduledAt\":\"2026-12-22T10:45:00\",\"durationMinutes\":30}";
        mockMvc.perform(post("/api/counselling").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content(firstBody)).andExpect(status().isOk());
        mockMvc.perform(post("/api/counselling").header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON).content(secondBody)).andExpect(status().isConflict());
    }

    @Test
    void fr05CounsellingTicketWithoutCourseOrMentorFallsBackToDepartmentAdmin() throws Exception {
        String existingStudentToken = loginToken("241-35-459", "acadex123", "STUDENT");
        mockMvc.perform(post("/api/tickets").header("Authorization", "Bearer " + existingStudentToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"COUNSELLING\",\"subject\":\"Mentor counselling\",\"reason\":\"Synthetic mentor advising request.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignee.username").value("mentor.swe"));
        MvcResult registration = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":\"241-35-998\",\"fullName\":\"Synthetic New Student\",\"email\":\"synthetic.998@diu.edu.bd\",\"password\":\"secret123\",\"batch\":\"Batch 42\",\"section\":\"B2\"}"))
                .andExpect(status().isCreated()).andReturn();
        String token = objectMapper.readTree(registration.getResponse().getContentAsString()).get("token").asText();
        mockMvc.perform(post("/api/tickets").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"COUNSELLING\",\"subject\":\"General counselling\",\"reason\":\"Synthetic advising request.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignee.username").value("dept.admin"));
    }

    @Test
    void fr06AiTaskExtractionEvaluationConfirmOverdueAndRbacWork() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");

        // 1. Overdue filter works and task list excludes Dr. Imran's task (#6)
        MvcResult beforeList = mockMvc.perform(get("/api/tasks").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(6))))
                .andReturn();
        int initialCount = objectMapper.readTree(beforeList.getResponse().getContentAsString()).size();

        mockMvc.perform(get("/api/tasks").param("overdue", "true").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(5)));

        // 2. Extract returns AI-generated draft without mutating faculty_tasks
        MvcResult extractRes = mockMvc.perform(post("/api/tasks/extract")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Urgent: Submit SE 331 OBE audit by next Thursday at 2:00 PM.\",\"referenceDate\":\"2026-11-16\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("AI-generated draft"))
                .andExpect(jsonPath("$[0].courseCode").value("SE 331"))
                .andExpect(jsonPath("$[0].dueDate").value("2026-11-19"))
                .andExpect(jsonPath("$[0].priority").value("URGENT"))
                .andReturn();

        MvcResult afterExtractList = mockMvc.perform(get("/api/tasks").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk()).andReturn();
        assert objectMapper.readTree(afterExtractList.getResponse().getContentAsString()).size() == initialCount;

        // 3. Edit & Confirm saves to faculty_tasks with AI_EXTRACTED, graceful calendar status, and Audit Log
        String extractedTitle = objectMapper.readTree(extractRes.getResponse().getContentAsString()).get(0).get("title").asText();
        mockMvc.perform(post("/api/tasks/confirm")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"syncCalendar\":true,\"tasks\":[{\"title\":\"Edited: " + extractedTitle + "\",\"courseCode\":\"SE 331\",\"priority\":\"HIGH\",\"dueDate\":\"2026-12-19\",\"eventStart\":\"2026-12-19T14:00:00\",\"eventEnd\":\"2026-12-19T15:00:00\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.savedCount").value(1))
                .andExpect(jsonPath("$.calendarSynced").value(false))
                .andExpect(jsonPath("$.calendarMessage", containsString("not configured")))
                .andExpect(jsonPath("$.tasks[0].source").value("AI_EXTRACTED"));

        mockMvc.perform(get("/api/tasks/schedule").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks[*].source", hasItem("AI_EXTRACTED")));

        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].actionType", hasItem("TASK_CONFIRM")));

        // 4. ACADEX_AI_PROVIDER=off fallback degrades cleanly without error
        mockMvc.perform(post("/api/tasks/extract")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Prepare SE 332 makeup quiz paper tomorrow.\",\"referenceDate\":\"2026-12-08\",\"providerOverride\":\"OFF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fallbackUsed").value(true))
                .andExpect(jsonPath("$[0].aiProvider").value("OFF_FALLBACK"))
                .andExpect(jsonPath("$[0].dueDate").value("2026-12-09"));

        // 5. Run 10-notice evaluation dataset (notice_extraction_eval.json) deterministically
        try (var evalStream = getClass().getResourceAsStream("/notice_extraction_eval.json")) {
            JsonNode cases = objectMapper.readTree(evalStream);
            assert cases.size() == 10;
            for (JsonNode c : cases) {
                String body = objectMapper.writeValueAsString(java.util.Map.of(
                        "text", c.get("text").asText(),
                        "referenceDate", c.get("referenceDate").asText()
                ));
                var evalPerform = mockMvc.perform(post("/api/tasks/extract")
                                .header("Authorization", "Bearer " + rahatToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].courseCode").value(c.get("expectedCourse").asText()))
                        .andExpect(jsonPath("$[0].dueDate").value(c.get("expectedDueDate").asText()))
                        .andExpect(jsonPath("$[0].priority").value(c.get("expectedPriority").asText()));
                if (c.has("expectedEventStart")) {
                    evalPerform.andExpect(jsonPath("$[0].eventStart").value(c.get("expectedEventStart").asText()));
                }
            }
        }

        // 6. Cross-faculty 404 on Imran's task (#6) & Student 403
        mockMvc.perform(get("/api/tasks/6").header("Authorization", "Bearer " + rahatToken)).andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/tasks/6").header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/tasks/6").header("Authorization", "Bearer " + rahatToken)).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/tasks").header("Authorization", "Bearer " + studentToken)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/tasks/extract").header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void fr07FacultyAssistantAndRubricWorkbookExportWorkWithOwnershipAndOfflineFallback() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");

        // 1. Cross-faculty 404 on section 3 (SE 333) & Student 403
        mockMvc.perform(post("/api/ai/faculty-assistant")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":3}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/ai/faculty-assistant")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1}"))
                .andExpect(status().isForbidden());

        // 2. Assistant returns advisory AI-generated draft without mutating marks/alerts
        MvcResult beforeAnalytics = mockMvc.perform(get("/api/analytics/sections/1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk()).andReturn();
        double beforeAvg = objectMapper.readTree(beforeAnalytics.getResponse().getContentAsString())
                .get("classAveragePreFinalPct").asDouble();

        mockMvc.perform(post("/api/ai/faculty-assistant")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"question\":\"Who needs pre-final advising?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("AI-generated draft"))
                .andExpect(jsonPath("$.disclaimer", containsString("does not compute grades")))
                .andExpect(jsonPath("$.insights", hasSize(greaterThanOrEqualTo(2))));

        // Offline fallback (ACADEX_AI_PROVIDER=off)
        mockMvc.perform(post("/api/assistant/insights")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"providerOverride\":\"OFF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.aiProvider").value("OFF_FALLBACK"));

        MvcResult afterAnalytics = mockMvc.perform(get("/api/analytics/sections/1")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk()).andReturn();
        assert objectMapper.readTree(afterAnalytics.getResponse().getContentAsString())
                .get("classAveragePreFinalPct").asDouble() == beforeAvg;

        // 3. Rubric draft generation, weight-sum validation (400), save, cross-faculty 404, & Excel export with SUM formula
        mockMvc.perform(post("/api/rubrics/generate")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topic\":\"Capstone Final Review\",\"assessmentType\":\"PRESENTATION\",\"maxMarks\":10,\"notes\":\"CO3\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("AI-generated draft"))
                .andExpect(jsonPath("$.criteria", hasSize(4)));

        // Sum mismatch rejected (6 != 10)
        mockMvc.perform(post("/api/rubrics")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"title\":\"Bad Sum\",\"assessmentType\":\"PRESENTATION\",\"maxMarks\":10,\"criteria\":[{\"criterion\":\"Design\",\"maxMarks\":6}]}"))
                .andExpect(status().isBadRequest());

        MvcResult savedRubric = mockMvc.perform(post("/api/rubrics")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionId\":1,\"title\":\"Capstone Defense Verified Rubric\",\"assessmentType\":\"PRESENTATION\",\"maxMarks\":10,\"source\":\"AI_DRAFT\",\"criteria\":["
                                + "{\"criterion\":\"Architecture\",\"description\":\"Clean layers\",\"coTag\":\"CO3\",\"maxMarks\":6},"
                                + "{\"criterion\":\"Testing\",\"description\":\"JUnit coverage\",\"coTag\":\"CO4\",\"maxMarks\":4}"
                                + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Capstone Defense Verified Rubric"))
                .andReturn();
        long rubricId = objectMapper.readTree(savedRubric.getResponse().getContentAsString()).get("id").asLong();

        // Cross-faculty export 404 on Imran's seeded rubric #3
        mockMvc.perform(get("/api/rubrics/3/export.xlsx").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound());

        MvcResult xlsxRes = mockMvc.perform(get("/api/rubrics/" + rubricId + "/export.xlsx")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".xlsx")))
                .andReturn();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsxRes.getResponse().getContentAsByteArray()))) {
            assert wb.getNumberOfSheets() == 2;
            String formula = wb.getSheet("Student Evaluation").getRow(3).getCell(4).getCellFormula();
            assert formula != null && formula.startsWith("SUM(");
        }

        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].actionType", hasItems("ASSISTANT_INSIGHTS", "RUBRIC_SAVE", "RUBRIC_EXPORT_XLSX")));
    }

    @Test
    void fr08RecommendationDraftVerifiedDataApprovalExportAndVerificationWork() throws Exception {
        String rahatToken = loginToken("rahat.azad", "acadex123", "FACULTY");
        String studentToken = loginToken("241-35-459", "acadex123", "STUDENT");

        // 1. Cross-faculty 404 on Imran's student (241-35-105) and Imran's letter (#3); Student gets 403
        mockMvc.perform(post("/api/recommendations/draft")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentRegId\":\"241-35-105\",\"purpose\":\"INTERNSHIP\",\"targetInstitution\":\"KTH\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/recommendations/3").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/recommendations").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 2. Draft uses verified data without fabricating grades (test 241-35-107 incomplete student) & OFF fallback
        mockMvc.perform(post("/api/recommendations/draft")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentRegId\":\"241-35-107\",\"purpose\":\"INTERNSHIP\",\"targetInstitution\":\"DIU Lab\",\"providerOverride\":\"OFF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("AI-generated draft"))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.draftText", containsString("assessments/marks pending")))
                .andExpect(jsonPath("$.draftText", not(containsString("4.00"))));

        MvcResult draftRes = mockMvc.perform(post("/api/recommendations/draft")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentRegId\":\"241-35-459\",\"sectionId\":1,\"purpose\":\"RESEARCH\",\"targetInstitution\":\"ETH Zurich\",\"programName\":\"Software Systems Lab\",\"highlightsNotes\":\"Led microservice testing.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("AI-generated draft"))
                .andExpect(jsonPath("$.draftText", containsString("SE 331")))
                .andReturn();
        String draftText = objectMapper.readTree(draftRes.getResponse().getContentAsString()).get("draftText").asText();

        // 3. Save draft, block blank approval (400), approve with edited finalText, verify code & PDF export & Audit Log
        MvcResult savedDraft = mockMvc.perform(post("/api/recommendations")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "studentRegId", "241-35-459",
                                "sectionId", 1,
                                "purpose", "RESEARCH",
                                "targetInstitution", "ETH Zurich",
                                "programName", "Software Systems Lab",
                                "highlightsNotes", "Led microservice testing.",
                                "draftText", draftText,
                                "finalText", draftText
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long letterId = objectMapper.readTree(savedDraft.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/recommendations/" + letterId + "/approve")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"finalText\":\"   \"}"))
                .andExpect(status().isBadRequest());

        MvcResult approvedRes = mockMvc.perform(post("/api/recommendations/" + letterId + "/approve")
                        .header("Authorization", "Bearer " + rahatToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("finalText", draftText + "\n\nReviewed & Approved by Rahat Uddin Azad."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.verificationCode", startsWith("REC-DIU-")))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                .andReturn();
        String verificationCode = objectMapper.readTree(approvedRes.getResponse().getContentAsString()).get("verificationCode").asText();

        // Public verification confirms authenticity without leaking private email/remarks
        mockMvc.perform(get("/api/recommendations/verify/" + verificationCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.recipientInstitution").value("ETH Zurich"))
                .andExpect(jsonPath("$.studentEmail").doesNotExist());

        // Export returns non-empty PDF
        MvcResult pdfRes = mockMvc.perform(get("/api/recommendations/" + letterId + "/export")
                        .header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        assert pdfRes.getResponse().getContentAsByteArray().length > 500;

        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + rahatToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].actionType", hasItems("LETTER_APPROVE", "LETTER_EXPORT")));
    }

    private long createMakeupTicket(String token, String subject) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/tickets").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"MAKEUP_QUIZ\",\"courseCode\":\"SE 331\",\"subject\":\"" + subject + "\",\"reason\":\"Synthetic counselling request.\"}"))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }
}
