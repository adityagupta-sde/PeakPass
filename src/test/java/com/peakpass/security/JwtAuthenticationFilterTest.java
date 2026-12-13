package com.peakpass.security;

import com.peakpass.config.JwtProperties;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.repository.UserRepository;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private UserRepository userRepository;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doFilterInternal_usesLiveDatabaseRoleWhenPromotedFromUserToHost() throws Exception {
        JwtProperties props = new JwtProperties();
        props.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        props.setExpirationMs(3_600_000L);
        JwtService jwtService = new JwtService(props);

        User userTokenSubject = User.builder()
                .id(25L)
                .fullName("Aditya")
                .email("aditya@example.com")
                .role(UserRole.USER)
                .active(true)
                .build();
        String staleUserJwt = jwtService.generateToken(userTokenSubject).token();

        User promotedHostInDb = User.builder()
                .id(25L)
                .fullName("Aditya")
                .email("aditya@example.com")
                .role(UserRole.HOST)
                .active(true)
                .build();
        when(userRepository.findById(25L)).thenReturn(Optional.of(promotedHostInDb));

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userRepository);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/host/dashboard");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + staleUserJwt);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, mock(FilterChain.class));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_HOST")));
        PeakPassUserPrincipal principal = (PeakPassUserPrincipal) auth.getPrincipal();
        assertEquals(UserRole.HOST, principal.role());
    }

    @Test
    void doFilterInternal_clearsContextForSuspendedUser() throws Exception {
        JwtProperties props = new JwtProperties();
        props.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        props.setExpirationMs(3_600_000L);
        JwtService jwtService = new JwtService(props);

        User user = User.builder().id(9L).fullName("X").email("x@example.com").role(UserRole.HOST).active(true).build();
        String jwt = jwtService.generateToken(user).token();

        User suspended = User.builder().id(9L).fullName("X").email("x@example.com").role(UserRole.HOST).active(false).build();
        when(userRepository.findById(9L)).thenReturn(Optional.of(suspended));

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userRepository);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/host/dashboard");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jwt);

        filter.doFilter(req, new MockHttpServletResponse(), mock(FilterChain.class));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
