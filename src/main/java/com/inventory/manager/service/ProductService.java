package com.inventory.manager.service;

import com.inventory.manager.dto.CategoryResponseDto;
import com.inventory.manager.dto.ProductRequestDto;
import com.inventory.manager.dto.ProductResponseDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.Product;
import com.inventory.manager.entity.StockMovementType;
import com.inventory.manager.exception.BadRequestException;
import com.inventory.manager.exception.ConflictException;
import com.inventory.manager.exception.DuplicateResourceException;
import com.inventory.manager.exception.ResourceNotFoundException;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.OrderItemRepository;
import com.inventory.manager.repository.ProductRepository;
import com.inventory.manager.specification.ProductSpecification;
import com.inventory.manager.util.CsvExportUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    public static final int MAX_STOCK_QUANTITY = 1_000_000_000;

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final OrderItemRepository orderItemRepository;
    private final StockMovementService stockMovementService;
    private final ProductImageStorageService productImageStorageService;

    public ProductService(ProductRepository productRepository,
                          CategoryRepository categoryRepository,
                          OrderItemRepository orderItemRepository,
                          StockMovementService stockMovementService) {
        this(productRepository, categoryRepository, orderItemRepository, stockMovementService, null);
    }

    @Autowired
    public ProductService(ProductRepository productRepository,
                          CategoryRepository categoryRepository,
                          OrderItemRepository orderItemRepository,
                          StockMovementService stockMovementService,
                          ProductImageStorageService productImageStorageService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.orderItemRepository = orderItemRepository;
        this.stockMovementService = stockMovementService;
        this.productImageStorageService = productImageStorageService;
    }

    @Transactional
    public ProductResponseDto createProduct(ProductRequestDto productRequestDto) {
        validateStockBounds(productRequestDto.getStockQuantity());
        String sku = productRequestDto.getSku().trim();
        String name = productRequestDto.getName().trim();
        if (productRepository.existsBySku(sku)) {
            throw new DuplicateResourceException("Product with SKU '" + sku + "' already exists");
        }
        Category category = categoryRepository.findById(productRequestDto.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + productRequestDto.getCategoryId()));
        Product product = new Product();
        product.setSku(sku);
        product.setName(name);
        product.setPrice(productRequestDto.getPrice());
        product.setStockQuantity(productRequestDto.getStockQuantity());
        product.setCategory(category);
        Product savedProduct = productRepository.save(product);
        if (savedProduct.getStockQuantity() > 0) {
            stockMovementService.recordMovementForCurrentUser(
                    savedProduct,
                    StockMovementType.INITIAL_STOCK,
                    savedProduct.getStockQuantity(),
                    savedProduct.getStockQuantity(),
                    "Initial stock"
            );
        }
        return mapToResponseDto(savedProduct);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponseDto> getFilteredProducts(String name, String sku, BigDecimal minPrice, BigDecimal maxPrice, Long categoryId, Integer minStock, Integer maxStock, Pageable pageable){        Specification<Product> spec = ProductSpecification.filterProduct(name, sku, minPrice, maxPrice, categoryId, minStock, maxStock);
        return productRepository.findAll(spec, pageable).map(this::mapToResponseDto);
    }

    @Transactional(readOnly = true)
    public String exportProductsCsv(String name, String sku, BigDecimal minPrice, BigDecimal maxPrice, Long categoryId, Integer minStock, Integer maxStock) {
        Specification<Product> spec = ProductSpecification.filterProduct(name, sku, minPrice, maxPrice, categoryId, minStock, maxStock);
        Sort sort = Sort.by(Sort.Direction.ASC, "id");
        return CsvExportUtil.exportBatched(
                List.of("ID", "Name", "SKU", "Category", "Price", "Stock Quantity"),
                page -> productRepository.findAll(spec, PageRequest.of(page, CsvExportUtil.DEFAULT_BATCH_SIZE, sort)),
                p -> List.of(
                        p.getId(),
                        p.getName(),
                        p.getSku(),
                        p.getCategory() != null ? p.getCategory().getName() : "",
                        p.getPrice(),
                        p.getStockQuantity()
                )
        );
    }

    @Transactional(readOnly = true)
    public ProductResponseDto getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        return mapToResponseDto(product);
    }

    @Transactional(readOnly = true)
    public List<ProductResponseDto> getLowStockProducts(Integer threshold) {
        if (threshold == null || threshold < 0) {
            throw new BadRequestException("Threshold must be zero or greater");
        }
        return productRepository.findByStockQuantityLessThanEqual(threshold)
                .stream()
                .map(this::mapToResponseDto)
                .toList();
    }

    @Transactional
    public ProductResponseDto restockProduct(Long id, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new BadRequestException("Quantity to add must be greater than zero!");
        }
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        long updatedStock = (long) product.getStockQuantity() + quantity;
        if (updatedStock > MAX_STOCK_QUANTITY) {
            throw new BadRequestException("Stock quantity cannot exceed " + MAX_STOCK_QUANTITY);
        }
        product.setStockQuantity((int) updatedStock);
        productRepository.save(product);
        stockMovementService.recordMovementForCurrentUser(
                product,
                StockMovementType.RESTOCK,
                quantity,
                product.getStockQuantity(),
                "Product restock"
        );
        return mapToResponseDto(product);
    }

    @Transactional
    public ProductResponseDto updateProduct(Long id, ProductRequestDto productRequestDto) {
        validateStockBounds(productRequestDto.getStockQuantity());
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        String sku = productRequestDto.getSku().trim();
        String name = productRequestDto.getName().trim();
        if (!product.getSku().equals(sku)
                && productRepository.existsBySku(sku)) {
            throw new DuplicateResourceException("SKU '" + sku + "' is already taken by another product!");
        }
        Category category = categoryRepository.findById(productRequestDto.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + productRequestDto.getCategoryId()));
        int previousStock = product.getStockQuantity();
        product.setName(name);
        product.setSku(sku);
        product.setPrice(productRequestDto.getPrice());
        product.setStockQuantity(productRequestDto.getStockQuantity());
        product.setCategory(category);
        Product updatedProduct = productRepository.save(product);
        int stockDelta = updatedProduct.getStockQuantity() - previousStock;
        if (stockDelta != 0) {
            stockMovementService.recordMovementForCurrentUser(
                    updatedProduct,
                    StockMovementType.ADJUSTMENT,
                    stockDelta,
                    updatedProduct.getStockQuantity(),
                    "Product update"
            );
        }
        return mapToResponseDto(updatedProduct);
    }

    @Transactional
    public void deleteProduct(Long id) {
        if (!productRepository.existsById(id)) {
            throw new ResourceNotFoundException("Product not found with id: " + id);
        }
        if (orderItemRepository.existsByProductId(id)) {
            throw new ConflictException("Cannot delete product with id " + id + " because it is referenced by existing orders");
        }
        if (productImageStorageService != null) {
            productRepository.findById(id).ifPresent(product -> {
                if (product.getImageKey() != null && !product.getImageKey().isBlank()) {
                    productImageStorageService.delete(id, product.getImageKey());
                }
            });
        }
        productRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponseDto> getProductByCategoryId(Long categoryId, Pageable pageable) {
        if (!categoryRepository.existsById(categoryId)) {
            throw new ResourceNotFoundException("Category not found with id: " + categoryId);
        }
        return productRepository.findByCategoryId(categoryId, pageable).map(this::mapToResponseDto);
    }

    private void validateStockBounds(Integer stockQuantity) {
        if (stockQuantity == null || stockQuantity < 0 || stockQuantity > MAX_STOCK_QUANTITY) {
            throw new BadRequestException("Stock quantity must be between 0 and " + MAX_STOCK_QUANTITY);
        }
    }

    public ProductResponseDto mapToResponseDto(Product product) {
        ProductResponseDto productResponseDto = new ProductResponseDto();
        productResponseDto.setId(product.getId());
        productResponseDto.setSku(product.getSku());
        productResponseDto.setName(product.getName());
        productResponseDto.setPrice(product.getPrice());
        productResponseDto.setStockQuantity(product.getStockQuantity());
        productResponseDto.setImageUrl(product.getImageUrl());
        if (product.getCategory() != null) {
            CategoryResponseDto categoryDto = new CategoryResponseDto();
            categoryDto.setId(product.getCategory().getId());
            categoryDto.setName(product.getCategory().getName());
            categoryDto.setDescription(product.getCategory().getDescription());
            productResponseDto.setCategory(categoryDto);
        }
        return productResponseDto;
    }
}
