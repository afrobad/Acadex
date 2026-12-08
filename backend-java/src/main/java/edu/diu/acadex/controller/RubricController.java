package edu.diu.acadex.controller;

import edu.diu.acadex.service.RubricService;
import edu.diu.acadex.service.RubricService.SaveRubricRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class RubricController {

    private final RubricService rubricService;

    public RubricController(RubricService rubricService) {
        this.rubricService = rubricService;
    }

    @PostMapping({"/ai/faculty-assistant", "/assistant/insights"})
    public Map<String, Object> facultyAssistant(@RequestBody Map<String, Object> body) {
        Long sectionId = body.get("sectionId") instanceof Number n ? n.longValue() : null;
        String question = body.get("question") != null ? body.get("question").toString() : null;
        String providerOverride = body.get("providerOverride") != null ? body.get("providerOverride").toString() : null;
        return rubricService.generateFacultyAssistantInsights(sectionId, question, providerOverride);
    }

    @PostMapping("/rubrics/generate")
    public Map<String, Object> generateRubric(@RequestBody Map<String, Object> body) {
        String topic = body.get("topic") != null ? body.get("topic").toString() : "";
        String assessmentType = body.get("assessmentType") != null ? body.get("assessmentType").toString() : "RUBRIC";
        double maxMarks = body.get("maxMarks") instanceof Number n ? n.doubleValue() : 25.0;
        String notes = body.get("notes") != null ? body.get("notes").toString() : "";
        String providerOverride = body.get("providerOverride") != null ? body.get("providerOverride").toString() : null;
        return rubricService.generateRubricDraft(topic, assessmentType, maxMarks, notes, providerOverride);
    }

    @GetMapping("/rubrics")
    public List<Map<String, Object>> listRubrics() {
        return rubricService.listOwnedRubrics();
    }

    @PostMapping("/rubrics")
    public Map<String, Object> saveRubric(@RequestBody SaveRubricRequest req) {
        return rubricService.saveRubric(req);
    }

    @GetMapping("/rubrics/{id}/export.xlsx")
    public ResponseEntity<byte[]> exportRubricXlsx(@PathVariable Long id) {
        byte[] bytes = rubricService.exportRubricWorkbook(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename("acadex-rubric-" + id + ".xlsx").build());
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
