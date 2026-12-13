package com.peakpass.service;

import com.peakpass.dto.UploadedImageResponse;
import com.peakpass.entity.UploadedImage;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.ResourceNotFoundException;
import com.peakpass.repository.UploadedImageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MediaUploadService {

    static final long MAX_IMAGE_BYTES = 5L * 1024L * 1024L;

    private final UploadedImageRepository uploadedImageRepository;

    @Transactional
    public UploadedImageResponse storeImage(MultipartFile file, Long uploaderUserId) {
        if (file == null || file.isEmpty()) {
            throw new InvalidBookingRequestException("Please choose an image file to upload");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new InvalidBookingRequestException("Image file must be 5 MB or smaller");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidBookingRequestException("Could not read uploaded image file");
        }

        String detectedContentType = detectSafeImageMimeType(bytes);
        if (detectedContentType == null) {
            throw new InvalidBookingRequestException(
                    "Unsupported image format. Please choose a valid JPG, PNG, WebP, or GIF image");
        }

        String id = UUID.randomUUID().toString();
        String originalName = file.getOriginalFilename();
        String safeFileName = (originalName != null && !originalName.isBlank())
                ? originalName.replaceAll("[^a-zA-Z0-9._-]", "_")
                : id;
        if (safeFileName.length() > 200) {
            safeFileName = safeFileName.substring(safeFileName.length() - 200);
        }

        UploadedImage entity = UploadedImage.builder()
                .id(id)
                .fileName(safeFileName)
                .contentType(detectedContentType)
                .fileSize(bytes.length)
                .data(bytes)
                .uploadedByUserId(uploaderUserId)
                .build();

        uploadedImageRepository.save(entity);
        return new UploadedImageResponse(id, "/api/uploads/images/" + id, detectedContentType, bytes.length);
    }

    @Transactional(readOnly = true)
    public UploadedImage getImage(String id) {
        return uploadedImageRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Uploaded image not found: " + id));
    }

    static String detectSafeImageMimeType(byte[] data) {
        if (data == null || data.length < 4) {
            return null;
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            return "image/png";
        }
        // GIF: GIF8
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return "image/gif";
        }
        // WebP: RIFF....WEBP
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
