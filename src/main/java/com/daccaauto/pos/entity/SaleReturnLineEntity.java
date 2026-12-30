package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter @Setter @Entity
@Table(name = "sale_return_lines")
public class SaleReturnLineEntity extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(nullable = false) private SaleReturnEntity saleReturn;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(nullable = false) private SaleLineEntity saleLine;
    @Column(nullable = false, precision = 19, scale = 3) private BigDecimal quantity;
    @Column(nullable = false, precision = 19, scale = 2) private BigDecimal refundAmount;
    @Column(nullable = false, precision = 19, scale = 2) private BigDecimal vatAmount;
}
