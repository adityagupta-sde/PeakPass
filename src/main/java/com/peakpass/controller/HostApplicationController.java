package com.peakpass.controller;

import com.peakpass.dto.HostApplicationResponse;
import com.peakpass.dto.HostOnboardingResponse;
import com.peakpass.dto.SubmitHostApplicationRequest;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.HostApplicationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/host-applications")
@RequiredArgsConstructor
public class HostApplicationController {

    private final HostApplicationService hostApplicationService;

    @PostMapping
    public ResponseEntity<HostOnboardingResponse> registerAsHost(
            @AuthenticationPrincipal PeakPassUserPrincipal principal,
            @Valid @RequestBody SubmitHostApplicationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(hostApplicationService.submitApplication(principal.userId(), request));
    }

    @GetMapping("/me")
    public ResponseEntity<List<HostApplicationResponse>> getMyApplications(
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        return ResponseEntity.ok(hostApplicationService.getMyApplications(principal.userId()));
    }
}
