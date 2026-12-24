package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "supplier_invoice_aliases", uniqueConstraints = @UniqueConstraint(
    name = "uk_supplier_invoice_alias", columnNames = {"supplier_id", "alias_key"}),
    indexes = @Index(name = "idx_supplier_invoice_alias_lookup", columnList = "alias_key"))
public class SupplierInvoiceAliasEntity extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private SupplierEntity supplier;

    @Column(name = "alias_key", nullable = false, length = 150)
    private String aliasKey;
}
