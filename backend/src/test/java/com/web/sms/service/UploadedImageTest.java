package com.web.sms.service;

import com.web.sms.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import static org.junit.jupiter.api.Assertions.*;

class UploadedImageTest {
    @Test
    void acceptsDecodedImageWithServerDetectedType() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", out);
        var image = UploadedImage.read(new MockMultipartFile("file", "card.png", "application/octet-stream", out.toByteArray()), "College ID");
        assertEquals("image/png", image.contentType());
    }

    @Test
    void rejectsIncompleteImageWithJpegHeader() {
        assertThrows(BadRequestException.class, () -> UploadedImage.read(
                new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{(byte) 255, (byte) 216, (byte) 255}),
                "Profile photo"));
    }
}
