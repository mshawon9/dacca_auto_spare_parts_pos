package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "supplier_invoice_identities", uniqueConstraints = @UniqueConstraint(name = "uk_supplier_invoice_trn", columnNames = "trn_key"))
public class SupplierInvoiceIdentityEntity extends BaseEntity {
    @Column(name = "trn_key", nullable = false, length = 50)
    private String trnKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private SupplierEntity supplier;
}
