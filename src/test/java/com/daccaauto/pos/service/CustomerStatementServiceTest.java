package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.repository.*;
import com.daccaauto.pos.service.serviceImpl.CustomerLedgerServiceImpl;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class CustomerStatementServiceTest {
    static BigDecimal n(String value) { return new BigDecimal(value); }
    @SuppressWarnings("unchecked") static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> call) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> call.apply(method.getName(), args));
    }
    static class Fixture {
        final CustomerEntity customer = new CustomerEntity(); final List<SaleEntity> invoices = new ArrayList<>(); final List<SalePaymentEntity> paid = new ArrayList<>();
        final CustomerRepository customers; final SaleRepository sales; final SalePaymentRepository payments; final CustomerStatementService service;
        LocalDate lockedFrom, lockedTo; int saves;
        Fixture() {
            customer.setId(1L); customer.setName("Sample Trading LLC"); customer.setAddress("Sharjah, UAE"); customer.setTrnNumber("100000000000003");
            customers = stub(CustomerRepository.class, (method, args) -> method.equals("findAll") ? List.of(customer) : Optional.of(customer));
            sales = stub(SaleRepository.class, (method, args) -> {
                if (method.equals("save")) { saves++; return args[0]; }
                LocalDate from = (LocalDate) args[1], to = (LocalDate) args[2];
                if (method.equals("findCustomerCreditsForUpdate")) {
                    lockedFrom = from; lockedTo = to;
                    return invoices.stream().filter(s -> s.getBalanceDue().signum() > 0 && !s.getSaleDate().isBefore(from) && !s.getSaleDate().isAfter(to))
                        .filter(s -> !(Boolean) args[3] || s.getSaleType() == SaleType.MONTHLY_STATEMENT)
                        .filter(s -> !(Boolean) args[4] || s.getSaleType() != SaleType.MONTHLY_STATEMENT)
                        .sorted(Comparator.comparing(SaleEntity::getSaleDate).thenComparing(SaleEntity::getId)).toList();
                }
                return invoices.stream().filter(s -> !s.getSaleDate().isBefore(from) && !s.getSaleDate().isAfter(to)).toList();
            });
            payments = stub(SalePaymentRepository.class, (method, args) -> {
                if (method.equals("save")) { var p = (SalePaymentEntity) args[0]; p.setId((long) paid.size() + 1); paid.add(p); return p; }
                if (method.equals("findByCollectionReference")) return paid.stream().filter(p -> Objects.equals(p.getCollectionReference(), args[0])).toList();
                LocalDate from = (LocalDate) args[1], to = (LocalDate) args[2];
                return paid.stream().filter(p -> !p.getReceiveDate().isBefore(from) && !p.getReceiveDate().isAfter(to)).toList();
            });
            service = new CustomerStatementService(customers, sales, payments);
        }
        SaleEntity invoice(long id, String day, String total, SaleType type) {
            var sale = new SaleEntity(); sale.setId(id); sale.setInvoiceNo("SALE-" + (1000 + id)); sale.setCustomer(customer);
            sale.setSaleDate(LocalDate.parse(day)); sale.setDueDate(sale.getSaleDate().plusDays(30)); sale.setSaleType(type); sale.setTotal(n(total)); sale.setPaidAmount(n("0.00")); sale.setBalanceDue(n(total)); sale.setNote("LPO-" + id);
            invoices.add(sale); return sale;
        }
        SalePaymentEntity payment(SaleEntity sale, String day, String amount, PaymentMethod method, String reference) {
            var p = new SalePaymentEntity(); p.setId((long) paid.size() + 1); p.setSale(sale); p.setReceiveDate(LocalDate.parse(day)); p.setAmount(n(amount)); p.setPaymentMethod(method); p.setCollectionReference(reference);
            paid.add(p); sale.setPaidAmount(sale.getPaidAmount().add(p.getAmount())); sale.setBalanceDue(sale.getTotal().subtract(sale.getPaidAmount())); return p;
        }
        CustomerLedgerServiceImpl collections() { return new CustomerLedgerServiceImpl(sales, payments, service, customers); }
        CreditCollectionRequest request(String amount) {
            var r = new CreditCollectionRequest(); r.setAmount(n(amount)); r.setReceiveDate(LocalDate.of(2020, 3, 10)); r.setPaymentMethod(PaymentMethod.CASH); r.setCollectionToken(UUID.randomUUID().toString()); return r;
        }
    }
    @Test void runningAccountCarriesOpeningAndShowsOnlyActualPeriodPayments() {
        var f = new Fixture(); var jan = f.invoice(1, "2020-01-10", "100.00", SaleType.CREDIT_INSTALLMENT); var feb = f.invoice(2, "2020-02-10", "200.00", SaleType.CREDIT_INSTALLMENT);
        f.payment(jan, "2020-02-15", "50.00", PaymentMethod.CASH, "CASH-1"); f.payment(jan, "2020-03-15", "50.00", PaymentMethod.BANK_TRANSFER, "BANK-LATER");
        f.payment(feb, "2020-02-20", "25.00", PaymentMethod.CARD, "CARD-1");
        var report = f.service.build(1L, LocalDate.of(2020, 2, 1), LocalDate.of(2020, 2, 29), "regular", null);
        assertEquals(n("100.00"), report.openingBalance()); assertEquals(n("200.00"), report.invoiced()); assertEquals(n("75.00"), report.received()); assertEquals(n("225.00"), report.closingBalance());
        assertEquals(4, report.entries().size()); assertEquals("OPENING", report.entries().getFirst().entryType());
        assertEquals(List.of(PaymentMethod.CASH, PaymentMethod.CARD), report.receipts().stream().map(CustomerAccountStatement.Receipt::method).toList());
        assertTrue(report.entries().stream().noneMatch(r -> r.reference().equals("BANK-LATER"))); assertEquals(2, report.outstandingInvoices().size());
        assertEquals(n("50.00"), report.outstandingInvoices().getFirst().balance());
    }
    @Test void futurePaymentsAreNotReclassifiedAsInitialPayments() {
        var f = new Fixture(); var sale = f.invoice(1, "2020-01-10", "100.00", SaleType.CREDIT_INSTALLMENT);
        f.payment(sale, "2020-02-15", "30.00", PaymentMethod.CASH, "R1"); f.payment(sale, "2020-03-15", "50.00", PaymentMethod.BANK_TRANSFER, "R2");
        sale.setPaidAmount(n("100.00")); sale.setBalanceDue(n("0.00"));
        var r = f.service.build(1L, LocalDate.of(2020, 2, 1), LocalDate.of(2020, 2, 29), "regular", null);
        assertEquals(n("80.00"), r.openingBalance()); assertEquals(n("30.00"), r.received()); assertEquals(n("50.00"), r.closingBalance());
        var jan = f.service.build(1L, LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 31), "regular", null);
        assertEquals(n("20.00"), jan.received()); assertEquals(1, jan.receipts().size());
    }
    @Test void monthlyStatementIncludesEarlierMonthsAndOmitsSettledInvoicesAsOfCutoff() {
        var f = new Fixture(); var jan = f.invoice(1, "2020-01-05", "300.00", SaleType.MONTHLY_STATEMENT); var feb = f.invoice(2, "2020-02-05", "100.00", SaleType.MONTHLY_STATEMENT);
        f.invoice(3, "2020-02-06", "999.00", SaleType.CREDIT_INSTALLMENT);
        var cheque = f.payment(jan, "2020-03-05", "300.00", PaymentMethod.CHEQUE, "CHQ-1"); cheque.setChequeNumber("123456"); cheque.setChequeDate(LocalDate.of(2020, 3, 10));
        f.payment(feb, "2020-02-12", "25.00", PaymentMethod.BANK_TRANSFER, "BANK-1");
        var february = f.service.build(1L, null, null, "monthly", YearMonth.of(2020, 2));
        assertEquals(n("300.00"), february.openingBalance()); assertEquals(n("1374.00"), february.closingBalance()); assertEquals(3, february.outstandingInvoices().size());
        var march = f.service.build(1L, null, null, "monthly", YearMonth.of(2020, 3));
        assertEquals(n("1374.00"), march.openingBalance()); assertEquals(n("300.00"), march.received()); assertEquals(n("1074.00"), march.closingBalance()); assertEquals(2, march.outstandingInvoices().size());
        assertEquals("123456", march.receipts().getFirst().chequeNumber()); assertEquals(LocalDate.of(2020, 3, 5), march.receipts().getFirst().date());
        assertEquals(n("1074.00"), march.aging().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    @Test void totalReceiptAllocatedToMultipleInvoicesAppearsOnceWithBothAllocations() {
        var f = new Fixture(); var a = f.invoice(1, "2020-01-01", "100.00", SaleType.CREDIT_INSTALLMENT); var b = f.invoice(2, "2020-01-02", "100.00", SaleType.CREDIT_INSTALLMENT);
        f.payment(a, "2020-02-10", "100.00", PaymentMethod.BANK_TRANSFER, "SHARED"); f.payment(b, "2020-02-10", "25.00", PaymentMethod.BANK_TRANSFER, "SHARED");
        var r = f.service.build(1L, LocalDate.of(2020, 2, 1), LocalDate.of(2020, 2, 29), "regular", null);
        assertEquals(1, r.receipts().size()); assertEquals(n("125.00"), r.receipts().getFirst().amount());
        assertTrue(r.receipts().getFirst().allocations().contains("SALE-1001")); assertTrue(r.receipts().getFirst().allocations().contains("SALE-1002"));
    }
    @Test void collectionCoversOlderMonthlyBalancesAndRepeatedTokenDoesNotDoubleCollect() {
        var f = new Fixture(); var old = f.invoice(1, "2019-12-10", "100.00", SaleType.MONTHLY_STATEMENT); var jan = f.invoice(2, "2020-01-10", "100.00", SaleType.MONTHLY_STATEMENT);
        f.invoice(3, "2020-02-10", "100.00", SaleType.MONTHLY_STATEMENT);
        var r = f.request("125.00"); var collections = f.collections(); collections.collectCustomerPayment(1L, "monthly", YearMonth.of(2020, 1), r);
        assertEquals(CustomerStatementService.FIRST_DATE, f.lockedFrom); assertEquals(LocalDate.of(2020, 1, 31), f.lockedTo);
        assertEquals(n("0.00"), old.getBalanceDue()); assertEquals(n("75.00"), jan.getBalanceDue()); assertEquals(2, f.paid.size());
        assertTrue(f.paid.getFirst().getNote().contains("MS-1-2020-01-31"));
        collections.collectCustomerPayment(1L, "monthly", YearMonth.of(2020, 1), r); assertEquals(2, f.paid.size());
        r.setAmount(n("50.00")); assertThrows(DuplicateResourceException.class, () -> collections.collectCustomerPayment(1L, "monthly", YearMonth.of(2020, 1), r));
    }
    @Test void collectionCanTargetOneInvoiceAndCannotExceedItsBalance() {
        var f = new Fixture(); var first = f.invoice(1, "2020-01-01", "100.00", SaleType.CREDIT_INSTALLMENT); var second = f.invoice(2, "2020-01-02", "80.00", SaleType.CREDIT_INSTALLMENT);
        var r = f.request("50.00"); r.setSaleId(2L); f.collections().collectCustomerPayment(1L, "regular", null, r);
        assertEquals(n("100.00"), first.getBalanceDue()); assertEquals(n("30.00"), second.getBalanceDue()); assertEquals(1, f.paid.size());
        var tooMuch = f.request("31.00"); tooMuch.setSaleId(2L); assertThrows(DuplicateResourceException.class, () -> f.collections().collectCustomerPayment(1L, "regular", null, tooMuch));
        var foreign = f.request("1.00"); foreign.setSaleId(999L); assertThrows(DuplicateResourceException.class, () -> f.collections().collectCustomerPayment(1L, "regular", null, foreign));
    }
    @Test void validatesDatesChequeDetailsAndRanges() {
        var f = new Fixture(); f.invoice(1, "2020-03-11", "100.00", SaleType.CREDIT_INSTALLMENT);
        assertThrows(DuplicateResourceException.class, () -> f.collections().collectCustomerPayment(1L, "regular", null, f.request("1.00")));
        var r = f.request("1.00"); r.setReceiveDate(LocalDate.now().plusDays(1)); assertThrows(DuplicateResourceException.class, () -> CreditReceiptValidation.validate(r));
        r.setReceiveDate(LocalDate.now()); r.setPaymentMethod(PaymentMethod.CHEQUE); assertThrows(DuplicateResourceException.class, () -> CreditReceiptValidation.validate(r));
        r.setChequeNumber("123"); r.setChequeDate(LocalDate.now().plusMonths(1)); assertEquals(PaymentMethod.CHEQUE, CreditReceiptValidation.validate(r).method());
        assertThrows(DuplicateResourceException.class, () -> f.service.build(1L, LocalDate.of(2020, 3, 1), LocalDate.of(2020, 2, 1), "regular", null));
        assertThrows(DuplicateResourceException.class, () -> f.service.build(1L, null, null, "invalid", null));
    }
}
