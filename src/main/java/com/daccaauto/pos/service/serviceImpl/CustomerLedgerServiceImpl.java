package com.daccaauto.pos.service.serviceImpl;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.repository.*;
import com.daccaauto.pos.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service @RequiredArgsConstructor @Transactional
public class CustomerLedgerServiceImpl implements CustomerLedgerService {
    private final SaleRepository saleRepository;
    private final SalePaymentRepository salePaymentRepository;
    private final CustomerStatementService statements;
    private final CustomerRepository customers;

    @Override @Transactional(readOnly = true)
    public List<CustomerLedgerRow> ledger(Long customerId, LocalDate from, LocalDate to, String type, YearMonth month) {
        return statements.build(customerId, from, to, type, month).entries();
    }

    @Override @Transactional(readOnly = true)
    public CustomerLedgerSummary summarize(Long customerId, LocalDate from, LocalDate to, String type, YearMonth month) {
        var statement = statements.build(customerId, from, to, type, month);
        return new CustomerLedgerSummary(statement.customerName(), statement.invoiced(), statement.received(), statement.closingBalance());
    }

    @Override
    public void collectCustomerPayment(Long customerId, String type, YearMonth month, CreditCollectionRequest request) {
        if (customerId == null) throw new DuplicateResourceException("Select a customer before receiving payment.");
        String normalized = CustomerStatementService.normalizeType(type);
        var receipt = CreditReceiptValidation.validate(request);
        String userNote = trim(request.getNote());
        String note = "monthly".equals(normalized) ? "Statement MS-" + customerId + "-" + (month == null ? YearMonth.now() : month).atEndOfMonth()
            + (userNote == null ? "" : " | " + userNote) : userNote;
        if (note != null && note.length() > 250) throw new DuplicateResourceException("Payment reference is too long after adding the statement reference. Use a shorter bank/reference note.");
        customers.findForUpdate(customerId).orElseThrow(() -> new com.daccaauto.pos.exception.ResourceNotFoundException("Customer not found."));
        String token = request.getCollectionToken();
        try {
            token = token == null || token.isBlank() ? UUID.randomUUID().toString() : UUID.fromString(token).toString();
        } catch (IllegalArgumentException ex) { throw new DuplicateResourceException("Invalid receipt request. Reload the statement before collecting."); }
        String reference = "COL-" + token;
        LocalDate cutoff = "monthly".equals(normalized) ? (month == null ? YearMonth.now() : month).atEndOfMonth() : LocalDate.now();
        var previous = salePaymentRepository.findByCollectionReference(reference);
        if (!previous.isEmpty()) {
            BigDecimal recorded = previous.stream().map(SalePaymentEntity::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean same = recorded.compareTo(receipt.amount()) == 0 && previous.stream().allMatch(p ->
                p.getSale().getCustomer() != null && p.getSale().getCustomer().getId().equals(customerId)
                    && p.getReceiveDate().equals(receipt.date()) && p.getPaymentMethod() == receipt.method()
                    && !p.getSale().getSaleDate().isAfter(cutoff)
                    && java.util.Objects.equals(p.getNote(), note)
                    && (receipt.method() != PaymentMethod.CHEQUE || java.util.Objects.equals(p.getChequeDate(), request.getChequeDate()) && java.util.Objects.equals(p.getChequeNumber(), trim(request.getChequeNumber())))
                    && (request.getSaleId() == null || p.getSale().getId().equals(request.getSaleId())));
            if (!same) throw new DuplicateResourceException("This receipt was already processed with different details. Reload before receiving another payment.");
            return;
        }
        List<SaleEntity> invoices = saleRepository.findCustomerCreditsForUpdate(customerId, CustomerStatementService.FIRST_DATE, cutoff,
            false, false).stream()
            .filter(sale -> request.getSaleId() == null || sale.getId().equals(request.getSaleId()))
            .filter(sale -> !sale.getSaleDate().isAfter(receipt.date())).toList();
        BigDecimal due = invoices.stream().map(SaleEntity::getBalanceDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (due.signum() <= 0) throw new DuplicateResourceException("No unpaid invoice matches this customer, statement and receive date. Reload the statement.");
        if (receipt.amount().compareTo(due) > 0) throw new DuplicateResourceException("Payment exceeds the current unpaid amount. Earlier or later collections may already have settled this statement.");
        BigDecimal remaining = receipt.amount();
        for (SaleEntity sale : invoices) {
            if (remaining.signum() <= 0) break;
            BigDecimal applied = remaining.min(sale.getBalanceDue());
            var payment = new SalePaymentEntity(); payment.setSale(sale); payment.setReceiveDate(receipt.date());
            payment.setAmount(applied); payment.setPaymentMethod(receipt.method()); payment.setCollectionReference(reference);
            payment.setChequeDate(receipt.method() == PaymentMethod.CHEQUE ? request.getChequeDate() : null);
            payment.setChequeNumber(receipt.method() == PaymentMethod.CHEQUE ? request.getChequeNumber().trim() : null);
            payment.setNote(note);
            salePaymentRepository.save(payment);
            sale.setPaidAmount(sale.getPaidAmount().add(applied)); sale.setBalanceDue(sale.getBalanceDue().subtract(applied));
            if (request.getDueDate() != null) sale.setDueDate(request.getDueDate());
            saleRepository.save(sale); remaining = remaining.subtract(applied);
        }
    }
    private static String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
