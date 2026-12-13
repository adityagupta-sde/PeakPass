package com.peakpass.service;

import com.peakpass.dto.UploadedImageResponse;
import com.peakpass.entity.UploadedImage;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.repository.UploadedImageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaUploadServiceTest {

    @Mock
    private UploadedImageRepository uploadedImageRepository;

    @InjectMocks
    private MediaUploadService mediaUploadService;

    @Test
    void storeImage_acceptsValidPngAndReturnsPublicPath() {
        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01};
        MockMultipartFile file = new MockMultipartFile("file", "poster.png", "image/png", pngHeader);
        when(uploadedImageRepository.save(any(UploadedImage.class))).thenAnswer(inv -> inv.getArgument(0));

        UploadedImageResponse response = mediaUploadService.storeImage(file, 25L);

        assertEquals("image/png", response.contentType());
        assertEquals(pngHeader.length, response.size());
        assertTrue(response.url().startsWith("/api/uploads/images/"));
    }

    @Test
    void storeImage_rejectsNonImageBytes() {
        MockMultipartFile fake = new MockMultipartFile(
                "file", "bad.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

        assertThrows(InvalidBookingRequestException.class, () -> mediaUploadService.storeImage(fake, 25L));
    }
}
