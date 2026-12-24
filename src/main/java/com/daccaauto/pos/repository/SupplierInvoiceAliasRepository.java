package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.SupplierInvoiceAliasEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SupplierInvoiceAliasRepository extends JpaRepository<SupplierInvoiceAliasEntity, Long> {
    List<SupplierInvoiceAliasEntity> findByAliasKey(String aliasKey);
    boolean existsBySupplierIdAndAliasKey(Long supplierId, String aliasKey);
}
