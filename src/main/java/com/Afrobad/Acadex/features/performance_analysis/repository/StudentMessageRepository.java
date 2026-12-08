package com.Afrobad.Acadex.features.performance_analysis.repository;

import com.Afrobad.Acadex.features.performance_analysis.entity.StudentMessage;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentMessageRepository extends JpaRepository<StudentMessage, Long> {
}
