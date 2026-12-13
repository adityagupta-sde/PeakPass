package com.peakpass.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "peakpass.v3")
public class RedisReservationProperties {

    private long reservationTtlSeconds = 300L;
    private long releaseGuardTtlSeconds = 86400L;
    private long expirationCheckIntervalMs = 15000L;
    private String adminApiKey = "";
}
