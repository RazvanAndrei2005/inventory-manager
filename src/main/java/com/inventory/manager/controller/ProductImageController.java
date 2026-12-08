package com.inventory.manager.controller;

import com.inventory.manager.dto.ProductResponseDto;
import com.inventory.manager.service.ProductImageService;
import com.inventory.manager.service.ProductImageStorageService.LoadedImage;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

@RestController
@RequestMapping("/api/products")
public class ProductImageController {

    private static final CacheControl IMAGE_CACHE_CONTROL = CacheControl.maxAge(Duration.ofDays(365))
            .cachePublic()
            .immutable();

    private final ProductImageService productImageService;

    public ProductImageController(ProductImageService productImageService) {
        this.productImageService = productImageService;
    }

    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ProductResponseDto> uploadProductImage(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(productImageService.uploadProductImage(id, file));
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getProductImage(
            @PathVariable Long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        LoadedImage image = productImageService.getProductImage(id);
        String etag = "\"" + image.sha256() + "\"";

        if (ifNoneMatch != null && matchesEtag(ifNoneMatch, etag, image.sha256())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(IMAGE_CACHE_CONTROL)
                    .eTag(etag)
                    .build();
        }

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(IMAGE_CACHE_CONTROL)
                .eTag(etag)
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
                .body(image.data());
    }

    @DeleteMapping("/{id}/image")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ProductResponseDto> deleteProductImage(@PathVariable Long id) {
        return ResponseEntity.ok(productImageService.deleteProductImage(id));
    }

    private static boolean matchesEtag(String header, String quotedEtag, String rawHash) {
        for (String token : header.split(",")) {
            String trimmed = token.trim();
            if ("*".equals(trimmed)
                    || trimmed.equals(quotedEtag)
                    || trimmed.equals("W/" + quotedEtag)
                    || trimmed.equals(rawHash)) {
                return true;
            }
        }
        return false;
    }
}
