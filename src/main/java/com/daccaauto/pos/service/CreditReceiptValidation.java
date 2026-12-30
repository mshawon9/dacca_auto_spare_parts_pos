package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.CreditCollectionRequest;
import com.daccaauto.pos.entity.PaymentMethod;
import com.daccaauto.pos.exception.DuplicateResourceException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public final class CreditReceiptValidation {
    private CreditReceiptValidation() { }
    public record Receipt(BigDecimal amount, LocalDate date, PaymentMethod method) { }
    public static Receipt validate(CreditCollectionRequest request) {
        BigDecimal amount = request.getAmount();
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2 || (long) amount.precision() - amount.scale() > 17)
            throw new DuplicateResourceException("Enter a positive payment amount with at most two decimals.");
        LocalDate date = request.getReceiveDate() == null ? LocalDate.now() : request.getReceiveDate();
        if (date.isAfter(LocalDate.now())) throw new DuplicateResourceException("Payment receive date cannot be in the future. Use Cheque Date for a post-dated cheque.");
        PaymentMethod method = request.getPaymentMethod() == null ? PaymentMethod.CASH : request.getPaymentMethod();
        if (method == PaymentMethod.CREDIT) throw new DuplicateResourceException("Choose how the payment was received, not Credit.");
        if (request.getChequeNumber() != null && request.getChequeNumber().length() > 80) throw new DuplicateResourceException("Cheque number must be 80 characters or fewer.");
        if (request.getNote() != null && request.getNote().length() > 250) throw new DuplicateResourceException("Payment reference must be 250 characters or fewer.");
        if (method == PaymentMethod.CHEQUE && (request.getChequeNumber() == null || request.getChequeNumber().isBlank() || request.getChequeDate() == null))
            throw new DuplicateResourceException("Cheque number and cheque date are required.");
        return new Receipt(amount.setScale(2, RoundingMode.UNNECESSARY), date, method);
    }
}
