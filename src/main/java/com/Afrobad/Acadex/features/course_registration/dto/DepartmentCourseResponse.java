package com.Afrobad.Acadex.features.course_registration.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * One department course evaluated against one student.
 * status: COMPLETED | FAILED | INCOMPLETE | NOT_COMPLETED
 */
public record DepartmentCourseResponse(
        String courseCode,
        String courseName,
        BigDecimal credits,
        List<String> prerequisites,
        List<String> missingPrerequisites,
        String status,
        boolean regularOffering,
        boolean mandatoryRetake,
        boolean canAdd
) {}
