package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter @Setter @Entity
@Table(name = "sale_returns")
public class SaleReturnEntity extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "sale_id", nullable = false)
    private SaleEntity sale;
    @Column(nullable = false) private LocalDate returnDate;
    @Column(nullable = false, precision = 19, scale = 2) private BigDecimal refundAmount;
    @Column(nullable = false, precision = 19, scale = 2) private BigDecimal vatAmount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private PaymentMethod refundMethod;
    @Column(nullable = false, length = 250) private String reason;
    @Column(nullable = false, length = 100) private String recordedBy;
    @OneToMany(mappedBy = "saleReturn", cascade = CascadeType.ALL)
    private List<SaleReturnLineEntity> lines = new ArrayList<>();
}
