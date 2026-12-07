package com.Afrobad.Acadex.features.academic_requests.dto;
import jakarta.validation.constraints.*; import java.time.LocalDateTime;
public final class RequestPayloads { private RequestPayloads(){}
 public record CreateRequest(@NotBlank String studentId,@NotBlank @Size(max=160) String subject,@NotBlank @Size(max=40) String category,@NotBlank @Size(max=10000) String description){}
 public record ReviewRequest(@NotNull Boolean approved,@NotBlank @Size(max=4000) String comment){}
 public record CommentRequest(@NotBlank @Size(max=4000) String comment){}
 public record AppointmentRequest(@NotBlank String studentId,Long requestId,@NotNull @Future LocalDateTime startsAt,@NotBlank @Size(max=120) String location,String notes){}
 public record AppointmentStatus(@NotBlank String status){}
}
