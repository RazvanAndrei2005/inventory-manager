package com.inventory.manager.service;

import com.inventory.manager.dto.CategoryRequestDto;
import com.inventory.manager.dto.CategoryResponseDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.exception.ConflictException;
import com.inventory.manager.exception.DuplicateResourceException;
import com.inventory.manager.exception.ResourceNotFoundException;
import com.inventory.manager.repository.CategoryRepository;
import com.inventory.manager.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public CategoryResponseDto createCategory(CategoryRequestDto categoryRequestDto) {
        String trimmedName = categoryRequestDto.getName().trim();
        String trimmedDesc = categoryRequestDto.getDescription() != null
                ? categoryRequestDto.getDescription().trim()
                : null;
        if (categoryRepository.existsByName(trimmedName)) {
            throw new DuplicateResourceException("Category with name " + trimmedName + " already exists");
        }
        Category category = new Category();
        category.setName(trimmedName);
        category.setDescription(trimmedDesc);
        Category savedCategory = categoryRepository.save(category);
        return mapToCategoryDto(savedCategory);
    }

    @Transactional(readOnly = true)
    public Page<CategoryResponseDto> getAllCategories(Pageable pageable) {
        return categoryRepository.findAll(pageable)
                .map(this::mapToCategoryDto);
    }

    @Transactional(readOnly = true)
    public CategoryResponseDto getCategoryById(Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        return mapToCategoryDto(category);
    }

    @Transactional
    public CategoryResponseDto updateCategory(Long id, CategoryRequestDto categoryRequestDto) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        String trimmedName = categoryRequestDto.getName().trim();
        String trimmedDesc = categoryRequestDto.getDescription() != null
                ? categoryRequestDto.getDescription().trim()
                : null;
        if (!category.getName().equals(trimmedName) && categoryRepository.existsByName(trimmedName)) {
            throw new DuplicateResourceException("Category with name " + trimmedName + " already exists");
        }
        category.setName(trimmedName);
        category.setDescription(trimmedDesc);
        Category updatedCategory = categoryRepository.save(category);
        return mapToCategoryDto(updatedCategory);
    }

    @Transactional
    public void deleteCategory(Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        if (productRepository.existsByCategoryId(id)) {
            throw new ConflictException("Cannot delete category with id " + id + " because it still has associated products");
        }
        categoryRepository.delete(category);
    }

    public CategoryResponseDto mapToCategoryDto(Category category) {
        CategoryResponseDto categoryResponseDto = new CategoryResponseDto();
        categoryResponseDto.setId(category.getId());
        categoryResponseDto.setName(category.getName());
        categoryResponseDto.setDescription(category.getDescription());
        return categoryResponseDto;
    }
}
