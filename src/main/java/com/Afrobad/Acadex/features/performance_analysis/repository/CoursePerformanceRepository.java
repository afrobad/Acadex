package com.Afrobad.Acadex.features.performance_analysis.repository;

import com.Afrobad.Acadex.features.performance_analysis.entity.CoursePerformance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface CoursePerformanceRepository extends JpaRepository<CoursePerformance, Long> {

    @Query("select p from CoursePerformance p join fetch p.studentCourse sc where sc.id in :ids")
    List<CoursePerformance> findByEnrollmentIds(@Param("ids") Collection<Long> ids);
}
