package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.exception.ResourceNotFoundException;
import com.daccaauto.pos.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class CustomerStatementService {
    public static final LocalDate FIRST_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DATE = LocalDate.of(9999, 12, 31);
    private final CustomerRepository customers;
    private final SaleRepository sales;
    private final SalePaymentRepository payments;

    public CustomerAccountStatement build(Long customerId, LocalDate from, LocalDate to, String type, YearMonth month) {
        String normalized = normalizeType(type);
        LocalDate start = "monthly".equals(normalized) ? monthOrNow(month).atDay(1) : from == null ? FIRST_DATE : from;
        LocalDate end = "monthly".equals(normalized) ? monthOrNow(month).atEndOfMonth() : to == null ? LocalDate.now() : to;
        if (start.isAfter(end)) throw new DuplicateResourceException("From date cannot be after the statement date.");
        if (customerId == null) return new CustomerAccountStatement(null, null, null, null, normalized, start, end,
            money(null), money(null), money(null), money(null), List.of(), List.of(), List.of(), Collections.nCopies(5, money(null)));
        CustomerEntity customer = customers.findById(customerId).orElseThrow(() -> new ResourceNotFoundException("Customer not found."));
        List<SaleEntity> invoices = sales.findCustomerSales(customerId, FIRST_DATE, end).stream()
            .sorted(Comparator.comparing(SaleEntity::getSaleDate).thenComparing(SaleEntity::getId)).toList();
        Set<Long> ids = invoices.stream().map(SaleEntity::getId).collect(Collectors.toSet());
        // All dated allocations, including later ones, are needed to distinguish initial payments correctly.
        List<SalePaymentEntity> allPayments = payments.findCustomerPayments(customerId, FIRST_DATE, LAST_DATE).stream()
            .filter(p -> ids.contains(p.getSale().getId())).toList();
        Map<Long, List<SalePaymentEntity>> byInvoice = allPayments.stream().collect(Collectors.groupingBy(p -> p.getSale().getId()));
        List<Event> events = new ArrayList<>();
        List<CustomerAccountStatement.Receipt> initialReceipts = new ArrayList<>();
        List<CustomerAccountStatement.Invoice> outstanding = new ArrayList<>();
        BigDecimal[] aging = {money(null), money(null), money(null), money(null), money(null)};
        for (SaleEntity sale : invoices) {
            var recorded = byInvoice.getOrDefault(sale.getId(), List.of());
            BigDecimal recordedTotal = recorded.stream().map(p -> money(p.getAmount())).reduce(money(null), BigDecimal::add);
            BigDecimal initial = money(sale.getPaidAmount()).subtract(recordedTotal);
            if (initial.signum() < 0) throw new DuplicateResourceException("Payment history is inconsistent for " + sale.getInvoiceNo() + ". Please check collections.");
            events.add(new Event(sale.getSaleDate(), 10, "INVOICE", sale.getInvoiceNo(), sale.getNote(), sale.getSaleType(), null, null, null, money(sale.getTotal()), money(null)));
            if (initial.signum() > 0) {
                events.add(new Event(sale.getSaleDate(), 20, "PAID AT SALE", sale.getInvoiceNo(), "Paid when invoice was created", sale.getSaleType(), sale.getPaymentMethod(), null, null, money(null), initial));
                initialReceipts.add(new CustomerAccountStatement.Receipt(sale.getSaleDate(), sale.getInvoiceNo(), sale.getPaymentMethod(), null, null, sale.getInvoiceNo(), "Paid when invoice was created", initial));
            }
            BigDecimal paidAtEnd = initial.add(recorded.stream().filter(p -> !p.getReceiveDate().isAfter(end)).map(p -> money(p.getAmount())).reduce(money(null), BigDecimal::add));
            BigDecimal due = money(sale.getTotal()).subtract(paidAtEnd).max(money(null));
            if (due.signum() > 0) {
                outstanding.add(new CustomerAccountStatement.Invoice(sale.getId(), sale.getInvoiceNo(), sale.getSaleDate(), sale.getNote(), sale.getDueDate(), money(sale.getTotal()), money(paidAtEnd), due));
                long days = ChronoUnit.DAYS.between(sale.getDueDate() == null ? sale.getSaleDate() : sale.getDueDate(), end);
                int bucket = days <= 0 ? 0 : days <= 30 ? 1 : days <= 60 ? 2 : days <= 90 ? 3 : 4;
                aging[bucket] = aging[bucket].add(due);
            }
        }
        List<CustomerAccountStatement.Receipt> receipts = receipts(allPayments.stream().filter(p -> !p.getReceiveDate().isAfter(end)).toList());
        for (var receipt : receipts) events.add(new Event(receipt.date(), 30, "PAYMENT", receipt.reference(), receipt.allocations() +
            (receipt.note() == null ? "" : " | " + receipt.note()), null, receipt.method(), receipt.chequeDate(), receipt.chequeNumber(), money(null), receipt.amount()));
        events.sort(Comparator.comparing(Event::date).thenComparingInt(Event::order).thenComparing(Event::reference));
        BigDecimal opening = money(null), debit = money(null), credit = money(null);
        for (Event event : events) if (event.date().isBefore(start)) opening = opening.add(event.debit()).subtract(event.credit());
        List<CustomerLedgerRow> entries = new ArrayList<>();
        entries.add(new CustomerLedgerRow(start, "OPENING", "B/F", "Balance brought forward", null, null, null, null, money(null), money(null), money(opening)));
        BigDecimal balance = opening;
        for (Event event : events) if (!event.date().isBefore(start)) {
            balance = balance.add(event.debit()).subtract(event.credit()); debit = debit.add(event.debit()); credit = credit.add(event.credit());
            entries.add(new CustomerLedgerRow(event.date(), event.type(), event.reference(), event.description(), event.saleType(), event.method(), event.chequeDate(), event.chequeNumber(), event.debit(), event.credit(), money(balance)));
        }
        return new CustomerAccountStatement(customerId, customer.getName(), customer.getAddress(), customer.getTrnNumber(), normalized, start, end,
            money(opening), money(debit), money(credit), money(balance), entries,
            java.util.stream.Stream.concat(initialReceipts.stream(), receipts.stream()).filter(r -> !r.date().isBefore(start))
                .sorted(Comparator.comparing(CustomerAccountStatement.Receipt::date).thenComparing(CustomerAccountStatement.Receipt::reference)).toList(), outstanding, List.of(aging));
    }

    public List<CustomerAccountStatement.Invoice> collectible(Long customerId, String type, YearMonth month) {
        if (customerId == null) return List.of();
        LocalDate cutoff = "monthly".equals(normalizeType(type)) ? monthOrNow(month).atEndOfMonth() : LocalDate.now();
        if (cutoff.isAfter(LocalDate.now())) cutoff = LocalDate.now();
        return sales.findCustomerSales(customerId, FIRST_DATE, cutoff).stream().filter(s -> s.getBalanceDue().signum() > 0)
            .sorted(Comparator.comparing(SaleEntity::getSaleDate).thenComparing(SaleEntity::getId))
            .map(s -> new CustomerAccountStatement.Invoice(s.getId(), s.getInvoiceNo(), s.getSaleDate(), s.getNote(), s.getDueDate(), s.getTotal(), s.getPaidAmount(), s.getBalanceDue())).toList();
    }

    private List<CustomerAccountStatement.Receipt> receipts(List<SalePaymentEntity> source) {
        record Key(String reference, LocalDate date, PaymentMethod method, LocalDate chequeDate, String chequeNumber) { }
        Map<Key, List<SalePaymentEntity>> groups = new LinkedHashMap<>();
        for (var payment : source) {
            String reference = payment.getCollectionReference() == null || payment.getCollectionReference().isBlank() ? "PAY-" + payment.getId() : payment.getCollectionReference();
            groups.computeIfAbsent(new Key(reference, payment.getReceiveDate(), payment.getPaymentMethod(), payment.getChequeDate(), payment.getChequeNumber()), ignored -> new ArrayList<>()).add(payment);
        }
        return groups.entrySet().stream().map(entry -> {
            var key = entry.getKey(); var list = entry.getValue();
            String allocations = list.stream().map(p -> p.getSale().getInvoiceNo() + " (" + money(p.getAmount()).toPlainString() + ")").collect(Collectors.joining(", "));
            String note = list.stream().map(SalePaymentEntity::getNote).filter(Objects::nonNull).filter(s -> !s.isBlank()).distinct().collect(Collectors.joining("; "));
            return new CustomerAccountStatement.Receipt(key.date(), key.reference(), key.method(), key.chequeDate(), key.chequeNumber(), allocations, note.isEmpty() ? null : note,
                list.stream().map(p -> money(p.getAmount())).reduce(money(null), BigDecimal::add));
        }).sorted(Comparator.comparing(CustomerAccountStatement.Receipt::date).thenComparing(CustomerAccountStatement.Receipt::reference)).toList();
    }
    public static String normalizeType(String type) {
        if (type == null || "regular".equalsIgnoreCase(type)) return "regular";
        if ("monthly".equalsIgnoreCase(type)) return "monthly";
        if ("all".equalsIgnoreCase(type)) return "all";
        throw new DuplicateResourceException("Choose Running Account or Monthly Statement.");
    }
    private static YearMonth monthOrNow(YearMonth value) { return value == null ? YearMonth.now() : value; }
    private static BigDecimal money(BigDecimal value) { return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2, RoundingMode.HALF_UP); }
    private record Event(LocalDate date, int order, String type, String reference, String description, SaleType saleType,
                         PaymentMethod method, LocalDate chequeDate, String chequeNumber, BigDecimal debit, BigDecimal credit) { }
}
