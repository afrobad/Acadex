package com.Afrobad.Acadex.features.course_registration.dto;

import java.util.List;

/** Courses already registered (ENROLLED) for the requested term. */
public record EnrollmentStateResponse(
        List<String> courseCodes,
        String section,
        String labSection
) {}
