package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.purchase.PurchaseOrderRequest;
import com.daccaauto.pos.dto.purchase.PurchaseReturnRequest;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.repository.*;
import com.daccaauto.pos.service.serviceImpl.PurchaseOrderServiceImpl;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class PurchaseOrderUnitsTest {
    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (proxy, method, args) -> handler.apply(method.getName(), args));
    }

    @Test void createsEditsAndReturnsCartonsUsingPieceStock() {
        var supplier = new SupplierEntity(); supplier.setId(1L);
        var store = new StoreEntity(); store.setId(1L); store.setActive(true);
        var product = new ProductEntity(); product.setId(1L); product.setActive(true); product.setName("Filter");
        var brand = new BrandEntity(); brand.setName("BRAND"); product.setBrand(brand);
        var stock = new ProductStockEntity(); stock.setQuantity(BigDecimal.ZERO);
        var saved = new PurchaseOrderEntity[1];
        var aliases = new java.util.ArrayList<SupplierProductAliasEntity>();
        var service = new PurchaseOrderServiceImpl(
            stub(PurchaseOrderRepository.class, (method, args) -> {
                if (method.startsWith("exists")) return false;
                if (method.equals("findWithLinesById")) return Optional.of(saved[0]);
                if (method.equals("save")) {
                    saved[0] = (PurchaseOrderEntity) args[0]; saved[0].setId(1L);
                    saved[0].getLines().getFirst().setId(1L);
                    return saved[0];
                }
                throw new AssertionError(method);
            }),
            stub(PurchaseOrderLineRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.of(saved[0].getLines().getFirst())),
            stub(SupplierRepository.class, (method, args) -> Optional.of(supplier)),
            stub(StoreRepository.class, (method, args) -> Optional.of(store)),
            stub(ProductRepository.class, (method, args) -> Optional.of(product)),
            stub(ProductStockRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.of(stock)),
            stub(StockAdjustmentRepository.class, (method, args) -> args[0]),
            stub(ProductSupplierRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.empty()),
            stub(OrderTodoService.class, (method, args) -> null),
            new InvoiceSupplierService(stub(SupplierRepository.class, (method, args) -> Optional.of(supplier)),
                stub(SupplierInvoiceAliasRepository.class, (method, args) -> false),
                stub(PurchaseOrderRepository.class, (method, args) -> 0L),
                stub(SupplierService.class, (method, args) -> null),
                stub(SupplierInvoiceIdentityRepository.class, (method, args) -> Optional.empty())),
            stub(SupplierProductAliasRepository.class, (method, args) -> {
                if (method.equals("save")) { aliases.add((SupplierProductAliasEntity) args[0]); return args[0]; }
                return aliases.stream().anyMatch(a -> a.getSupplier().getId().equals(args[0]) && a.getProduct().getId().equals(args[1])
                    && a.getAliasKind().equals(args[2]) && a.getAliasKey().equals(args[3]));
            }));
        var request = new PurchaseOrderRequest();
        request.setSupplierId(1L); request.setStoreId(1L); request.setInvoiceId("PACK-1");
        var line = new PurchaseOrderRequest.Line();
        line.setProductId(1L); line.setPurchaseUnit(PurchaseUnit.CTN); line.setPiecesPerUnit(12);
        line.setInvoiceItemName("Supplier Filter Name"); line.setInvoiceSupplierCode("FILTER-01");
        line.setInvoicePartNumber("CLT29");
        line.setQuantity(new BigDecimal("2")); line.setUnitPrice(new BigDecimal("120.00")); line.setTaxPercent(new BigDecimal("5"));
        request.setLines(List.of(line));
        assertEquals(new BigDecimal("252.00"), service.create(request).total());
        assertEquals(0, stock.getQuantity().compareTo(new BigDecimal("24")));
        assertEquals(new BigDecimal("10.0000"), stock.getCostPrice());
        assertEquals(PurchaseUnit.CTN, saved[0].getLines().getFirst().getPurchaseUnit());
        assertEquals(12, service.getForm(1L).getLines().getFirst().getPiecesPerUnit());
        assertEquals("Supplier Filter Name", service.getForm(1L).getLines().getFirst().getInvoiceItemName());
        assertEquals("FILTER-01", service.getForm(1L).getLines().getFirst().getInvoiceSupplierCode());

        line.setQuantity(new BigDecimal("3"));
        line.setInvoiceItemName("Different Supplier Description");
        service.update(1L, request);
        assertTrue(aliases.stream().anyMatch(a -> a.getAliasKey().equals("supplierfiltername")));
        assertTrue(aliases.stream().anyMatch(a -> a.getAliasKey().equals("differentsupplierdescription")));
        assertEquals(1, aliases.stream().filter(a -> a.getAliasKey().equals("filter-01")).count());
        assertTrue(aliases.stream().anyMatch(a -> a.getAliasKind().equals("REF") && a.getAliasKey().equals("clt29")));
        assertEquals(0, stock.getQuantity().compareTo(new BigDecimal("36")), "Edit must reverse pieces, not cartons");
        var returned = new PurchaseReturnRequest(); returned.setLineId(1L); returned.setQuantity(BigDecimal.ONE);
        service.returnItem(1L, returned);
        assertEquals(0, stock.getQuantity().compareTo(new BigDecimal("24")), "One returned carton removes 12 pieces");
        assertEquals(BigDecimal.ONE, saved[0].getLines().getFirst().getReturnedQuantity());
    }
}
