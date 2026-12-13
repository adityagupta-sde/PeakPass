package com.peakpass.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "peakpass.mail")
public class EmailVerificationProperties {

    private String from = "";
    private String fromName = "PeakPass";
    private String brevoApiKey = "";
    private String brevoApiBaseUrl = "https://api.brevo.com/v3";
    private long verificationTokenTtlMinutes = 5L;
    private long verificationResendCooldownSeconds = 60L;
    private int verificationMaxAttempts = 5;
    private int verificationMaxPerHour = 5;
}
