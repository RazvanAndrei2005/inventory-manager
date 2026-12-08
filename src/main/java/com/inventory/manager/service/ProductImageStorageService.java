package com.inventory.manager.service;

import com.inventory.manager.config.StorageProperties;
import com.inventory.manager.entity.Product;
import com.inventory.manager.entity.ProductImage;
import com.inventory.manager.repository.ProductImageRepository;
import com.inventory.manager.util.ImageValidationUtil;
import com.inventory.manager.util.ImageValidationUtil.ValidatedImage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Pluggable product image storage supporting S3-compatible object stores
 * (Cloudflare R2, AWS S3, MinIO) with an automatic zero-config PostgreSQL fallback.
 */
@Slf4j
@Service
public class ProductImageStorageService implements DisposableBean {

    private static final String CACHE_CONTROL_IMMUTABLE = "public, max-age=31536000, immutable";

    private final StorageProperties storageProperties;
    private final ProductImageRepository productImageRepository;
    private final S3Client s3Client;
    private final boolean ownsS3Client;

    @Autowired
    public ProductImageStorageService(StorageProperties storageProperties,
                                      ProductImageRepository productImageRepository) {
        this.storageProperties = storageProperties;
        this.productImageRepository = productImageRepository;
        if (storageProperties.useS3()) {
            this.s3Client = buildS3Client(storageProperties.getS3());
            this.ownsS3Client = true;
            log.info("Product image storage initialized in S3-compatible mode (bucket={})",
                    storageProperties.getS3().getBucket());
        } else {
            this.s3Client = null;
            this.ownsS3Client = false;
            log.info("Product image storage initialized in zero-config PostgreSQL fallback mode");
        }
    }

    ProductImageStorageService(StorageProperties storageProperties,
                               ProductImageRepository productImageRepository,
                               S3Client s3Client) {
        this.storageProperties = storageProperties;
        this.productImageRepository = productImageRepository;
        this.s3Client = s3Client;
        this.ownsS3Client = false;
    }

    public record StoredImageResult(String imageUrl, String imageKey) {
    }

    public record LoadedImage(byte[] data, String contentType, String sha256) {
    }

    public StoredImageResult store(Long productId, ValidatedImage image, String previousImageKey) {
        String versionTag = image.sha256().substring(0, 12);
        String apiRelativeUrl = "/api/products/" + productId + "/image?v=" + versionTag;

        if (s3Client != null && storageProperties.useS3()) {
            String bucket = storageProperties.getS3().getBucket().trim();
            String key = "products/" + productId + "/" + UUID.randomUUID() + "." + image.extension();

            PutObjectRequest putReq = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .contentType(image.contentType())
                    .cacheControl(CACHE_CONTROL_IMMUTABLE)
                    .build();
            s3Client.putObject(putReq, RequestBody.fromBytes(image.data()));

            // Clean up any prior S3 object or legacy database row for this product
            if (previousImageKey != null && !previousImageKey.isBlank() && !previousImageKey.equals(key)) {
                deleteFromS3Quietly(previousImageKey);
            }
            if (productImageRepository.existsById(productId)) {
                productImageRepository.deleteById(productId);
            }

            String publicBase = storageProperties.getS3().getPublicBaseUrl();
            String resolvedUrl = (publicBase != null && !publicBase.isBlank())
                    ? stripTrailingSlashes(publicBase.trim()) + "/" + key
                    : apiRelativeUrl;
            return new StoredImageResult(resolvedUrl, key);
        }

        ProductImage entity = new ProductImage(
                productId,
                image.contentType(),
                image.data(),
                image.sha256(),
                Instant.now()
        );
        productImageRepository.save(entity);
        return new StoredImageResult(apiRelativeUrl, null);
    }

    public Optional<LoadedImage> load(Product product) {
        if (product.getImageKey() != null && !product.getImageKey().isBlank() && s3Client != null) {
            try {
                ResponseBytes<GetObjectResponse> responseBytes = s3Client.getObjectAsBytes(
                        GetObjectRequest.builder()
                                .bucket(storageProperties.getS3().getBucket().trim())
                                .key(product.getImageKey())
                                .build()
                );
                byte[] bytes = responseBytes.asByteArray();
                String contentType = responseBytes.response().contentType();
                if (contentType == null || contentType.isBlank()) {
                    contentType = "image/jpeg";
                }
                return Optional.of(new LoadedImage(bytes, contentType, ImageValidationUtil.sha256Hex(bytes)));
            } catch (NoSuchKeyException e) {
                return Optional.empty();
            }
        }

        return productImageRepository.findById(product.getId())
                .map(img -> new LoadedImage(img.getData(), img.getContentType(), img.getSha256()));
    }

    public void delete(Long productId, String imageKey) {
        if (imageKey != null && !imageKey.isBlank() && s3Client != null) {
            deleteFromS3Quietly(imageKey);
        }
        if (productImageRepository.existsById(productId)) {
            productImageRepository.deleteById(productId);
        }
    }

    private void deleteFromS3Quietly(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(storageProperties.getS3().getBucket().trim())
                    .key(key)
                    .build());
        } catch (Exception ex) {
            log.warn("Failed to delete previous S3 object key={}: {}", key, ex.getMessage());
        }
    }

    private static S3Client buildS3Client(StorageProperties.S3 s3Props) {
        String regionName = (s3Props.getRegion() == null || s3Props.getRegion().isBlank())
                ? "auto"
                : s3Props.getRegion().trim();

        S3ClientBuilder builder = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(regionName))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(s3Props.getAccessKey().trim(), s3Props.getSecretKey().trim())
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(s3Props.isPathStyleAccess())
                        .build());

        if (s3Props.getEndpoint() != null && !s3Props.getEndpoint().isBlank()) {
            builder.endpointOverride(URI.create(s3Props.getEndpoint().trim()));
        }
        return builder.build();
    }

    private static String stripTrailingSlashes(String url) {
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') {
            end--;
        }
        return url.substring(0, end);
    }

    @Override
    public void destroy() {
        if (ownsS3Client && s3Client != null) {
            s3Client.close();
        }
    }
}
