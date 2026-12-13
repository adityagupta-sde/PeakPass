package com.peakpass;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class PeakPassApplication {

    public static void main(String[] args) {
        SpringApplication.run(PeakPassApplication.class, args);
        System.out.println("PeakPass Application Started");
    }
}
