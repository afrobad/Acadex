package edu.diu.acadex.repository;

import edu.diu.acadex.entity.ScheduleSlot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduleSlotRepository extends JpaRepository<ScheduleSlot, Long> {
    List<ScheduleSlot> findByDayOfWeekIgnoreCaseOrderByStartTimeAsc(String dayOfWeek);
    List<ScheduleSlot> findAllByOrderByDayOfWeekAscStartTimeAsc();
}
