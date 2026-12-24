package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.ProductEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<ProductEntity, Long> {

    long countByActiveTrue();

    @Query("select p from ProductEntity p join fetch p.brand b where p.active = true and lower(trim(p.barcode)) = :barcode and (:brand is null or lower(b.name) = :brand) order by p.id")
    List<ProductEntity> matchInvoiceBarcode(String barcode, String brand, Pageable pageable);

    @Query("""
        select p from ProductEntity p join fetch p.brand b where p.active = true
        and (p.normalizedPartNumber = :part or exists (select alt.id from ProductAlternativePartNumberEntity alt
            where alt.product.id = p.id and function('regexp_replace', upper(alt.partNumber), '[[:space:]_./-]+', '') = :part))
        and (:brand is null or lower(b.name) = :brand) order by p.id
        """)
    List<ProductEntity> matchInvoicePart(String part, String brand, Pageable pageable);

    @Query("select p from ProductEntity p join fetch p.brand b where p.active = true and lower(p.sku) = :sku and (:brand is null or lower(b.name) = :brand) order by p.id")
    List<ProductEntity> matchInvoiceSku(String sku, String brand, Pageable pageable);

    @Query("""
        select p from ProductEntity p join fetch p.brand b join fetch p.category c
        where p.active = true and (:brand is null or lower(b.name) = :brand)
          and (lower(trim(p.name)) = :name
            or (lower(substring(p.name, 1, length(c.name) + 1)) = concat(lower(c.name), ' ')
              and lower(trim(substring(p.name, length(c.name) + 2))) = :name))
        order by p.id
        """)
    List<ProductEntity> matchInvoiceName(String name, String brand, Pageable pageable);

    @Query("""
        select p from ProductEntity p join fetch p.brand b
        where p.active = true and lower(p.name) like :pattern
          and (:brand is null or lower(b.name) = :brand)
        order by p.name, p.id
        """)
    List<ProductEntity> matchInvoiceDescription(String pattern, String brand, Pageable pageable);

    @Query("""
        select p from ProductEntity p join fetch p.brand b
        where p.active = true and length(trim(p.name)) >= 4
          and locate(lower(trim(p.name)), :invoiceName) > 0
          and (:brand is null or lower(b.name) = :brand)
        order by length(p.name) desc, p.id
        """)
    List<ProductEntity> matchInvoiceContainedName(String invoiceName, String brand, Pageable pageable);

    boolean existsByBrandIdAndNormalizedPartNumber(Long brandId, String normalizedPartNumber);

    boolean existsByNormalizedPartNumber(String normalizedPartNumber);

    boolean existsByBrandIdAndNormalizedPartNumberAndIdNot(Long brandId, String normalizedPartNumber, Long id);

    Optional<ProductEntity> findByBrandIdAndNormalizedPartNumber(Long brandId, String normalizedPartNumber);

    boolean existsByBarcode(String barcode);

    Optional<ProductEntity> findByBarcodeAndActiveTrue(String barcode);

    boolean existsByBarcodeAndIdNot(String barcode, Long id);

    long countByCategoryId(Long categoryId);

    Optional<ProductEntity> findTopByOrderByCreatedAtDescIdDesc();

    @Query("""
        select p
        from ProductEntity p
        join p.brand b
        where p.productGroup.id = :productGroupId
        order by b.name asc, p.partNumber asc
        """)
    List<ProductEntity> findByProductGroupIdOrderByBrandNameAscPartNumberAsc(Long productGroupId);

    @Query(
        value = """
            select p.id as productId,
                   p.name as productName,
                   p.part_number as partNumber,
                   coalesce(p.reorder_level, 2) as reorderLevel,
                   coalesce(sum(ps.quantity), 0) as totalQuantity
            from products p
            left join product_stocks ps on ps.product_id = p.id
            where p.active = true
            group by p.id, p.name, p.part_number, p.reorder_level
            having coalesce(sum(ps.quantity), 0) <= coalesce(p.reorder_level, 2)
            order by coalesce(sum(ps.quantity), 0) asc, p.name asc
            """,
        nativeQuery = true
    )
    List<ReorderLevelProjection> findProductsAtOrBelowReorderLevel(Pageable pageable);

    @Query(
        value = """
            select count(*)
            from (
                select p.id
                from products p
                left join product_stocks ps on ps.product_id = p.id
                where p.active = true
                group by p.id, p.reorder_level
                having coalesce(sum(ps.quantity), 0) <= coalesce(p.reorder_level, 2)
            ) reorder_products
            """,
        nativeQuery = true
    )
    long countProductsAtOrBelowReorderLevel();

    interface ReorderLevelProjection {
        Long getProductId();
        String getProductName();
        String getPartNumber();
        BigDecimal getReorderLevel();
        BigDecimal getTotalQuantity();
    }

    @Query("""
        select distinct p
        from ProductEntity p
        left join p.category category
        left join ProductApplicationEntity pa on pa.product.id = p.id
        left join pa.vehicleApplication va
        left join va.vehicleMake vmake
        left join va.vehicleModel vmodel
        left join ProductAlternativePartNumberEntity alt on alt.product.id = p.id
        where (:keywordPattern is null or
               lower(p.name) like :keywordPattern or
               lower(category.name) like :keywordPattern or
               lower(coalesce(p.specLabel, '')) like :keywordPattern or
               lower(cast(p.position as string)) like :keywordPattern or
               lower(coalesce(p.dimension, '')) like :keywordPattern or
               lower(coalesce(p.sku, '')) like :keywordPattern or
               lower(p.partNumber) like :keywordPattern or
               lower(coalesce(p.alternativePartNumber, '')) like :keywordPattern or
               lower(coalesce(alt.partNumber, '')) like :keywordPattern or
               lower(coalesce(p.barcode, '')) like :keywordPattern or
               lower(coalesce(va.displayName, '')) like :keywordPattern or
               (:applicationYear is not null
                   and (:applicationKeywordPattern is null or
                       lower(coalesce(va.displayName, '')) like :applicationKeywordPattern
                       or lower(coalesce(vmake.name, '')) like :applicationKeywordPattern
                       or lower(coalesce(vmodel.name, '')) like :applicationKeywordPattern)
                   and (:applicationYear >= coalesce(va.yearFrom, :applicationYear))
                   and (:applicationYear <= coalesce(va.yearTo, :applicationYear))))
          and (:categoryId is null or p.category.id = :categoryId)
          and (:brandId is null or p.brand.id = :brandId)
          and (:applicationId is null or va.id = :applicationId)
          and (:makeId is null or vmake.id = :makeId)
          and (:active is null or p.active = :active)
        order by p.name asc, p.partNumber asc
        """)
    List<ProductEntity> search(@Param("keywordPattern") String keywordPattern,
                               @Param("applicationKeywordPattern") String applicationKeywordPattern,
                               @Param("applicationYear") Integer applicationYear,
                               @Param("categoryId") Long categoryId,
                               @Param("brandId") Long brandId,
                               @Param("applicationId") Long applicationId,
                               @Param("makeId") Long makeId,
                               @Param("active") Boolean active);

    @Query(
        value = """
            select distinct p
            from ProductEntity p
            left join ProductApplicationEntity pa on pa.product.id = p.id
            left join pa.vehicleApplication va
            left join va.vehicleMake vmake
            left join va.vehicleModel vmodel
            left join ProductAlternativePartNumberEntity alt on alt.product.id = p.id
            where (:keywordPattern is null or
                   lower(p.name) like :keywordPattern or
                   lower(coalesce(p.specLabel, '')) like :keywordPattern or
                   lower(cast(p.position as string)) like :keywordPattern or
                   lower(coalesce(p.dimension, '')) like :keywordPattern or
                   lower(coalesce(p.sku, '')) like :keywordPattern or
                   lower(p.partNumber) like :keywordPattern or
                   lower(coalesce(p.alternativePartNumber, '')) like :keywordPattern or
                   lower(coalesce(alt.partNumber, '')) like :keywordPattern or
                   lower(coalesce(p.barcode, '')) like :keywordPattern or
                   lower(coalesce(va.displayName, '')) like :keywordPattern or
                   (:applicationYear is not null
                       and (:applicationKeywordPattern is null or
                           lower(coalesce(va.displayName, '')) like :applicationKeywordPattern
                           or lower(coalesce(vmake.name, '')) like :applicationKeywordPattern
                           or lower(coalesce(vmodel.name, '')) like :applicationKeywordPattern)
                       and (:applicationYear >= coalesce(va.yearFrom, :applicationYear))
                       and (:applicationYear <= coalesce(va.yearTo, :applicationYear))))
              and (:categoryId is null or p.category.id = :categoryId)
              and (:brandId is null or p.brand.id = :brandId)
              and (:applicationId is null or va.id = :applicationId)
              and (:makeId is null or vmake.id = :makeId)
              and (:active is null or p.active = :active)
            """,
        countQuery = """
            select count(distinct p.id)
            from ProductEntity p
            left join ProductApplicationEntity pa on pa.product.id = p.id
            left join pa.vehicleApplication va
            left join va.vehicleMake vmake
            left join va.vehicleModel vmodel
            left join ProductAlternativePartNumberEntity alt on alt.product.id = p.id
            where (:keywordPattern is null or
                   lower(p.name) like :keywordPattern or
                   lower(coalesce(p.specLabel, '')) like :keywordPattern or
                   lower(cast(p.position as string)) like :keywordPattern or
                   lower(coalesce(p.dimension, '')) like :keywordPattern or
                   lower(coalesce(p.sku, '')) like :keywordPattern or
                   lower(p.partNumber) like :keywordPattern or
                   lower(coalesce(p.alternativePartNumber, '')) like :keywordPattern or
                   lower(coalesce(alt.partNumber, '')) like :keywordPattern or
                   lower(coalesce(p.barcode, '')) like :keywordPattern or
                   lower(coalesce(va.displayName, '')) like :keywordPattern or
                   (:applicationYear is not null
                       and (:applicationKeywordPattern is null or
                           lower(coalesce(va.displayName, '')) like :applicationKeywordPattern
                           or lower(coalesce(vmake.name, '')) like :applicationKeywordPattern
                           or lower(coalesce(vmodel.name, '')) like :applicationKeywordPattern)
                       and (:applicationYear >= coalesce(va.yearFrom, :applicationYear))
                       and (:applicationYear <= coalesce(va.yearTo, :applicationYear))))
              and (:categoryId is null or p.category.id = :categoryId)
              and (:brandId is null or p.brand.id = :brandId)
              and (:applicationId is null or va.id = :applicationId)
              and (:makeId is null or vmake.id = :makeId)
              and (:active is null or p.active = :active)
            """
    )
    Page<ProductEntity> searchPage(@Param("keywordPattern") String keywordPattern,
                                   @Param("applicationKeywordPattern") String applicationKeywordPattern,
                                   @Param("applicationYear") Integer applicationYear,
                                   @Param("categoryId") Long categoryId,
                                   @Param("brandId") Long brandId,
                                   @Param("applicationId") Long applicationId,
                                   @Param("makeId") Long makeId,
                                   @Param("active") Boolean active,
                                   Pageable pageable);

    @Query(
        value = """
            select distinct p
            from ProductEntity p
            left join ProductApplicationEntity pa on pa.product.id = p.id
            left join pa.vehicleApplication va
            left join ProductAlternativePartNumberEntity alt on alt.product.id = p.id
            where (:keywordPattern is null or
                   lower(p.name) like :keywordPattern or
                   lower(coalesce(p.specLabel, '')) like :keywordPattern or
                   lower(cast(p.position as string)) like :keywordPattern or
                   lower(coalesce(p.dimension, '')) like :keywordPattern or
                   lower(coalesce(p.sku, '')) like :keywordPattern or
                   lower(p.partNumber) like :keywordPattern or
                   lower(coalesce(p.alternativePartNumber, '')) like :keywordPattern or
                   lower(coalesce(alt.partNumber, '')) like :keywordPattern or
                   lower(coalesce(p.barcode, '')) like :keywordPattern or
                   lower(coalesce(va.displayName, '')) like :keywordPattern)
              and (:categoryId is null or p.category.id = :categoryId)
              and p.active = true
            """,
        countQuery = """
            select count(distinct p.id)
            from ProductEntity p
            left join ProductApplicationEntity pa on pa.product.id = p.id
            left join pa.vehicleApplication va
            left join ProductAlternativePartNumberEntity alt on alt.product.id = p.id
            where (:keywordPattern is null or
                   lower(p.name) like :keywordPattern or
                   lower(coalesce(p.specLabel, '')) like :keywordPattern or
                   lower(cast(p.position as string)) like :keywordPattern or
                   lower(coalesce(p.dimension, '')) like :keywordPattern or
                   lower(coalesce(p.sku, '')) like :keywordPattern or
                   lower(p.partNumber) like :keywordPattern or
                   lower(coalesce(p.alternativePartNumber, '')) like :keywordPattern or
                   lower(coalesce(alt.partNumber, '')) like :keywordPattern or
                   lower(coalesce(p.barcode, '')) like :keywordPattern or
                   lower(coalesce(va.displayName, '')) like :keywordPattern)
              and (:categoryId is null or p.category.id = :categoryId)
              and p.active = true
            """
    )
    Page<ProductEntity> searchInventoryPage(@Param("keywordPattern") String keywordPattern,
                                            @Param("categoryId") Long categoryId,
                                            Pageable pageable);
}
