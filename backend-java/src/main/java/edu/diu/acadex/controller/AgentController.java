package edu.diu.acadex.controller;

import edu.diu.acadex.entity.ChatMessage;
import edu.diu.acadex.entity.ChatSession;
import edu.diu.acadex.service.AgentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AgentController {

    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    // --- FR-07 Chat Sessions & Context-Aware AI Chatbot ---

    @GetMapping("/chat/sessions")
    public List<ChatSession> listSessions() {
        return agentService.listSessions();
    }

    @PostMapping("/chat/sessions")
    public ChatSession createSession(@RequestBody(required = false) Map<String, String> body) {
        String title = body != null ? body.get("title") : null;
        String courseCode = body != null ? body.get("courseCode") : null;
        return agentService.createSession(title, courseCode);
    }

    @DeleteMapping("/chat/sessions/{id}")
    public Map<String, String> deleteSession(@PathVariable String id) {
        agentService.deleteSession(id);
        return Map.of("status", "deleted");
    }

    @GetMapping("/chat/sessions/{id}/messages")
    public List<ChatMessage> getSessionMessages(@PathVariable String id) {
        return agentService.getHistory(id);
    }

    @PostMapping({"/chat/send", "/agent/command"})
    public Map<String, Object> sendMessage(@RequestBody CommandRequest req) {
        String text = (req.message() != null && !req.message().isBlank()) ? req.message() : req.prompt();
        return agentService.processCommand(text, req.sessionId(), req.courseCode());
    }

    @PostMapping({"/chat/confirm", "/agent/confirm"})
    public Map<String, Object> confirmAction(@RequestBody ConfirmRequest req) {
        return agentService.confirmAction(req.payload(), req.sessionId());
    }

    @GetMapping("/agent/history")
    public List<ChatMessage> getHistory(@RequestParam(defaultValue = "default-workspace") String sessionId) {
        return agentService.getHistory(sessionId);
    }

    @DeleteMapping("/agent/history")
    public Map<String, String> clearHistory(@RequestParam(defaultValue = "default-workspace") String sessionId) {
        agentService.clearHistory(sessionId);
        return Map.of("status", "cleared");
    }

    public record CommandRequest(String prompt, String message, String sessionId, String courseCode) {}
    public record ConfirmRequest(Map<String, Object> payload, String sessionId) {}
}
