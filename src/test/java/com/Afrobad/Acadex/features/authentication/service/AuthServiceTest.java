package com.Afrobad.Acadex.features.authentication.service;

import com.Afrobad.Acadex.features.authentication.dto.LoginRequest;
import com.Afrobad.Acadex.features.authentication.dto.LoginResponse;
import com.Afrobad.Acadex.features.authentication.entity.Faculty;
import com.Afrobad.Acadex.features.authentication.enums.Role;
import com.Afrobad.Acadex.features.authentication.repository.FacultyRepository;
import com.Afrobad.Acadex.security.jwt.JwtService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private FacultyRepository facultyRepository;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void loginUsesEmailAndAuthenticatesWithStoredEmployeeId() {
        Faculty faculty = Faculty.builder()
                .id(12L)
                .employeeId("FAC-12")
                .fullName("Faculty Member")
                .email("faculty@example.edu")
                .role(Role.FACULTY)
                .enabled(true)
                .build();
        when(facultyRepository.findByEmailIgnoreCase("faculty@example.edu"))
                .thenReturn(Optional.of(faculty));
        when(jwtService.generateToken("FAC-12")).thenReturn("signed-token");
        when(jwtService.getExpiration()).thenReturn(3600L);

        LoginResponse response = authService.login(
                new LoginRequest(" Faculty@Example.edu ", "secret")
        );

        ArgumentCaptor<UsernamePasswordAuthenticationToken> credentials =
                ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
        verify(authenticationManager).authenticate(credentials.capture());
        assertEquals("FAC-12", credentials.getValue().getPrincipal());
        assertEquals("secret", credentials.getValue().getCredentials());
        assertEquals("signed-token", response.getAccessToken());
        assertEquals("FAC-12", response.getEmployeeId());
    }

    @Test
    void loginRejectsUnknownEmailBeforePasswordAuthentication() {
        when(facultyRepository.findByEmailIgnoreCase("unknown@example.edu"))
                .thenReturn(Optional.empty());

        assertThrows(
                org.springframework.security.authentication.BadCredentialsException.class,
                () -> authService.login(new LoginRequest("unknown@example.edu", "secret"))
        );
        verifyNoInteractions(authenticationManager, jwtService);
    }
}
