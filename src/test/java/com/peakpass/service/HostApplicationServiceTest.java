package com.peakpass.service;

import com.peakpass.config.JwtProperties;
import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.HostOnboardingResponse;
import com.peakpass.dto.SubmitHostApplicationRequest;
import com.peakpass.entity.HostApplication;
import com.peakpass.entity.User;
import com.peakpass.enums.HostApplicationStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.HostApplicationRepository;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HostApplicationServiceTest {

    @Mock
    private HostApplicationRepository hostApplicationRepository;
    @Mock
    private UserRepository userRepository;

    private JwtService jwtService;
    private HostApplicationService hostApplicationService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("peakpass-test-jwt-secret-key-at-least-32-bytes");
        properties.setExpirationMs(3_600_000L);
        jwtService = new JwtService(properties);
        UserService userService = new UserService(userRepository);
        hostApplicationService = new HostApplicationService(
                hostApplicationRepository, userRepository, jwtService, userService);
    }

    @Test
    void submitApplication_createsPendingApplicationForVerifiedUserWithoutImmediateHostPromotion() {
        User user = User.builder()
                .id(5L)
                .fullName("Riya Sharma")
                .email("riya@peakpass.local")
                .phone(null)
                .role(UserRole.USER)
                .active(true)
                .emailVerified(true)
                .phoneVerified(false)
                .build();

        SubmitHostApplicationRequest req = new SubmitHostApplicationRequest(
                "Riya Sharma",
                "Riya Live Events",
                "riya@peakpass.local",
                "+91 9876543210",
                "https://riyalive.example",
                "/api/uploads/images/logo-1",
                "Organizing indie concerts in Pune."
        );

        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(hostApplicationRepository.existsByUserIdAndStatus(5L, HostApplicationStatus.PENDING)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(hostApplicationRepository.save(any(HostApplication.class))).thenAnswer(inv -> {
            HostApplication saved = inv.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        HostOnboardingResponse response = hostApplicationService.submitApplication(5L, req);

        assertNull(response.auth());
        assertEquals(UserRole.USER, user.getRole());
        assertEquals("+91 9876543210", user.getPhone());
        assertFalse(user.isPhoneVerified());
        assertEquals(11L, response.application().id());
        assertEquals(HostApplicationStatus.PENDING, response.application().status());
        verify(hostApplicationRepository).save(any(HostApplication.class));
    }

    @Test
    void submitApplication_rejectsDuplicatePendingApplication() {
        User user = User.builder()
                .id(5L)
                .fullName("Riya Sharma")
                .email("riya@peakpass.local")
                .role(UserRole.USER)
                .active(true)
                .emailVerified(true)
                .build();

        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(hostApplicationRepository.existsByUserIdAndStatus(5L, HostApplicationStatus.PENDING)).thenReturn(true);

        SubmitHostApplicationRequest req = new SubmitHostApplicationRequest(
                "Riya", "Riya Live", "riya@peakpass.local", "9876543210", null, null, null);

        assertThrows(DuplicateResourceException.class, () -> hostApplicationService.submitApplication(5L, req));
    }

    @Test
    void submitApplication_rejectsExistingHostAccount() {
        User host = User.builder()
                .id(5L)
                .fullName("Riya Sharma")
                .email("riya@peakpass.local")
                .role(UserRole.HOST)
                .active(true)
                .emailVerified(true)
                .build();

        when(userRepository.findById(5L)).thenReturn(Optional.of(host));

        SubmitHostApplicationRequest req = new SubmitHostApplicationRequest(
                "Riya", "Riya Live", "riya@peakpass.local", "9876543210", null, null, null);

        assertThrows(DuplicateResourceException.class, () -> hostApplicationService.submitApplication(5L, req));
    }

    @Test
    void submitApplication_rejectsUnverifiedEmail() {
        User user = User.builder()
                .id(6L)
                .fullName("Unverified User")
                .email("unverified@peakpass.local")
                .role(UserRole.USER)
                .active(true)
                .emailVerified(false)
                .build();

        when(userRepository.findById(6L)).thenReturn(Optional.of(user));

        SubmitHostApplicationRequest req = new SubmitHostApplicationRequest(
                "Unverified User", "Org", "unverified@peakpass.local", "9876543210", null, null, null);

        assertThrows(UnauthorizedReservationAccessException.class,
                () -> hostApplicationService.submitApplication(6L, req));
    }

    @Test
    void submitApplication_rejectsAdminAccount() {
        User admin = User.builder()
                .id(1L)
                .fullName("Admin")
                .email("admin@peakpass.local")
                .role(UserRole.ADMIN)
                .active(true)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        SubmitHostApplicationRequest req = new SubmitHostApplicationRequest(
                "Admin", "Ops", "admin@peakpass.local", "9999999999", null, null, null);

        assertThrows(InvalidBookingRequestException.class,
                () -> hostApplicationService.submitApplication(1L, req));
    }

    @Test
    void getMyApplications_returnsOrderedList() {
        User host = User.builder()
                .id(5L)
                .fullName("Riya Sharma")
                .email("riya@peakpass.local")
                .role(UserRole.HOST)
                .active(true)
                .build();
        HostApplication app = HostApplication.builder()
                .id(12L)
                .user(host)
                .organizerName("Riya")
                .organizationName("Riya Live")
                .contactEmail("riya@peakpass.local")
                .contactPhone("9999999999")
                .status(HostApplicationStatus.APPROVED)
                .build();

        when(hostApplicationRepository.findAllByUserIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(app));

        List<HostApplicationResponse> list = hostApplicationService.getMyApplications(5L);
        assertEquals(1, list.size());
        assertEquals(12L, list.getFirst().id());
    }
}
