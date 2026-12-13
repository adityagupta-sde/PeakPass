package com.peakpass.security;

import com.peakpass.config.AdminBootstrapProperties;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private UserRepository userRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Test
    void bootstrap_createsSingleAdminWhenEnabledAndNoneExists() {
        AdminBootstrapProperties props = new AdminBootstrapProperties();
        props.setEnabled(true);
        props.setEmail("admin@peakpass.local");
        props.setPassword("StrongAdminPass123!");
        props.setFullName("PeakPass Admin");

        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@peakpass.local")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder);
        runner.bootstrapAdminIfConfigured();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals(UserRole.ADMIN, captor.getValue().getRole());
        assertTrue(captor.getValue().isEmailVerified());
        assertTrue(passwordEncoder.matches("StrongAdminPass123!", captor.getValue().getPasswordHash()));
    }

    @Test
    void bootstrap_skipsWhenDisabled() {
        AdminBootstrapProperties props = new AdminBootstrapProperties();
        props.setEnabled(false);
        props.setEmail("admin@peakpass.local");
        props.setPassword("StrongAdminPass123!");

        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder);
        runner.bootstrapAdminIfConfigured();

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByEmailIgnoreCase(any());
    }

    @Test
    void bootstrap_permanentlySkipsWhenAnAdminAlreadyExists() {
        AdminBootstrapProperties props = new AdminBootstrapProperties();
        props.setEnabled(true);
        props.setEmail("second-admin@peakpass.local");
        props.setPassword("AnotherPass123!");

        when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(true);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder);
        runner.bootstrapAdminIfConfigured();

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByEmailIgnoreCase(any());
    }
}
