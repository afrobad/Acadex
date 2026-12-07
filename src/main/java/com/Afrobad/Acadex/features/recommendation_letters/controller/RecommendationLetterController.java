package com.Afrobad.Acadex.features.recommendation_letters.controller;
import com.Afrobad.Acadex.features.recommendation_letters.dto.*; import com.Afrobad.Acadex.features.recommendation_letters.service.RecommendationLetterService; import jakarta.validation.Valid; import lombok.RequiredArgsConstructor; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*; import java.util.List;
@RestController @RequestMapping("/api/faculty/recommendation-letters") @RequiredArgsConstructor
public class RecommendationLetterController {
 private final RecommendationLetterService service;
 @GetMapping("/students/{studentId}") public StudentAcademicContext context(@PathVariable String studentId){return service.context(studentId);}
 @PostMapping("/students/{studentId}/achievements") public StudentAcademicContext.AchievementRecord achievement(@PathVariable String studentId,@Valid @RequestBody LetterPayloads.Achievement body){return service.addAchievement(studentId,body);}
 @PostMapping("/students/{studentId}/drafts") public LetterView generate(@PathVariable String studentId,Authentication auth,@Valid @RequestBody LetterPayloads.Generate body){return service.generate(auth.getName(),studentId,body);}
 @GetMapping public List<LetterView> list(Authentication auth){return service.list(auth.getName());}
 @PutMapping("/{id}") public LetterView edit(@PathVariable Long id,Authentication auth,@Valid @RequestBody LetterPayloads.Edit body){return service.edit(id,auth.getName(),body);}
 @PostMapping("/{id}/review") public LetterView review(@PathVariable Long id,Authentication auth,@Valid @RequestBody LetterPayloads.Edit body){return service.review(id,auth.getName(),body);}
 @GetMapping("/{id}/export") public LetterView export(@PathVariable Long id,Authentication auth){return service.getForExport(id,auth.getName());}
}
