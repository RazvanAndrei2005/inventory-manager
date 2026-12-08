package com.inventory.manager.service;

import com.inventory.manager.dto.ProductResponseDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.Product;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.exception.ResourceNotFoundException;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.OrderItemRepository;
import com.inventory.manager.repository.ProductRepository;
import com.inventory.manager.service.ProductImageStorageService.LoadedImage;
import com.inventory.manager.service.ProductImageStorageService.StoredImageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductImageServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private StockMovementService stockMovementService;

    @Mock
    private ProductImageStorageService storageService;

    private ProductImageService productImageService;

    @BeforeEach
    void setUp() {
        ProductService productService = new ProductService(
                productRepository,
                categoryRepository,
                orderItemRepository,
                stockMovementService,
                storageService
        );
        productImageService = new ProductImageService(productRepository, storageService, productService);
    }

    @Test
    void uploadProductImage_validatesStoresAndUpdatesProductImageUrl() throws Exception {
        Product product = new Product(
                10L, "Monitor", "SKU-MON", new BigDecimal("299.99"), 8, 0L,
                new Category(1L, "Displays", "Monitors"), null, "products/10/old.png"
        );
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(storageService.store(eq(10L), any(), eq("products/10/old.png")))
                .thenReturn(new StoredImageResult("/api/products/10/image?v=abcdef123456", "products/10/new.png"));
        when(productRepository.save(product)).thenReturn(product);

        MockMultipartFile file = new MockMultipartFile("file", "monitor.png", "image/png", createSmallPng());
        ProductResponseDto dto = productImageService.uploadProductImage(10L, file);

        assertThat(dto.getImageUrl()).isEqualTo("/api/products/10/image?v=abcdef123456");
        assertThat(product.getImageKey()).isEqualTo("products/10/new.png");
        verify(productRepository).save(product);
    }

    @Test
    void uploadProductImage_rejectsEmptyOrNonImageUploads() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> productImageService.uploadProductImage(10L, empty))
                .isInstanceOf(BadRequestException.class);

        MockMultipartFile svg = new MockMultipartFile(
                "file", "evil.svg", "image/svg+xml", "<svg/>".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> productImageService.uploadProductImage(10L, svg))
                .isInstanceOf(BadRequestException.class);

        verify(storageService, never()).store(any(), any(), any());
    }

    @Test
    void getAndDeleteProductImage_loadAndClearStoredMetadata() {
        Product product = new Product(
                10L, "Monitor", "SKU-MON", new BigDecimal("299.99"), 8, 0L,
                new Category(1L, "Displays", "Monitors"), "/api/products/10/image?v=123", "products/10/img.png"
        );
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(storageService.load(product)).thenReturn(Optional.of(new LoadedImage(new byte[]{1, 2}, "image/png", "deadbeef")));

        LoadedImage loaded = productImageService.getProductImage(10L);
        assertThat(loaded.contentType()).isEqualTo("image/png");

        when(productRepository.save(product)).thenReturn(product);
        ProductResponseDto cleared = productImageService.deleteProductImage(10L);
        assertThat(cleared.getImageUrl()).isNull();
        assertThat(product.getImageKey()).isNull();
        verify(storageService).delete(10L, "products/10/img.png");

        when(storageService.load(product)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> productImageService.getProductImage(10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static byte[] createSmallPng() throws Exception {
        BufferedImage img = new BufferedImage(24, 24, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 24, 24);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
