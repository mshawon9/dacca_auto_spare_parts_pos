package com.daccaauto.pos.dto.purchase;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class PurchaseOrderRequest {

    private Long id;

    @NotNull
    private Long supplierId;

    @NotNull
    private Long storeId;

    @NotNull
    private LocalDate purchaseDate = LocalDate.now();

    @NotBlank
    @Size(max = 80)
    private String invoiceId;

    @Size(max = 150)
    private String invoiceSupplierName;
    @Size(max = 100)
    private String invoiceSupplierContactPerson;
    @Size(max = 30)
    private String invoiceSupplierPhone;
    @Size(max = 120)
    private String invoiceSupplierEmail;
    @Size(max = 255)
    private String invoiceSupplierAddress;
    @Size(max = 50)
    private String invoiceSupplierTrnNumber;

    @Valid
    private List<Line> lines = new ArrayList<>();

    @Getter
    @Setter
    public static class Line {
        private Long id;

        private Long productId;

        private String productText;

        @Size(max = 100)
        private String supplierProductCode;

        @Size(max = 200)
        private String invoiceItemName;

        private BigDecimal quantity;

        private com.daccaauto.pos.entity.PurchaseUnit purchaseUnit = com.daccaauto.pos.entity.PurchaseUnit.PC;

        private Integer piecesPerUnit = 1;

        private BigDecimal unitPrice;

        private BigDecimal taxPercent;
    }
}
