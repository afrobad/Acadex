package com.Afrobad.Acadex.features.course_registration.dto;

import java.util.List;

public record EnrollmentRequest(
        String academicYear,
        String semester,
        String section,
        String labSection,
        List<String> courseCodes
) {}
