package edu.diu.acadex.controller;

import edu.diu.acadex.entity.PolicyDocument;
import edu.diu.acadex.repository.PolicyDocumentRepository;
import edu.diu.acadex.service.AgentService;
import edu.diu.acadex.service.AuditService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    private final PolicyDocumentRepository policyRepository;
    private final AgentService agentService;
    private final AuditService auditService;

    public PolicyController(PolicyDocumentRepository policyRepository,
                            AgentService agentService,
                            AuditService auditService) {
        this.policyRepository = policyRepository;
        this.agentService = agentService;
        this.auditService = auditService;
    }

    @GetMapping
    public List<PolicyDocument> listPolicies(@RequestParam(required = false) String q) {
        if (q != null && !q.isBlank()) {
            String query = q.trim();
            return policyRepository.findByTitleContainingIgnoreCaseOrSummaryContainingIgnoreCaseOrContentContainingIgnoreCase(
                    query, query, query);
        }
        return policyRepository.findAllByOrderByDocCodeAsc();
    }

    @PostMapping
    public PolicyDocument createPolicy(@RequestBody PolicyDocument doc) {
        if (doc.getDocCode() == null || doc.getDocCode().isBlank()) {
            doc.setDocCode("DIU-POL-" + String.format("%02d", policyRepository.count() + 1));
        }
        PolicyDocument saved = policyRepository.save(doc);
        auditService.record("Rahat Uddin Azad", "POLICY_CREATE", "POLICY_DOCUMENT", saved.getDocCode(),
                "Added policy document " + saved.getDocCode() + ": " + saved.getTitle());
        return saved;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PolicyDocument uploadPolicyFile(@RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "GENERAL") String category,
                                           @RequestParam(defaultValue = "Fall 2026") String effectiveTerm) throws IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded policy file is empty.");
        }
        String content = new String(file.getBytes(), StandardCharsets.UTF_8).trim();
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "Uploaded_Policy.txt";
        String title = filename.replaceAll("\\.[^.]+$", "").replace("_", " ").replace("-", " ");

        PolicyDocument doc = new PolicyDocument();
        doc.setDocCode("DIU-POL-" + String.format("%02d", policyRepository.count() + 1));
        doc.setTitle(title);
        doc.setCategory(category.toUpperCase());
        doc.setEffectiveTerm(effectiveTerm);
        doc.setSummary(content.length() > 180 ? content.substring(0, 177) + "..." : content);
        doc.setContent(content);
        PolicyDocument saved = policyRepository.save(doc);

        auditService.record("Rahat Uddin Azad", "POLICY_UPLOAD", "POLICY_DOCUMENT", saved.getDocCode(),
                "Uploaded policy document " + saved.getDocCode() + " (" + filename + ")");
        return saved;
    }

    @PostMapping("/ask")
    public Map<String, Object> askPolicyRag(@RequestBody Map<String, String> body) {
        String question = body.getOrDefault("question", "").trim();
        if (question.isBlank()) {
            throw new IllegalArgumentException("Policy question cannot be empty.");
        }
        return agentService.queryPolicyRag(question);
    }

    @PutMapping("/{id}")
    public PolicyDocument updatePolicy(@PathVariable Long id, @RequestBody PolicyDocument payload) {
        PolicyDocument existing = policyRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Policy not found: " + id));
        existing.setTitle(payload.getTitle());
        existing.setCategory(payload.getCategory());
        existing.setEffectiveTerm(payload.getEffectiveTerm());
        existing.setSummary(payload.getSummary());
        existing.setContent(payload.getContent());
        return policyRepository.save(existing);
    }

    @DeleteMapping("/{id}")
    public void deletePolicy(@PathVariable Long id) {
        policyRepository.deleteById(id);
    }
}
