package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.ProductSupplierEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductSupplierRepository extends JpaRepository<ProductSupplierEntity, Long> {

    @org.springframework.data.jpa.repository.Query("""
        select mapping from ProductSupplierEntity mapping
        join fetch mapping.product p join fetch p.brand join fetch p.category
        where mapping.supplier.id = :supplierId and mapping.active = true and p.active = true
        and lower(mapping.supplierProductCode) like :pattern escape '!'
        order by p.name, p.id
        """)
    List<ProductSupplierEntity> searchPurchaseSupplierCodes(Long supplierId, String pattern,
        org.springframework.data.domain.Pageable pageable);

    boolean existsByProductIdAndSupplierId(Long productId, Long supplierId);

    boolean existsByProductIdAndSupplierIdAndIdNot(Long productId, Long supplierId, Long id);

    List<ProductSupplierEntity> findByProductIdOrderBySupplierNameAsc(Long productId);

    List<ProductSupplierEntity> findBySupplierIdOrderByProductNameAsc(Long supplierId);

    Optional<ProductSupplierEntity> findByProductIdAndSupplierId(Long productId, Long supplierId);

    @org.springframework.data.jpa.repository.Query("""
        select p from ProductSupplierEntity mapping
        join mapping.product p join fetch p.brand b
        where mapping.supplier.id = :supplierId and mapping.active = true and p.active = true
        and (function('regexp_replace', lower(mapping.supplierProductCode), '[[:space:]]+', '') = :code
          or exists (select alias.id from SupplierProductAliasEntity alias
              where alias.supplier.id = :supplierId and alias.product.id = p.id and alias.aliasKind in ('CODE', 'REF') and alias.aliasKey = :code))
        order by p.id
        """)
    List<com.daccaauto.pos.entity.ProductEntity> matchInvoiceSupplierCode(Long supplierId, String code,
        org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("""
        select p from ProductSupplierEntity mapping join mapping.product p join fetch p.brand
        where mapping.supplier.id = :supplierId and mapping.active = true and p.active = true
        and (function('regexp_replace', lower(mapping.invoiceItemName), '[[:space:]]+', '') = :code
          or exists (select alias.id from SupplierProductAliasEntity alias
              where alias.supplier.id = :supplierId and alias.product.id = p.id and alias.aliasKind = 'NAME' and alias.aliasKey = :code))
        order by p.id
        """)
    List<com.daccaauto.pos.entity.ProductEntity> matchInvoiceSupplierName(Long supplierId, String code,
        org.springframework.data.domain.Pageable pageable);
}
