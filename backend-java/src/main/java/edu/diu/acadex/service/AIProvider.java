package edu.diu.acadex.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Provider abstraction for advisory AI extractions (never authoritative grading/policy math).
 */
public interface AIProvider {
    String providerId();

    List<Map<String, Object>> extractTasks(String sanitizedNoticeText,
                                           String courseContext,
                                           Long sectionId,
                                           LocalDate referenceDate);
}
