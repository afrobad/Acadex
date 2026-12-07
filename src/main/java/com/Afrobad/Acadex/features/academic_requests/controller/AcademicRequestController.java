package com.Afrobad.Acadex.features.academic_requests.controller;
import com.Afrobad.Acadex.features.academic_requests.dto.*; import com.Afrobad.Acadex.features.academic_requests.service.AcademicRequestService; import jakarta.validation.Valid; import lombok.RequiredArgsConstructor; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*; import org.springframework.web.multipart.MultipartFile; import java.util.List; import java.nio.file.Path; import org.springframework.core.io.FileSystemResource; import org.springframework.core.io.Resource; import org.springframework.http.*;
@RestController @RequiredArgsConstructor
public class AcademicRequestController {
 private final AcademicRequestService service;
 @PostMapping("/api/student/academic-requests") public RequestView create(@Valid @RequestBody RequestPayloads.CreateRequest body){return service.create(body);}
 @GetMapping("/api/student/academic-requests") public List<RequestView> studentRequests(@RequestParam String studentId){return service.forStudent(studentId);}
 @GetMapping("/api/faculty/academic-requests") public List<RequestView> inbox(Authentication a){return service.inbox(a.getName());}
 @PatchMapping("/api/faculty/academic-requests/{id}/review") public RequestView review(@PathVariable Long id,Authentication a,@Valid @RequestBody RequestPayloads.ReviewRequest body){return service.review(id,a.getName(),body);}
 @PostMapping("/api/faculty/academic-requests/{id}/comments") public RequestView comment(@PathVariable Long id,Authentication a,@Valid @RequestBody RequestPayloads.CommentRequest body){return service.addComment(id,a.getName(),body.comment());}
 @PostMapping("/api/student/academic-requests/{id}/attachments") public RequestView attach(@PathVariable Long id,Authentication a,@RequestParam MultipartFile file){return service.attach(id,a.getName(),file);}
 @GetMapping("/api/faculty/academic-requests/{id}/attachments/{attachmentId}") public ResponseEntity<Resource> download(@PathVariable Long id,@PathVariable Long attachmentId,Authentication auth){var file=service.attachment(id,attachmentId,auth.getName());return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.getContentType())).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.getOriginalName()).build().toString()).contentLength(file.getSizeBytes()).body(new FileSystemResource(Path.of(file.getStoragePath())));}
 @GetMapping("/api/faculty/counselling-appointments") public List<AppointmentView> facultyAppointments(Authentication a){return service.facultyAppointments(a.getName());}
 @GetMapping("/api/student/counselling-appointments") public List<AppointmentView> studentAppointments(@RequestParam String studentId){return service.studentAppointments(studentId);}
 @PostMapping("/api/faculty/counselling-appointments") public AppointmentView schedule(Authentication a,@Valid @RequestBody RequestPayloads.AppointmentRequest body){return service.schedule(a.getName(),body);}
 @PatchMapping("/api/faculty/counselling-appointments/{id}") public AppointmentView appointmentStatus(@PathVariable Long id,Authentication a,@Valid @RequestBody RequestPayloads.AppointmentStatus body){return service.appointmentStatus(id,a.getName(),body.status());}
}
