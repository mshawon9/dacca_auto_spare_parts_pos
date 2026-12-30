package com.daccaauto.pos.dto.sale;

import com.daccaauto.pos.entity.PurchaseUnit;
import com.daccaauto.pos.entity.VatMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter @Setter
public class SaleEditRequest {
    @NotNull private Long version;
    @NotNull private Long customerId;
    @NotNull private LocalDate saleDate;
    @Size(max = 250) private String reference;
    @NotNull private VatMode vatMode;
    @NotEmpty @Size(max = 500) @Valid private List<Line> lines;
    public record Line(Long id, @NotNull Long productId, @NotNull @Positive BigDecimal quantity,
                       @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal unitPrice,
                       @NotNull PurchaseUnit saleUnit, @NotNull @Min(1) @Max(1000000) Integer piecesPerUnit) { }
}
