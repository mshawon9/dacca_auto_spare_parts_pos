package com.daccaauto.pos.service.serviceImpl;

import com.daccaauto.pos.dto.brand.BrandCreateRequest;
import com.daccaauto.pos.dto.brand.BrandResponse;
import com.daccaauto.pos.dto.brand.BrandUpdateRequest;
import com.daccaauto.pos.entity.BrandEntity;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.exception.ResourceNotFoundException;
import com.daccaauto.pos.repository.BrandRepository;
import com.daccaauto.pos.service.BrandService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class BrandServiceImpl implements BrandService {

    private final BrandRepository brandRepository;
    private final com.daccaauto.pos.repository.BrandCategoryRepository legacyMappings;

    @Override
    @CacheEvict(cacheNames = "brandsByCategory", allEntries = true)
    public BrandResponse create(BrandCreateRequest request) {
        if (brandRepository.existsByNameIgnoreCase(request.getName().trim())) {
            throw new DuplicateResourceException("Brand already exists: " + request.getName());
        }

        BrandEntity entity = new BrandEntity();
        entity.setName(request.getName().trim());
        entity.setCode(trimToNull(request.getCode()));
        entity.setActive(request.getActive() == null || request.getActive());

        return map(brandRepository.save(entity));
    }

    @Override
    @CacheEvict(cacheNames = "brandsByCategory", allEntries = true)
    public BrandResponse update(Long id, BrandUpdateRequest request) {
        BrandEntity entity = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found: " + id));

        if (brandRepository.existsByNameIgnoreCaseAndIdNot(request.getName().trim(), id)) {
            throw new DuplicateResourceException("Brand already exists: " + request.getName());
        }

        entity.setName(request.getName().trim());
        entity.setCode(trimToNull(request.getCode()));
        entity.setActive(request.getActive() == null || request.getActive());

        return map(brandRepository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public BrandResponse getById(Long id) {
        return map(brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found: " + id)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BrandResponse> getAll() {
        return brandRepository.findAll().stream().map(this::map)
            .sorted(java.util.Comparator.comparing(BrandResponse::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Override
    @CacheEvict(cacheNames = "brandsByCategory", allEntries = true)
    public void delete(Long id) {
        BrandEntity entity = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found: " + id));
        // Old category links must not block deletion of an otherwise unused brand.
        legacyMappings.deleteByBrand_Id(id);
        try {
            brandRepository.delete(entity);
            brandRepository.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("Cannot delete this brand because products are using it. Move those products to another brand first.");
        }
    }

    private BrandResponse map(BrandEntity entity) {
        return new BrandResponse(
                entity.getId(),
                entity.getName(),
                entity.getCode(),
                entity.isActive()
        );
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
