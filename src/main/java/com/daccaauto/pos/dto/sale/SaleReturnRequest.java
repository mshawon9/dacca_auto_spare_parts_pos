package com.daccaauto.pos.dto.sale;

import com.daccaauto.pos.entity.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter @Setter
public class SaleReturnRequest {
    @NotNull private Long version;
    @NotNull private LocalDate returnDate;
    @NotBlank @Size(max = 250) private String reason;
    @NotNull private PaymentMethod refundMethod;
    @NotEmpty @Size(max = 500) @Valid private List<Line> lines;
    public record Line(@NotNull Long lineId, @NotNull @Positive BigDecimal quantity) { }
}
