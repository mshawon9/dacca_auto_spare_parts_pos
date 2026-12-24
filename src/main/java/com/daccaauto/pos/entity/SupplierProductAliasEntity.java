package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "supplier_product_aliases", uniqueConstraints = @UniqueConstraint(
    name = "uk_supplier_product_alias", columnNames = {"supplier_id", "product_id", "alias_kind", "alias_key"}),
    indexes = @Index(name = "idx_supplier_product_alias_lookup", columnList = "supplier_id,alias_key"))
public class SupplierProductAliasEntity extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private SupplierEntity supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private ProductEntity product;

    @Column(name = "alias_kind", nullable = false, length = 8)
    private String aliasKind;

    @Column(name = "alias_key", nullable = false, length = 200)
    private String aliasKey;

    @Column(name = "invoice_value", nullable = false, length = 200)
    private String invoiceValue;
}
