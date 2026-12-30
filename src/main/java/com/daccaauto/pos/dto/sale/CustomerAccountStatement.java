package com.daccaauto.pos.dto.sale;

import com.daccaauto.pos.entity.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CustomerAccountStatement(Long customerId, String customerName, String address, String trn,
    String type, LocalDate fromDate, LocalDate toDate, BigDecimal openingBalance, BigDecimal invoiced,
    BigDecimal received, BigDecimal closingBalance, List<CustomerLedgerRow> entries, List<Receipt> receipts,
    List<Invoice> outstandingInvoices, List<BigDecimal> aging) {
    public record Receipt(LocalDate date, String reference, PaymentMethod method, LocalDate chequeDate,
                          String chequeNumber, String allocations, String note, BigDecimal amount) { }
    public record Invoice(Long id, String invoiceNo, LocalDate date, String reference, LocalDate dueDate,
                          BigDecimal total, BigDecimal paid, BigDecimal balance) { }
}
