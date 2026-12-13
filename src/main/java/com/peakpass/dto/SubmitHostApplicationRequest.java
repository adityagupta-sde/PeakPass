package com.peakpass.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SubmitHostApplicationRequest(
        @NotBlank(message = "Organizer name is required")
        @Size(max = 150, message = "Organizer name must not exceed 150 characters")
        String organizerName,

        @NotBlank(message = "Organization name is required")
        @Size(max = 200, message = "Organization name must not exceed 200 characters")
        String organizationName,

        @NotBlank(message = "Contact email is required")
        @Email(message = "Please provide a valid contact email")
        @Size(max = 255, message = "Contact email must not exceed 255 characters")
        String contactEmail,

        @NotBlank(message = "Contact phone number is required")
        @Pattern(regexp = "^[+]?[0-9\\s-]{10,15}$", message = "Enter a valid phone number (10-15 digits)")
        @Size(max = 20, message = "Contact phone must not exceed 20 characters")
        String contactPhone,

        @Size(max = 300, message = "Website or social URL must not exceed 300 characters")
        String websiteOrSocial,

        @Size(max = 500, message = "Logo URL must not exceed 500 characters")
        String logoUrl,

        @Size(max = 2000, message = "Bio must not exceed 2000 characters")
        String bio
) {
}
