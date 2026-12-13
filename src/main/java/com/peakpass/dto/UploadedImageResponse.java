package com.peakpass.dto;

public record UploadedImageResponse(
        String id,
        String url,
        String contentType,
        long size
) {
}
