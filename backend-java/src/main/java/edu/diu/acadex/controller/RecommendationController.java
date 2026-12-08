package edu.diu.acadex.controller;

import edu.diu.acadex.entity.RecommendationLetter;
import edu.diu.acadex.service.RecommendationService;
import edu.diu.acadex.service.RecommendationService.DraftRequest;
import edu.diu.acadex.service.RecommendationService.ExportPayload;
import edu.diu.acadex.service.RecommendationService.SaveLetterRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @GetMapping
    public List<RecommendationLetter> listLetters(@RequestParam(required = false) String status) {
        return recommendationService.listOwnedLetters(status);
    }

    @GetMapping("/{id}")
    public RecommendationLetter getLetter(@PathVariable Long id) {
        return recommendationService.getOwnedLetter(id);
    }

    @PostMapping("/draft")
    public Map<String, Object> generateDraft(@RequestBody DraftRequest req) {
        return recommendationService.generateDraft(req);
    }

    @PostMapping
    public RecommendationLetter createLetter(@RequestBody SaveLetterRequest req) {
        return recommendationService.createOrSaveDraft(req);
    }

    @PostMapping("/generate")
    public RecommendationLetter generateFromLiveMarks(@RequestBody Map<String, String> body) {
        Long studentId = body.containsKey("studentId") && !body.get("studentId").isBlank()
                ? Long.parseLong(body.get("studentId"))
                : null;
        DraftRequest draftReq = new DraftRequest(
                studentId,
                body.get("studentRegId"),
                body.containsKey("sectionId") && !body.get("sectionId").isBlank() ? Long.parseLong(body.get("sectionId")) : null,
                body.getOrDefault("purpose", "HIGHER_STUDY"),
                body.getOrDefault("recipientInstitution", body.getOrDefault("targetInstitution", "University of Waterloo")),
                body.getOrDefault("programName", "M.Sc. in Software Engineering"),
                body.getOrDefault("facultyRemarks", body.getOrDefault("highlights", "")),
                body.get("providerOverride")
        );
        Map<String, Object> draft = recommendationService.generateDraft(draftReq);
        return recommendationService.createOrSaveDraft(new SaveLetterRequest(
                ((Number) draft.get("studentId")).longValue(),
                String.valueOf(draft.get("studentRegId")),
                draft.get("sectionId") instanceof Number n ? n.longValue() : null,
                String.valueOf(draft.get("purpose")),
                String.valueOf(draft.get("targetInstitution")),
                String.valueOf(draft.get("targetInstitution")),
                String.valueOf(draft.get("programName")),
                String.valueOf(draft.get("verifiedAchievements")),
                String.valueOf(draft.get("highlightsNotes")),
                String.valueOf(draft.get("highlightsNotes")),
                String.valueOf(draft.get("draftText")),
                String.valueOf(draft.get("draftText")),
                String.valueOf(draft.get("draftText"))
        ));
    }

    @PatchMapping("/{id}")
    public RecommendationLetter patchLetter(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return recommendationService.updateLetter(id, body);
    }

    @PatchMapping("/{id}/status")
    public RecommendationLetter updateStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return recommendationService.updateLetter(id, body);
    }

    @PostMapping("/{id}/approve")
    public RecommendationLetter approveLetter(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, String> body) {
        String finalText = body != null ? body.getOrDefault("finalText", body.get("letterBody")) : null;
        return recommendationService.approveLetter(id, finalText);
    }

    @GetMapping("/verify/{code}")
    public Map<String, Object> verifyLetter(@PathVariable String code) {
        return recommendationService.verifyByCode(code);
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportLetter(@PathVariable Long id,
                                               @RequestParam(defaultValue = "pdf") String format) {
        ExportPayload payload = recommendationService.exportLetter(id, format);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    @GetMapping({"/{id}/export/pdf", "/{id}/pdf"})
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long id) {
        return exportLetter(id, "pdf");
    }

    @GetMapping("/{id}/export/txt")
    public ResponseEntity<byte[]> exportTxt(@PathVariable Long id) {
        return exportLetter(id, "txt");
    }
}
