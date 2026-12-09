package com.Afrobad.Acadex.security.config;

import com.Afrobad.Acadex.features.performance_analysis.controller.PerformanceController;
import com.Afrobad.Acadex.features.performance_analysis.service.PerformanceService;
import com.Afrobad.Acadex.features.performance_analysis.service.StudentMessageService;
import com.Afrobad.Acadex.security.jwt.JwtService;
import com.Afrobad.Acadex.security.user.CustomUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PerformanceController.class)
@Import(SecurityConfig.class)
class FacultyApiAuthorizationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PerformanceService performanceService;

    @MockitoBean
    private StudentMessageService studentMessageService;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @MockitoBean
    private JwtService jwtService;

    @Test
    void unauthenticatedWarningRequestReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/faculty/performance/early-warnings"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "FACULTY")
    void facultyCanAccessWarningEndpoint() throws Exception {
        when(performanceService.earlyWarnings("2026", "Fall")).thenReturn(List.of());

        mockMvc.perform(get("/api/faculty/performance/early-warnings")
                        .param("academicYear", "2026")
                        .param("semester", "Fall"))
                .andExpect(status().isOk());
    }
}
