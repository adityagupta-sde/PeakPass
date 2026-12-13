package com.peakpass.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "peakpass.cors")
public class CorsProperties {

    private String allowedOrigins = "http://localhost:4200,http://localhost";
}
