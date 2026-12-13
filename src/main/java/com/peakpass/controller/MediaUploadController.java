package com.peakpass.controller;

import com.peakpass.dto.UploadedImageResponse;
import com.peakpass.entity.UploadedImage;
import com.peakpass.security.PeakPassUserPrincipal;
import com.peakpass.service.MediaUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
@RequestMapping("/api/uploads/images")
@RequiredArgsConstructor
public class MediaUploadController {

    private final MediaUploadService mediaUploadService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadedImageResponse> uploadImage(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal PeakPassUserPrincipal principal) {
        Long userId = principal != null ? principal.userId() : null;
        return ResponseEntity.status(HttpStatus.CREATED).body(mediaUploadService.storeImage(file, userId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<byte[]> fetchImage(@PathVariable String id) {
        UploadedImage image = mediaUploadService.getImage(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .body(image.getData());
    }
}
