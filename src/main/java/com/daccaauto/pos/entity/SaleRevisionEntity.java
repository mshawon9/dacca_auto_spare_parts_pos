package com.daccaauto.pos.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter @Entity
@Table(name = "sale_revisions")
public class SaleRevisionEntity extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false)
    private SaleEntity sale;
    @Column(nullable = false, length = 100)
    private String changedBy;
    @Lob @Column(nullable = false)
    private String beforeSnapshot;
    @Lob @Column(nullable = false)
    private String afterSnapshot;
}
