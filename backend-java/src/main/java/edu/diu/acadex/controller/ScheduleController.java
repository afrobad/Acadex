package edu.diu.acadex.controller;

import edu.diu.acadex.entity.ScheduleSlot;
import edu.diu.acadex.repository.ScheduleSlotRepository;
import edu.diu.acadex.service.AuditService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/schedule")
public class ScheduleController {

    private final ScheduleSlotRepository scheduleRepository;
    private final AuditService auditService;

    public ScheduleController(ScheduleSlotRepository scheduleRepository, AuditService auditService) {
        this.scheduleRepository = scheduleRepository;
        this.auditService = auditService;
    }

    @GetMapping
    public List<ScheduleSlot> listSchedule(@RequestParam(required = false) String day) {
        if (day != null && !day.isBlank() && !"ALL".equalsIgnoreCase(day)) {
            return scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(day);
        }
        return scheduleRepository.findAllByOrderByDayOfWeekAscStartTimeAsc();
    }

    @GetMapping("/free-slots")
    public Map<String, Object> findFreeSlots(@RequestParam(defaultValue = "SUNDAY") String day) {
        List<ScheduleSlot> booked = scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(day);
        List<String> windows = List.of("08:30-10:00", "10:00-11:30", "11:30-13:00", "13:00-14:30", "14:30-16:00", "16:00-17:30");
        List<String> free = new ArrayList<>();
        for (String w : windows) {
            String[] p = w.split("-");
            boolean conflict = booked.stream().anyMatch(s -> overlaps(p[0], p[1], s.getStartTime(), s.getEndTime()));
            if (!conflict) free.add(w);
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("day", day.toUpperCase());
        res.put("freeSlots", free);
        res.put("bookedCount", booked.size());
        return res;
    }

    @PostMapping
    public ScheduleSlot createSlot(@RequestBody ScheduleSlot slot) {
        slot.setDayOfWeek(slot.getDayOfWeek().toUpperCase());
        List<ScheduleSlot> existing = scheduleRepository.findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(slot.getDayOfWeek());
        boolean conflict = existing.stream().anyMatch(s -> overlaps(slot.getStartTime(), slot.getEndTime(), s.getStartTime(), s.getEndTime()));
        if (conflict) {
            throw new IllegalArgumentException("Time conflict on " + slot.getDayOfWeek() + " between " + slot.getStartTime() + " and " + slot.getEndTime());
        }
        ScheduleSlot saved = scheduleRepository.save(slot);
        auditService.record("Rahat Uddin Azad", "SCHEDULE_ADD", "SCHEDULE_SLOT", String.valueOf(saved.getId()),
                "Added " + saved.getTitle() + " on " + saved.getDayOfWeek() + " " + saved.getStartTime() + "-" + saved.getEndTime());
        return saved;
    }

    @DeleteMapping("/{id}")
    public void deleteSlot(@PathVariable Long id) {
        scheduleRepository.deleteById(id);
        auditService.record("Rahat Uddin Azad", "SCHEDULE_DELETE", "SCHEDULE_SLOT", String.valueOf(id),
                "Removed schedule slot #" + id);
    }

    private boolean overlaps(String s1, String e1, String s2, String e2) {
        return toMin(s1) < toMin(e2) && toMin(s2) < toMin(e1);
    }

    private int toMin(String t) {
        String[] p = t.split(":");
        return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
    }
}
