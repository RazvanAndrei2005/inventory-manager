package com.inventory.manager.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.storage")
public class StorageProperties {

    /**
     * Storage backend mode: {@code auto} (default — uses S3 when credentials are present,
     * PostgreSQL fallback otherwise), {@code s3}, or {@code database}.
     */
    private String mode = "auto";

    private S3 s3 = new S3();

    public boolean isS3Configured() {
        return hasText(s3.getBucket())
                && hasText(s3.getAccessKey())
                && hasText(s3.getSecretKey());
    }

    public boolean useS3() {
        String normalized = mode == null ? "auto" : mode.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "s3" -> {
                if (!isS3Configured()) {
                    throw new IllegalStateException(
                            "app.storage.mode=s3 requires S3_BUCKET, S3_ACCESS_KEY, and S3_SECRET_KEY");
                }
                yield true;
            }
            case "database", "db" -> false;
            case "auto", "" -> isS3Configured();
            default -> throw new IllegalStateException("Unsupported app.storage.mode: " + mode);
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Getter
    @Setter
    public static class S3 {
        private String endpoint = "";
        private String region = "auto";
        private String bucket = "";
        private String accessKey = "";
        private String secretKey = "";
        private String publicBaseUrl = "";
        private boolean pathStyleAccess = true;
    }
}
