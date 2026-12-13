package com.peakpass.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateBooleanRequest(
        @NotNull(message = "Value is required")
        Boolean value
) {
}
