package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.repository.*;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class SaleMaintenanceServiceTest {
    private static BigDecimal n(String value) { return new BigDecimal(value); }
    @SuppressWarnings("unchecked") private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> call) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> call.apply(method.getName(), args));
    }
    private static class Fixture {
        final SaleEntity sale = new SaleEntity(); final CustomerEntity customer = new CustomerEntity();
        final ProductEntity product = new ProductEntity(); final ProductStockEntity stock = new ProductStockEntity();
        final List<SaleRevisionEntity> revisions = new ArrayList<>(); final List<SaleReturnEntity> returns = new ArrayList<>();
        final List<StockAdjustmentEntity> adjustments = new ArrayList<>(); final List<SalePaymentEntity> payments = new ArrayList<>();
        final SaleMaintenanceService service;
        Fixture() {
            customer.setId(1L); customer.setName("Credit customer");
            product.setId(5L); product.setName("Brake pad"); product.setPartNumber("BP-1");
            var store = new StoreEntity(); store.setId(2L); store.setName("Main");
            stock.setProduct(product); stock.setStore(store); stock.setQuantity(n("2")); stock.setCostPrice(n("4"));
            sale.setId(10L); sale.setVersion(0L); sale.setInvoiceNo("SALE-1000"); sale.setCustomer(customer); sale.setStore(store);
            sale.setSaleDate(LocalDate.now().minusDays(10)); sale.setSaleType(SaleType.CREDIT_INSTALLMENT); sale.setVatMode(VatMode.INCLUSIVE);
            sale.setVatPercent(n("5")); sale.setSubTotal(n("19.05")); sale.setVatAmount(n("0.95")); sale.setTotal(n("20.00")); sale.setPaidAmount(n("0.00")); sale.setBalanceDue(n("20.00"));
            var line = new SaleLineEntity(); line.setId(11L); line.setSale(sale); line.setProduct(product); line.setQuantity(n("2")); line.setUnitPrice(n("10.00")); line.setLineTotal(n("20.00"));
            sale.getLines().add(line);
            service = new SaleMaintenanceService(
                stub(SaleRepository.class, (method, args) -> {
                    if (method.equals("findForUpdate") || method.equals("findWithLinesById")) return Optional.of(sale);
                    if (method.equals("saveAndFlush")) { sale.setVersion(sale.getVersion() + 1); return sale; } throw new AssertionError(method);
                }), stub(CustomerRepository.class, (method, args) -> {
                    var c = new CustomerEntity(); c.setId((Long) args[0]); c.setName("Customer " + args[0]); return Optional.of(c);
                }), stub(ProductRepository.class, (method, args) -> Optional.of(product)),
                stub(ProductStockRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.of(stock)),
                stub(StockAdjustmentRepository.class, (method, args) -> { adjustments.add((StockAdjustmentEntity) args[0]); return args[0]; }),
                stub(SalePaymentRepository.class, (method, args) -> payments),
                stub(SaleRevisionRepository.class, (method, args) -> { revisions.add((SaleRevisionEntity) args[0]); return args[0]; }),
                stub(SaleReturnRepository.class, (method, args) -> {
                    if (method.equals("findBySaleIdOrderByIdDesc")) return returns;
                    var r = (SaleReturnEntity) args[0]; r.setId((long) returns.size() + 1); returns.add(r); return r;
                }), stub(CustomerProductPriceRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.empty()));
        }
        SaleEditRequest edit(String price) {
            var request = new SaleEditRequest(); request.setVersion(sale.getVersion()); request.setCustomerId(1L);
            request.setSaleDate(sale.getSaleDate()); request.setReference("LPO-NEW"); request.setVatMode(sale.getVatMode());
            request.setLines(List.of(new SaleEditRequest.Line(11L, 5L, n("2"), n(price), PurchaseUnit.PC, 1))); return request;
        }
        void cash() { sale.setSaleType(SaleType.REGULAR); sale.setPaidAmount(sale.getTotal()); sale.setBalanceDue(n("0.00")); }
        SaleReturnRequest returnRequest(String qty) {
            var request = new SaleReturnRequest(); request.setVersion(sale.getVersion()); request.setReturnDate(LocalDate.now()); request.setReason("Wrong item"); request.setRefundMethod(PaymentMethod.CASH);
            request.setLines(List.of(new SaleReturnRequest.Line(11L, n(qty)))); return request;
        }
    }
    @Test void editChangesCreditHeaderAndPricesAndAddsOnlyNewStockDeductions() {
        var f = new Fixture(); var request = f.edit("20.00"); request.setCustomerId(3L); request.setSaleDate(LocalDate.now().minusDays(8));
        request.setLines(List.of(request.getLines().getFirst(), new SaleEditRequest.Line(null, 5L, n("1"), n("5.00"), PurchaseUnit.PC, 1)));
        f.service.edit(10L, request, "operator");
        assertEquals(n("45.00"), f.sale.getTotal()); assertEquals(n("45.00"), f.sale.getBalanceDue()); assertEquals(n("0.00"), f.sale.getPaidAmount());
        assertEquals(3L, f.sale.getCustomer().getId()); assertEquals("LPO-NEW", f.sale.getNote());
        assertEquals(n("1"), f.stock.getQuantity()); assertEquals(1, f.adjustments.size()); assertEquals(1, f.revisions.size());
        assertTrue(f.revisions.getFirst().getBeforeSnapshot().contains("20.00")); assertTrue(f.revisions.getFirst().getAfterSnapshot().contains("45.00"));
        assertEquals("operator", f.revisions.getFirst().getChangedBy()); assertNotNull(f.sale.getLastAmendedAt());
    }
    @Test void cashSaleCannotBeEditedAndStaleCreditChangesAreRejected() {
        var f = new Fixture(); f.cash(); assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, f.edit("12"), "x"));
        f.sale.setSaleType(SaleType.CREDIT_INSTALLMENT); var request = f.edit("12"); request.setVersion(99L);
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, request, "x")); assertTrue(f.revisions.isEmpty());
    }
    @Test void paymentsAndCustomerAreProtectedAndCollectedMoneyCannotBeLost() {
        var f = new Fixture(); f.sale.setPaidAmount(n("19.00")); f.sale.setBalanceDue(n("1.00"));
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, f.edit("8"), "x"));
        var request = f.edit("12"); request.setCustomerId(2L);
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, request, "x"));
        assertEquals(n("20.00"), f.sale.getTotal()); assertEquals(n("19.00"), f.sale.getPaidAmount()); assertTrue(f.adjustments.isEmpty());
    }
    @Test void oldQuantitiesCannotBeRemovedOrChangedAndPackSizesAreValidated() {
        var f = new Fixture(); var request = f.edit("12");
        request.setLines(List.of(new SaleEditRequest.Line(11L, 5L, n("3"), n("12"), PurchaseUnit.PC, 1)));
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, request, "x"));
        request.setLines(List.of(new SaleEditRequest.Line(null, 5L, n("1"), n("12"), PurchaseUnit.SET, 0)));
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, request, "x")); assertTrue(f.adjustments.isEmpty());
    }
    @Test void additionsFloorStockAtZeroWithoutChangingExistingDeductions() {
        var f = new Fixture(); var request = f.edit("10"); request.setLines(List.of(request.getLines().getFirst(), new SaleEditRequest.Line(null, 5L, n("10"), n("5"), PurchaseUnit.PC, 1)));
        f.service.edit(10L, request, "x"); assertEquals(0, f.stock.getQuantity().signum()); assertEquals(n("2"), f.adjustments.getFirst().getAdjustmentQuantity());
    }
    @Test void cashReturnRestoresPiecesAndPreservesOriginalInvoiceAndPayment() {
        var f = new Fixture(); f.cash(); f.sale.getLines().getFirst().setSaleUnit(PurchaseUnit.SET); f.sale.getLines().getFirst().setPiecesPerUnit(6);
        f.service.returnItems(10L, f.returnRequest("1"), "operator");
        assertEquals(n("8"), f.stock.getQuantity()); assertEquals(n("20.00"), f.sale.getTotal()); assertEquals(n("20.00"), f.sale.getPaidAmount());
        assertEquals(n("2"), f.sale.getLines().getFirst().getQuantity()); assertEquals(n("1"), f.sale.getLines().getFirst().getReturnedQuantity());
        assertEquals(n("10.00"), f.sale.getReturnedTotal()); assertEquals(n("10.00"), f.returns.getFirst().getRefundAmount());
        assertEquals(StockAdjustmentType.INCREASE, f.adjustments.getFirst().getAdjustmentType());
    }
    @Test void splitReturnsReconcileVatExactlyAndCannotReturnTwiceOrOverRefund() {
        var f = new Fixture(); var line = f.sale.getLines().getFirst(); line.setQuantity(n("3")); line.setUnitPrice(n("10.01")); line.setLineTotal(n("30.03"));
        f.sale.setTotal(n("30.03")); f.sale.setSubTotal(n("28.60")); f.sale.setVatAmount(n("1.43")); f.cash();
        var stale = f.returnRequest("1");
        f.service.returnItems(10L, stale, "x");
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, stale, "x"));
        f.service.returnItems(10L, f.returnRequest("1"), "x"); f.service.returnItems(10L, f.returnRequest("1"), "x");
        assertEquals(n("30.03"), f.sale.getReturnedTotal()); assertEquals(n("1.43"), f.sale.getReturnedVat());
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, f.returnRequest("1"), "x")); assertEquals(3, f.returns.size());
    }
    @Test void exclusiveReturnsIncludeVatAndValidateDatesReasonsAndDuplicates() {
        var f = new Fixture(); f.sale.setVatMode(VatMode.EXCLUSIVE); f.sale.setTotal(n("21.00")); f.cash();
        var request = f.returnRequest("1"); request.setLines(List.of(request.getLines().getFirst(), request.getLines().getFirst()));
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, request, "x"));
        var invalid = f.returnRequest("1"); invalid.setReason("");
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, invalid, "x"));
        f.service.returnItems(10L, f.returnRequest("1"), "x"); assertEquals(n("10.50"), f.sale.getReturnedTotal()); assertEquals(n("0.50"), f.sale.getReturnedVat());
    }
    @Test void creditAndPartPaidRegularReturnsAreRejected() {
        var f = new Fixture(); assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, f.returnRequest("1"), "x"));
        f.sale.setSaleType(SaleType.REGULAR); f.sale.setPaidAmount(n("1"));
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, f.returnRequest("1"), "x")); assertTrue(f.returns.isEmpty());
    }
    @Test void regularInvoiceWithOutstandingCreditCanBeEditedWithoutLosingPayment() {
        var f = new Fixture(); f.sale.setSaleType(SaleType.REGULAR); f.sale.setPaidAmount(n("5.00")); f.sale.setBalanceDue(n("15.00"));
        f.service.edit(10L, f.edit("12.00"), "x");
        assertEquals(n("24.00"), f.sale.getTotal()); assertEquals(n("5.00"), f.sale.getPaidAmount()); assertEquals(n("19.00"), f.sale.getBalanceDue());
    }
    @Test void fractionalReturnQuantitiesAndOversizedPricesAreRejectedBeforeStockChanges() {
        var f = new Fixture(); f.cash();
        assertThrows(DuplicateResourceException.class, () -> f.service.returnItems(10L, f.returnRequest("1.5"), "x"));
        f.sale.setSaleType(SaleType.CREDIT_INSTALLMENT);
        assertThrows(DuplicateResourceException.class, () -> f.service.edit(10L, f.edit("1E1000"), "x"));
        assertTrue(f.adjustments.isEmpty()); assertTrue(f.revisions.isEmpty()); assertTrue(f.returns.isEmpty());
    }
}
