package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.SupplierInvoiceIdentityEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SupplierInvoiceIdentityRepository extends JpaRepository<SupplierInvoiceIdentityEntity, Long> {
    Optional<SupplierInvoiceIdentityEntity> findByTrnKey(String trnKey);
}
