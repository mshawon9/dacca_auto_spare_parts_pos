package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "sale_lines")
public class SaleLineEntity extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private SaleEntity sale;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private ProductEntity product;

    @NotNull
    @Column(nullable = false, precision = 19, scale = 3)
    private BigDecimal quantity;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(length = 3)
    private PurchaseUnit saleUnit;

    private Integer piecesPerUnit;

    public PurchaseUnit getSaleUnit() { return saleUnit == null ? PurchaseUnit.PC : saleUnit; }
    public Integer getPiecesPerUnit() { return piecesPerUnit == null ? 1 : piecesPerUnit; }

    @NotNull
    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "cost_price", precision = 19, scale = 2)
    private BigDecimal costPrice;

    @NotNull
    @Column(name = "line_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineTotal;

    @Column(precision = 19, scale = 3)
    private BigDecimal returnedQuantity;
    public BigDecimal getReturnedQuantity() { return returnedQuantity == null ? BigDecimal.ZERO : returnedQuantity; }
}
