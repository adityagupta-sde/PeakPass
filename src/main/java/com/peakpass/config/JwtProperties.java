package com.peakpass.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "peakpass.jwt")
public class JwtProperties {

    private String secret = "";
    private long expirationMs = 86400000L;
}
