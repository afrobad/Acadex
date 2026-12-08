package com.Afrobad.Acadex.features.course_registration.dto;

/** Seats taken in a section (name == section) or a lab section (name == lab, section == its parent). */
public record SlotResponse(
        String section,
        String name,
        int filled,
        int capacity
) {}
