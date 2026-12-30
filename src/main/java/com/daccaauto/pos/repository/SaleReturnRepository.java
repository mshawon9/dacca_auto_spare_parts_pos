package com.daccaauto.pos.repository;
public interface SaleReturnRepository extends org.springframework.data.jpa.repository.JpaRepository<com.daccaauto.pos.entity.SaleReturnEntity, Long> {
    java.util.List<com.daccaauto.pos.entity.SaleReturnEntity> findBySaleIdOrderByIdDesc(Long saleId);
}
