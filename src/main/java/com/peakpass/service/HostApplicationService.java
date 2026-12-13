package com.peakpass.service;

import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.HostOnboardingResponse;
import com.peakpass.dto.SubmitHostApplicationRequest;
import com.peakpass.entity.HostApplication;
import com.peakpass.entity.User;
import com.peakpass.enums.HostApplicationStatus;
import com.peakpass.enums.UserRole;
import com.peakpass.exception.DuplicateResourceException;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.exception.UnauthorizedReservationAccessException;
import com.peakpass.repository.HostApplicationRepository;
import com.peakpass.repository.UserRepository;
import com.peakpass.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class HostApplicationService {

    private final HostApplicationRepository hostApplicationRepository;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final UserService userService;

    @Transactional
    public HostOnboardingResponse submitApplication(Long userId, SubmitHostApplicationRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (!user.isActive()) {
            throw new UnauthorizedReservationAccessException("Account has been suspended by an administrator");
        }
        if (user.getRole() == UserRole.ADMIN) {
            throw new InvalidBookingRequestException("Administrator accounts cannot submit host applications");
        }
        if (user.getRole() == UserRole.HOST) {
            throw new DuplicateResourceException("Your account already has Host access.");
        }
        if (!user.isEmailVerified()) {
            throw new UnauthorizedReservationAccessException(
                    "Please verify your registered email address before requesting host access.");
        }
        if (hostApplicationRepository.existsByUserIdAndStatus(userId, HostApplicationStatus.PENDING)) {
            throw new DuplicateResourceException(
                    "You already have a pending host request awaiting administrator approval.");
        }

        String normalizedContactEmail = request.contactEmail().trim().toLowerCase();
        String normalizedContactPhone = request.contactPhone().trim();

        if (user.getPhone() == null || user.getPhone().isBlank()) {
            user.setPhone(normalizedContactPhone);
            user.setPhoneVerified(false);
            userRepository.save(user);
        }

        HostApplication application = HostApplication.builder()
                .user(user)
                .organizerName(request.organizerName().trim())
                .organizationName(request.organizationName().trim())
                .contactEmail(normalizedContactEmail)
                .contactPhone(normalizedContactPhone)
                .websiteOrSocial(trimToNull(request.websiteOrSocial()))
                .logoUrl(trimToNull(request.logoUrl()))
                .bio(trimToNull(request.bio()))
                .status(HostApplicationStatus.PENDING)
                .build();

        HostApplication savedApp = hostApplicationRepository.save(application);
        return new HostOnboardingResponse(null, toResponse(savedApp));
    }

    @Transactional(readOnly = true)
    public List<HostApplicationResponse> getMyApplications(Long userId) {
        return hostApplicationRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    public HostApplicationResponse toResponse(HostApplication app) {
        return new HostApplicationResponse(
                app.getId(),
                app.getUser().getId(),
                app.getUser().getEmail(),
                app.getUser().getFullName(),
                app.getOrganizerName(),
                app.getOrganizationName(),
                app.getContactEmail(),
                app.getContactPhone(),
                app.getWebsiteOrSocial(),
                app.getLogoUrl(),
                app.getBio(),
                app.getStatus(),
                app.getRejectionReason(),
                app.getReviewedBy() != null ? app.getReviewedBy().getEmail() : null,
                app.getReviewedAt(),
                app.getCreatedAt(),
                app.getUpdatedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
