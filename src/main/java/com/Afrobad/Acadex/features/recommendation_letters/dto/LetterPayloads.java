package com.Afrobad.Acadex.features.recommendation_letters.dto;
import com.Afrobad.Acadex.features.recommendation_letters.entity.LetterType; import jakarta.validation.constraints.*; import java.time.LocalDate;
public final class LetterPayloads {private LetterPayloads(){}
 public record Generate(@NotNull LetterType type,@NotBlank @Size(max=160) String purpose,@Size(max=2000) String relationship,@Size(max=2000) String emphasis){}
 public record Edit(@NotBlank @Size(max=20000) String content){}
 public record Achievement(@NotBlank @Size(max=160) String title,@NotBlank @Size(max=60) String category,@Size(max=2000) String description,LocalDate achievedOn,@Size(max=160) String awardedBy){}
}
