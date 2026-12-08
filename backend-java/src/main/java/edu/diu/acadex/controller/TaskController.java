package edu.diu.acadex.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.diu.acadex.entity.FacultyTask;
import edu.diu.acadex.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService taskService;
    private final ObjectMapper objectMapper;

    public TaskController(TaskService taskService, ObjectMapper objectMapper) {
        this.taskService = taskService;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public List<FacultyTask> listTasks(@RequestParam(required = false) String status,
                                       @RequestParam(required = false) String priority,
                                       @RequestParam(required = false) Boolean overdue) {
        return taskService.listTasks(status, priority, overdue);
    }

    @GetMapping("/{id}")
    public FacultyTask getTask(@PathVariable Long id) {
        return taskService.getOwnedTask(id);
    }

    @GetMapping("/schedule")
    public Map<String, Object> getScheduleFeed() {
        return taskService.getScheduleFeed();
    }

    @PostMapping
    public FacultyTask createTask(@RequestBody FacultyTask task) {
        return taskService.createManualTask(task);
    }

    @PostMapping("/extract")
    public List<Map<String, Object>> extractFromNotice(@RequestBody Map<String, Object> body) {
        String text = body.get("text") != null ? body.get("text").toString() : "";
        String courseCode = body.get("courseCode") != null ? body.get("courseCode").toString() : null;
        Long sectionId = body.get("sectionId") instanceof Number n ? n.longValue() : null;
        LocalDate referenceDate = body.get("referenceDate") != null && !body.get("referenceDate").toString().isBlank()
                ? LocalDate.parse(body.get("referenceDate").toString().trim())
                : null;
        String providerOverride = body.get("providerOverride") != null ? body.get("providerOverride").toString() : null;
        return taskService.extractFromNotice(text, courseCode, sectionId, referenceDate, providerOverride);
    }

    @PostMapping("/confirm")
    public Map<String, Object> confirmTasks(@RequestBody JsonNode payload) {
        boolean syncCalendar = true;
        List<FacultyTask> items;
        if (payload.isArray()) {
            items = objectMapper.convertValue(payload, new TypeReference<>() {});
        } else {
            JsonNode tasksNode = payload.get("tasks");
            items = tasksNode != null && tasksNode.isArray()
                    ? objectMapper.convertValue(tasksNode, new TypeReference<>() {})
                    : List.of();
            if (payload.has("syncCalendar")) {
                syncCalendar = payload.get("syncCalendar").asBoolean(true);
            }
        }
        return taskService.confirmExtractedTasks(items, syncCalendar);
    }

    @PostMapping({"/confirm-batch", "/batch"})
    @SuppressWarnings("unchecked")
    public List<FacultyTask> confirmBatch(@RequestBody List<FacultyTask> tasks) {
        Map<String, Object> res = taskService.confirmExtractedTasks(tasks, false);
        return (List<FacultyTask>) res.get("tasks");
    }

    @PutMapping("/{id}")
    public FacultyTask updateTask(@PathVariable Long id, @RequestBody FacultyTask payload) {
        return taskService.updateTaskFull(id, payload);
    }

    @PatchMapping({"/{id}", "/{id}/status"})
    public FacultyTask updateTaskStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return taskService.patchTask(id, body);
    }

    @DeleteMapping("/{id}")
    public void deleteTask(@PathVariable Long id) {
        taskService.deleteTask(id);
    }
}
