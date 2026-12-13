package com.peakpass.security;

import com.peakpass.config.AdminBootstrapProperties;
import com.peakpass.entity.User;
import com.peakpass.enums.UserRole;
import com.peakpass.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner {

    private final AdminBootstrapProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrapAdminIfConfigured() {
        if (userRepository.existsByRole(UserRole.ADMIN)) {
            log.info("[Security] Single admin account already exists; one-time admin bootstrap is disabled.");
            return;
        }

        if (!properties.isEnabled()) {
            log.info("[Security] Admin bootstrap is disabled (ADMIN_SETUP_ENABLED=false).");
            return;
        }

        if (properties.getEmail() == null || properties.getEmail().isBlank()
                || properties.getPassword() == null || properties.getPassword().isBlank()) {
            log.warn("[Security] ADMIN_SETUP_ENABLED=true but ADMIN_EMAIL or ADMIN_PASSWORD is not configured.");
            return;
        }

        if (properties.getPassword().length() < 8) {
            log.warn("[Security] Admin bootstrap skipped: ADMIN_PASSWORD must be at least 8 characters.");
            return;
        }

        String requiredSecret = properties.getSetupSecret();
        if (requiredSecret != null && !requiredSecret.isBlank()) {
            String provided = properties.getProvidedSetupSecret();
            if (provided == null || !MessageDigest.isEqual(
                    requiredSecret.getBytes(StandardCharsets.UTF_8),
                    provided.getBytes(StandardCharsets.UTF_8))) {
                log.warn("[Security] Admin bootstrap skipped: setup secret missing or invalid.");
                return;
            }
        }

        String normalizedEmail = properties.getEmail().trim().toLowerCase();
        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresentOrElse(
                existing -> {
                    existing.setRole(UserRole.ADMIN);
                    existing.setActive(true);
                    existing.setEmailVerified(true);
                    existing.setPasswordHash(passwordEncoder.encode(properties.getPassword()));
                    userRepository.save(existing);
                    log.info("[Security] One-time admin bootstrap configured initial ADMIN account.");
                },
                () -> {
                    User admin = User.builder()
                            .fullName(properties.getFullName())
                            .email(normalizedEmail)
                            .passwordHash(passwordEncoder.encode(properties.getPassword()))
                            .role(UserRole.ADMIN)
                            .active(true)
                            .emailVerified(true)
                            .phoneVerified(false)
                            .build();
                    userRepository.save(admin);
                    log.info("[Security] One-time admin bootstrap created initial ADMIN account.");
                }
        );
    }
}
