package com.inventory.manager.service;

import com.inventory.manager.config.StorageProperties;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.Product;
import com.inventory.manager.entity.ProductImage;
import com.inventory.manager.repository.ProductImageRepository;
import com.inventory.manager.service.ProductImageStorageService.LoadedImage;
import com.inventory.manager.service.ProductImageStorageService.StoredImageResult;
import com.inventory.manager.util.ImageValidationUtil;
import com.inventory.manager.util.ImageValidationUtil.ValidatedImage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductImageStorageServiceTest {

    private static ValidatedImage sampleValidatedPng() {
        byte[] bytes = new byte[]{1, 2, 3, 4};
        String hash = ImageValidationUtil.sha256Hex(bytes);
        return new ValidatedImage(bytes, "image/png", "png", hash, 32, 32);
    }

    @Test
    void databaseFallbackMode_storesLoadsAndDeletesFromPostgreSqlRepository() {
        StorageProperties props = new StorageProperties();
        props.setMode("auto"); // S3 credentials empty -> zero-config DB fallback
        ProductImageRepository repo = mock(ProductImageRepository.class);

        ProductImageStorageService service = new ProductImageStorageService(props, repo);
        ValidatedImage img = sampleValidatedPng();

        StoredImageResult result = service.store(10L, img, null);
        assertThat(result.imageKey()).isNull();
        assertThat(result.imageUrl()).startsWith("/api/products/10/image?v=");

        ArgumentCaptor<ProductImage> captor = ArgumentCaptor.forClass(ProductImage.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getProductId()).isEqualTo(10L);
        assertThat(captor.getValue().getContentType()).isEqualTo("image/png");

        Product product = new Product(10L, "Keyboard", "SKU-1", new BigDecimal("99.00"), 5, 0L, new Category(), result.imageUrl(), null);
        when(repo.findById(10L)).thenReturn(Optional.of(new ProductImage(10L, "image/png", img.data(), img.sha256(), Instant.now())));

        Optional<LoadedImage> loaded = service.load(product);
        assertThat(loaded).isPresent();
        assertThat(loaded.get().contentType()).isEqualTo("image/png");
        assertThat(loaded.get().data()).isEqualTo(img.data());

        when(repo.existsById(10L)).thenReturn(true);
        service.delete(10L, null);
        verify(repo).deleteById(10L);
    }

    @Test
    void s3Mode_uploadsToBucketResolvesPublicCdnUrlAndCleansUpPreviousObjectKey() {
        StorageProperties props = new StorageProperties();
        props.setMode("s3");
        props.getS3().setBucket("inventory-media");
        props.getS3().setAccessKey("test-access");
        props.getS3().setSecretKey("test-secret");
        props.getS3().setPublicBaseUrl("https://cdn.example.com/");

        ProductImageRepository repo = mock(ProductImageRepository.class);
        S3Client s3Client = mock(S3Client.class);

        ProductImageStorageService service = new ProductImageStorageService(props, repo, s3Client);
        ValidatedImage img = sampleValidatedPng();

        StoredImageResult result = service.store(10L, img, "products/10/old-key.png");

        assertThat(result.imageKey()).startsWith("products/10/").endsWith(".png");
        assertThat(result.imageUrl()).isEqualTo("https://cdn.example.com/" + result.imageKey());

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(putCaptor.capture(), any(RequestBody.class));
        assertThat(putCaptor.getValue().bucket()).isEqualTo("inventory-media");
        assertThat(putCaptor.getValue().contentType()).isEqualTo("image/png");

        ArgumentCaptor<DeleteObjectRequest> delCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client).deleteObject(delCaptor.capture());
        assertThat(delCaptor.getValue().key()).isEqualTo("products/10/old-key.png");
        verify(repo, never()).save(any());

        // Verify streaming fallback from S3 when GET /api/products/{id}/image is called
        GetObjectResponse getResp = GetObjectResponse.builder().contentType("image/png").build();
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(getResp, img.data()));
        Product product = new Product(10L, "Keyboard", "SKU-1", new BigDecimal("99.00"), 5, 0L, new Category(), result.imageUrl(), result.imageKey());

        Optional<LoadedImage> loaded = service.load(product);
        assertThat(loaded).isPresent();
        assertThat(loaded.get().contentType()).isEqualTo("image/png");
        assertThat(loaded.get().data()).isEqualTo(img.data());
    }
}
