package com.inventory.manager.util;

import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.util.ImageValidationUtil.ValidatedImage;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidationUtilTest {

    @Test
    void validateAndNormalize_acceptsValidPngJpegGifAndWebp() throws Exception {
        byte[] png = createRasterImage(64, 48, "png");
        ValidatedImage validPng = ImageValidationUtil.validateAndNormalize(png);
        assertThat(validPng.contentType()).isEqualTo("image/png");
        assertThat(validPng.extension()).isEqualTo("png");
        assertThat(validPng.width()).isEqualTo(64);
        assertThat(validPng.height()).isEqualTo(48);
        assertThat(validPng.sha256()).hasSize(64);

        byte[] jpeg = createRasterImage(80, 60, "jpg");
        ValidatedImage validJpeg = ImageValidationUtil.validateAndNormalize(jpeg);
        assertThat(validJpeg.contentType()).isEqualTo("image/jpeg");
        assertThat(validJpeg.extension()).isEqualTo("jpg");
        assertThat(validJpeg.width()).isEqualTo(80);
        assertThat(validJpeg.height()).isEqualTo(60);

        byte[] gif = createRasterImage(32, 32, "gif");
        ValidatedImage validGif = ImageValidationUtil.validateAndNormalize(gif);
        assertThat(validGif.contentType()).isEqualTo("image/gif");
        assertThat(validGif.extension()).isEqualTo("gif");

        // Minimal 10x20 lossless VP8L WebP header
        byte[] webp = createMinimalVp8LWebp(10, 20);
        ValidatedImage validWebp = ImageValidationUtil.validateAndNormalize(webp);
        assertThat(validWebp.contentType()).isEqualTo("image/webp");
        assertThat(validWebp.extension()).isEqualTo("webp");
        assertThat(validWebp.width()).isEqualTo(10);
        assertThat(validWebp.height()).isEqualTo(20);
    }

    @Test
    void validateAndNormalize_downscalesOversizedImagesProportionally() throws Exception {
        byte[] largePng = createRasterImage(1600, 1200, "png");
        ValidatedImage normalized = ImageValidationUtil.validateAndNormalize(largePng);

        assertThat(normalized.width()).isEqualTo(800);
        assertThat(normalized.height()).isEqualTo(600);
        assertThat(normalized.contentType()).isEqualTo("image/png");
    }

    @Test
    void validateAndNormalize_rejectsEmptyOversizedSvgAndDimensionBombs() {
        assertThatThrownBy(() -> ImageValidationUtil.validateAndNormalize(new byte[0]))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("empty");

        assertThatThrownBy(() -> ImageValidationUtil.validateAndNormalize(new byte[ImageValidationUtil.MAX_UPLOAD_BYTES + 1]))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("5 MB");

        byte[] svgXss = "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>"
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> ImageValidationUtil.validateAndNormalize(svgXss))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Allowed formats");

        // Fake PNG header advertising 10000x10000 pixels (decompression bomb guard)
        byte[] pngHeaderBomb = createFakePngHeaderWithDimensions(10_000, 10_000);
        assertThatThrownBy(() -> ImageValidationUtil.validateAndNormalize(pngHeaderBomb))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("dimensions exceed");
    }

    private static byte[] createRasterImage(int width, int height, String format) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(79, 70, 229));
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private static byte[] createMinimalVp8LWebp(int width, int height) {
        int bits = ((width - 1) & 0x3FFF) | (((height - 1) & 0x3FFF) << 14);
        ByteBuffer buf = ByteBuffer.allocate(32);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(Integer.reverseBytes(24));
        buf.put("WEBP".getBytes(StandardCharsets.US_ASCII));
        buf.put("VP8L".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(Integer.reverseBytes(12));
        buf.put((byte) 0x2F);
        buf.put((byte) (bits & 0xFF));
        buf.put((byte) ((bits >>> 8) & 0xFF));
        buf.put((byte) ((bits >>> 16) & 0xFF));
        buf.put((byte) ((bits >>> 24) & 0xFF));
        return buf.array();
    }

    private static byte[] createFakePngHeaderWithDimensions(int width, int height) {
        ByteBuffer buf = ByteBuffer.allocate(33);
        buf.put(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        buf.putInt(13); // IHDR length
        buf.put("IHDR".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(width);
        buf.putInt(height);
        buf.put(new byte[]{8, 2, 0, 0, 0}); // 8-bit RGB
        buf.putInt(0); // CRC placeholder (ImageReader reads IHDR width/height before pixel data)
        return buf.array();
    }
}
