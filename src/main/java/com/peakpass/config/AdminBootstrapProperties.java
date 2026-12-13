package com.peakpass.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "peakpass.admin-bootstrap")
public class AdminBootstrapProperties {

    private boolean enabled = false;
    private String email = "";
    private String password = "";
    private String fullName = "PeakPass Admin";
    private String setupSecret = "";
    private String providedSetupSecret = "";
}
