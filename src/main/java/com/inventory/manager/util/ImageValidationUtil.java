package com.inventory.manager.util;

import com.inventory.manager.exception.BadRequestException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;

/**
 * Validates uploaded product images by magic bytes and header dimensions (preventing
 * MIME spoofing, SVG XSS, and decompression bombs) and downscales oversized raster images.
 */
public final class ImageValidationUtil {

    public static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    public static final int MAX_DIMENSION_PX = 4096;
    public static final long MAX_TOTAL_PIXELS = 16_777_216L;
    public static final int MAX_STORED_SIDE_PX = 800;

    private ImageValidationUtil() {
    }

    public record ValidatedImage(
            byte[] data,
            String contentType,
            String extension,
            String sha256,
            int width,
            int height
    ) {
    }

    private record DetectedFormat(String contentType, String extension, String imageIoFormat) {
    }

    public static ValidatedImage validateAndNormalize(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new BadRequestException("Uploaded image file cannot be empty");
        }
        if (rawBytes.length > MAX_UPLOAD_BYTES) {
            throw new BadRequestException("Image file size must not exceed 5 MB");
        }

        DetectedFormat format = detectMagicBytes(rawBytes);

        if ("webp".equals(format.extension())) {
            int[] dims = parseWebpDimensions(rawBytes);
            validateDimensions(dims[0], dims[1]);
            return new ValidatedImage(
                    rawBytes,
                    format.contentType(),
                    format.extension(),
                    sha256Hex(rawBytes),
                    dims[0],
                    dims[1]
            );
        }

        return decodeAndNormalizeStandardImage(rawBytes, format);
    }

    private static DetectedFormat detectMagicBytes(byte[] b) {
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89
                && b[1] == 0x50
                && b[2] == 0x4E
                && b[3] == 0x47
                && b[4] == 0x0D
                && b[5] == 0x0A
                && b[6] == 0x1A
                && b[7] == 0x0A) {
            return new DetectedFormat("image/png", "png", "png");
        }
        // JPEG: FF D8 FF
        if (b.length >= 3
                && (b[0] & 0xFF) == 0xFF
                && (b[1] & 0xFF) == 0xD8
                && (b[2] & 0xFF) == 0xFF) {
            return new DetectedFormat("image/jpeg", "jpg", "jpg");
        }
        // GIF: GIF87a / GIF89a
        if (b.length >= 6
                && b[0] == 'G'
                && b[1] == 'I'
                && b[2] == 'F'
                && b[3] == '8'
                && (b[4] == '7' || b[4] == '9')
                && b[5] == 'a') {
            return new DetectedFormat("image/gif", "gif", "gif");
        }
        // WebP: RIFF....WEBP
        if (b.length >= 12
                && b[0] == 'R'
                && b[1] == 'I'
                && b[2] == 'F'
                && b[3] == 'F'
                && b[8] == 'W'
                && b[9] == 'E'
                && b[10] == 'B'
                && b[11] == 'P') {
            return new DetectedFormat("image/webp", "webp", null);
        }
        throw new BadRequestException("Unsupported or invalid image format. Allowed formats: PNG, JPEG, WebP, GIF");
    }

    private static ValidatedImage decodeAndNormalizeStandardImage(byte[] rawBytes, DetectedFormat format) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
            if (iis == null) {
                throw new BadRequestException("Unable to read uploaded image");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw new BadRequestException("Unsupported or corrupted image payload");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                validateDimensions(width, height);

                BufferedImage decoded = reader.read(0);
                if (decoded == null) {
                    throw new BadRequestException("Corrupted image payload");
                }

                // Preserve animated/transparent GIF bytes directly once header & first frame are verified
                if ("gif".equals(format.extension())
                        && width <= MAX_STORED_SIDE_PX
                        && height <= MAX_STORED_SIDE_PX) {
                    return new ValidatedImage(
                            rawBytes,
                            format.contentType(),
                            format.extension(),
                            sha256Hex(rawBytes),
                            width,
                            height
                    );
                }

                int targetW = width;
                int targetH = height;
                boolean needsResize = width > MAX_STORED_SIDE_PX || height > MAX_STORED_SIDE_PX;
                if (needsResize) {
                    double scale = Math.min(
                            (double) MAX_STORED_SIDE_PX / width,
                            (double) MAX_STORED_SIDE_PX / height
                    );
                    targetW = Math.max(1, (int) Math.round(width * scale));
                    targetH = Math.max(1, (int) Math.round(height * scale));
                }

                // Re-encode to strip arbitrary trailing/EXIF polyglot bytes and apply downscaling if needed
                boolean hasAlpha = "png".equals(format.extension()) || "gif".equals(format.extension());
                int imageType = hasAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
                BufferedImage clean = new BufferedImage(targetW, targetH, imageType);
                Graphics2D g = clean.createGraphics();
                try {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g.drawImage(decoded, 0, 0, targetW, targetH, null);
                } finally {
                    g.dispose();
                }

                String outFormat = hasAlpha ? "png" : "jpg";
                String outMime = hasAlpha ? "image/png" : "image/jpeg";
                String outExt = hasAlpha ? "png" : "jpg";

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!ImageIO.write(clean, outFormat, out)) {
                    throw new BadRequestException("Failed to encode normalized image");
                }
                byte[] normalized = out.toByteArray();
                return new ValidatedImage(
                        normalized,
                        outMime,
                        outExt,
                        sha256Hex(normalized),
                        targetW,
                        targetH
                );
            } finally {
                reader.dispose();
            }
        } catch (BadRequestException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("Corrupted or unreadable image file");
        }
    }

    private static int[] parseWebpDimensions(byte[] b) {
        if (b.length < 30) {
            throw new BadRequestException("Corrupted WebP image header");
        }
        String chunk = new String(b, 12, 4);
        int width;
        int height;
        switch (chunk) {
            case "VP8 " -> {
                if ((b[23] & 0xFF) != 0x9D || (b[24] & 0xFF) != 0x01 || (b[25] & 0xFF) != 0x2A) {
                    throw new BadRequestException("Invalid lossy WebP frame header");
                }
                width = ((b[26] & 0xFF) | ((b[27] & 0xFF) << 8)) & 0x3FFF;
                height = ((b[28] & 0xFF) | ((b[29] & 0xFF) << 8)) & 0x3FFF;
            }
            case "VP8L" -> {
                if ((b[20] & 0xFF) != 0x2F) {
                    throw new BadRequestException("Invalid lossless WebP signature");
                }
                int bits = (b[21] & 0xFF)
                        | ((b[22] & 0xFF) << 8)
                        | ((b[23] & 0xFF) << 16)
                        | ((b[24] & 0xFF) << 24);
                width = (bits & 0x3FFF) + 1;
                height = ((bits >>> 14) & 0x3FFF) + 1;
            }
            case "VP8X" -> {
                width = 1 + ((b[24] & 0xFF) | ((b[25] & 0xFF) << 8) | ((b[26] & 0xFF) << 16));
                height = 1 + ((b[27] & 0xFF) | ((b[28] & 0xFF) << 8) | ((b[29] & 0xFF) << 16));
            }
            default -> throw new BadRequestException("Unsupported WebP chunk format");
        }
        return new int[]{width, height};
    }

    private static void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new BadRequestException("Image dimensions must be positive");
        }
        if (width > MAX_DIMENSION_PX || height > MAX_DIMENSION_PX || (long) width * height > MAX_TOTAL_PIXELS) {
            throw new BadRequestException(
                    "Image dimensions exceed maximum allowed size (" + MAX_DIMENSION_PX + "x" + MAX_DIMENSION_PX + ")");
        }
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
