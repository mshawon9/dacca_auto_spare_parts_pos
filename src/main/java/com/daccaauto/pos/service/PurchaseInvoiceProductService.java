package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.brand.BrandCategoryCreateRequest;
import com.daccaauto.pos.dto.brand.BrandCategoryUpdateRequest;
import com.daccaauto.pos.dto.product.ProductCreateRequest;
import com.daccaauto.pos.dto.product.ProductResponse;
import com.daccaauto.pos.repository.BrandCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurchaseInvoiceProductService {
    private final ProductService products;
    private final BrandCategoryRepository mappings;
    private final BrandCategoryService brands;
    private final com.daccaauto.pos.repository.BrandRepository brandRepository;
    private final com.daccaauto.pos.repository.ProductCategoryRepository categoryRepository;
    private final com.daccaauto.pos.repository.ProductRepository productRepository;
    private final BrandService brandService;
    private final ProductCategoryService categoryService;

    @Transactional
    public ProductResponse create(ProductCreateRequest request) {
        if (request.getAlternativePartNumber() != null && java.util.Arrays.stream(request.getAlternativePartNumber().split(","))
            .anyMatch(part -> part.trim().length() > 100)) {
            throw new com.daccaauto.pos.exception.DuplicateResourceException("Each alternative part number must be 100 characters or fewer.");
        }
        if (request.getCategoryId() == null) {
            request.setCategoryId(categoryRepository.findByNameIgnoreCase("GENERIC").map(c -> c.getId()).orElseGet(() -> {
                var input = new com.daccaauto.pos.dto.category.ProductCategoryCreateRequest();
                input.setName("GENERIC");
                return categoryService.create(input).id();
            }));
        }
        if (request.getBrandId() == null) {
            request.setBrandId(brandRepository.findByNameIgnoreCase("GENERIC").map(b -> b.getId()).orElseGet(() -> {
                var input = new com.daccaauto.pos.dto.brand.BrandCreateRequest();
                input.setName("GENERIC");
                return brandService.create(input).id();
            }));
        }
        if (request.getPartNumber() == null || request.getPartNumber().isBlank()) {
            String category = categoryRepository.findById(request.getCategoryId()).orElseThrow().getName();
            String brand = brandRepository.findById(request.getBrandId()).orElseThrow().getName();
            request.setPartNumber(generatePartNumber(category, brand, request.getName(), productRepository::existsByNormalizedPartNumber));
        } else if (!request.getPartNumber().matches("[A-Za-z0-9._/\\-]+")) {
            throw new com.daccaauto.pos.exception.DuplicateResourceException("Part number cannot contain spaces or unsupported characters.");
        }
        if (!mappings.existsByBrandIdAndCategoryIdAndActiveTrue(request.getBrandId(), request.getCategoryId())) {
            var existing = mappings.findByCategory_Id(request.getCategoryId()).stream()
                .filter(m -> m.getBrand().getId().equals(request.getBrandId())).findFirst();
            if (existing.isPresent()) {
                var update = new BrandCategoryUpdateRequest();
                update.setBrandId(request.getBrandId());
                update.setCategoryId(request.getCategoryId());
                update.setDisplayOrder(existing.get().getDisplayOrder());
                update.setActive(true);
                brands.update(existing.get().getId(), update);
            } else {
                var mapping = new BrandCategoryCreateRequest();
                mapping.setBrandId(request.getBrandId());
                mapping.setCategoryId(request.getCategoryId());
                brands.create(mapping);
            }
        }
        return products.create(request);
    }

    @Transactional(readOnly = true)
    public String suggestPartNumber(String name, Long categoryId, Long brandId, boolean regenerate) {
        String category = categoryId == null ? "GENERIC" : categoryRepository.findById(categoryId)
            .orElseThrow(() -> new com.daccaauto.pos.exception.ResourceNotFoundException("Category not found")).getName();
        String brand = brandId == null ? "GENERIC" : brandRepository.findById(brandId)
            .orElseThrow(() -> new com.daccaauto.pos.exception.ResourceNotFoundException("Brand not found")).getName();
        return generatePartNumber(category, brand, name + (regenerate ? "#" + java.util.UUID.randomUUID() : ""),
            productRepository::existsByNormalizedPartNumber);
    }

    static String generatePartNumber(String category, String brand, String name, java.util.function.Predicate<String> exists) {
        String seed = (category.strip() + "\n" + brand.strip() + "\n" + name.strip()).toUpperCase(java.util.Locale.ROOT);
        for (int attempt = 0; attempt < 100; attempt++) {
            var crc = new java.util.zip.CRC32();
            crc.update((seed + "\n" + attempt).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String candidate = String.format(java.util.Locale.ROOT, "PN%08X", crc.getValue());
            if (!exists.test(candidate)) return candidate;
        }
        throw new com.daccaauto.pos.exception.DuplicateResourceException("Could not assign a part number. Enter one manually.");
    }
}
