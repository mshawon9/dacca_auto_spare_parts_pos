package com.daccaauto.pos.service.serviceImpl;

import  com.daccaauto.pos.dto.category.ProductCategoryCreateRequest;
import  com.daccaauto.pos.dto.category.ProductCategoryResponse;
import  com.daccaauto.pos.dto.category.ProductCategoryUpdateRequest;
import  com.daccaauto.pos.entity.ProductCategoryEntity;
import  com.daccaauto.pos.exception.DuplicateResourceException;
import  com.daccaauto.pos.exception.ResourceNotFoundException;
import  com.daccaauto.pos.repository.BrandCategoryRepository;
import  com.daccaauto.pos.repository.ProductCategoryRepository;
import  com.daccaauto.pos.service.ProductCategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class ProductCategoryServiceImpl implements ProductCategoryService {

    private final ProductCategoryRepository categoryRepository;
    private final BrandCategoryRepository brandCategoryRepository;

    @Override
    @CacheEvict(cacheNames = {"productCategories", "brandsByCategory"}, allEntries = true)
    public ProductCategoryResponse create(ProductCategoryCreateRequest request) {
        String name = request.getName().trim();

        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("Category already exists: " + name);
        }

        ProductCategoryEntity entity = new ProductCategoryEntity();
        entity.setName(name);
        entity.setDescription(trimToNull(request.getDescription()));
        entity.setHideInInvoice(request.getHideInInvoice() != null && request.getHideInInvoice());
        entity.setActive(request.getActive() == null || request.getActive());

        try {
            ProductCategoryEntity saved = categoryRepository.save(entity);


            return map(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException(
                    "Cannot update this category because it is already linked with existing products or product groups."
            );
        }
    }

    @Override
    @CacheEvict(cacheNames = {"productCategories", "brandsByCategory"}, allEntries = true)
    public ProductCategoryResponse update(Long id, ProductCategoryUpdateRequest request) {
        ProductCategoryEntity entity = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + id));

        String name = request.getName().trim();

        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new DuplicateResourceException("Category already exists: " + name);
        }

        entity.setName(name);
        entity.setDescription(trimToNull(request.getDescription()));
        entity.setHideInInvoice(request.getHideInInvoice() != null && request.getHideInInvoice());
        entity.setActive(request.getActive() == null || request.getActive());

        ProductCategoryEntity saved = categoryRepository.save(entity);


        return map(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductCategoryResponse getById(Long id) {
        ProductCategoryEntity entity = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + id));

        return map(entity);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable("productCategories")
    public List<ProductCategoryResponse> getAll() {
        return categoryRepository.findAllByOrderByNameAsc()
                .stream()
                .map(this::map)
                .toList();
    }

    @Override
    @CacheEvict(cacheNames = {"productCategories", "brandsByCategory"}, allEntries = true)
    public void delete(Long id) {
        ProductCategoryEntity entity = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + id));

        brandCategoryRepository.deleteByCategory_Id(id);
        try {
            categoryRepository.delete(entity);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException(categoryInUseMessage());
        }
    }

    private String categoryInUseMessage() {
        return "Cannot delete this category because products or product groups are using it. Move those items to another category first.";
    }


    private ProductCategoryResponse map(ProductCategoryEntity entity) {
        return new ProductCategoryResponse(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.isHideInInvoice(),
                entity.isActive()
        );
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
