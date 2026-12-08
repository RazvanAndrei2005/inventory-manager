package com.inventory.manager.service;

import com.inventory.manager.dto.ProductResponseDto;
import com.inventory.manager.entity.Product;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.exception.ResourceNotFoundException;
import com.inventory.manager.repository.ProductRepository;
import com.inventory.manager.service.ProductImageStorageService.LoadedImage;
import com.inventory.manager.service.ProductImageStorageService.StoredImageResult;
import com.inventory.manager.util.ImageValidationUtil;
import com.inventory.manager.util.ImageValidationUtil.ValidatedImage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Service
public class ProductImageService {

    private final ProductRepository productRepository;
    private final ProductImageStorageService productImageStorageService;
    private final ProductService productService;

    public ProductImageService(ProductRepository productRepository,
                               ProductImageStorageService productImageStorageService,
                               ProductService productService) {
        this.productRepository = productRepository;
        this.productImageStorageService = productImageStorageService;
        this.productService = productService;
    }

    @Transactional
    public ProductResponseDto uploadProductImage(Long productId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded image file cannot be empty");
        }
        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("Failed to read uploaded image file");
        }

        ValidatedImage validated = ImageValidationUtil.validateAndNormalize(rawBytes);

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        StoredImageResult stored = productImageStorageService.store(productId, validated, product.getImageKey());
        product.setImageUrl(stored.imageUrl());
        product.setImageKey(stored.imageKey());
        Product saved = productRepository.save(product);
        return productService.mapToResponseDto(saved);
    }

    @Transactional(readOnly = true)
    public LoadedImage getProductImage(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        return productImageStorageService.load(product)
                .orElseThrow(() -> new ResourceNotFoundException("No image found for product with id: " + productId));
    }

    @Transactional
    public ProductResponseDto deleteProductImage(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        String previousKey = product.getImageKey();
        product.setImageUrl(null);
        product.setImageKey(null);
        Product saved = productRepository.save(product);
        productImageStorageService.delete(productId, previousKey);
        return productService.mapToResponseDto(saved);
    }
}
