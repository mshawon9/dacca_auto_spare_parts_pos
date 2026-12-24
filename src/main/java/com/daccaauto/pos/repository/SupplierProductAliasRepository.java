package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.SupplierProductAliasEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierProductAliasRepository extends JpaRepository<SupplierProductAliasEntity, Long> {
    boolean existsBySupplierIdAndProductIdAndAliasKindAndAliasKey(Long supplierId, Long productId, String aliasKind, String aliasKey);
}
