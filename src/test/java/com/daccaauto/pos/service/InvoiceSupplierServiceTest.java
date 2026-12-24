package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.purchase.PurchaseOrderRequest;
import com.daccaauto.pos.dto.supplier.SupplierCreateRequest;
import com.daccaauto.pos.dto.supplier.SupplierResponse;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.repository.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class InvoiceSupplierServiceTest {
    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> handler.apply(method.getName(), args));
    }

    private static SupplierEntity supplier(long id, String name, String trn) {
        var supplier = new SupplierEntity(); supplier.setId(id); supplier.setName(name); supplier.setTrnNumber(trn); return supplier;
    }

    private static class Fixture {
        final List<SupplierEntity> suppliers = new ArrayList<>();
        final List<SupplierInvoiceAliasEntity> aliases = new ArrayList<>();
        final Map<String, SupplierInvoiceIdentityEntity> identities = new HashMap<>();
        int creations;
        final InvoiceSupplierService service = new InvoiceSupplierService(
            stub(SupplierRepository.class, (method, args) -> switch (method) {
                case "findAllByOrderByNameAsc" -> suppliers;
                case "findById" -> suppliers.stream().filter(s -> s.getId().equals(args[0])).findFirst();
                default -> throw new AssertionError(method);
            }),
            stub(SupplierInvoiceAliasRepository.class, (method, args) -> switch (method) {
                case "findByAliasKey" -> aliases.stream().filter(a -> a.getAliasKey().equals(args[0])).toList();
                case "existsBySupplierIdAndAliasKey" -> aliases.stream().anyMatch(a -> a.getSupplier().getId().equals(args[0]) && a.getAliasKey().equals(args[1]));
                case "save" -> { aliases.add((SupplierInvoiceAliasEntity) args[0]); yield args[0]; }
                default -> throw new AssertionError(method);
            }),
            stub(PurchaseOrderRepository.class, (method, args) -> (Long) args[0] == 2L ? 10L : 1L),
            stub(SupplierService.class, (method, args) -> {
                assertEquals("create", method); creations++;
                var input = (SupplierCreateRequest) args[0];
                var supplier = supplier(99, input.getName(), input.getTrnNumber()); suppliers.add(supplier);
                return new SupplierResponse(99L, supplier.getName(), null, null, null, null, supplier.getTrnNumber(), true);
            }), stub(SupplierInvoiceIdentityRepository.class, (method, args) -> {
                if (method.equals("findByTrnKey")) return Optional.ofNullable(identities.get(args[0]));
                var identity = (SupplierInvoiceIdentityEntity) args[0]; identities.put(identity.getTrnKey(), identity); return identity;
            }));
    }

    @Test void kapicoAndAutoWorldChoiceIsRememberedOnlyAfterSaving() {
        var f = new Fixture();
        f.suppliers.add(supplier(1, "KAPICO Investment Co LLC", "100309212700003"));
        f.suppliers.add(supplier(2, "Auto World Spare Parts Est.", "100309212700003"));
        var names = List.of("KAPICO Investment Co LLC", "Auto World Spare Parts Est.");
        var invoice = new InvoiceSupplierService.Identity(names.getFirst(), "100309212700003", null, null, names);
        assertEquals("CHOOSE_SUPPLIER", f.service.match(invoice).status());
        assertTrue(f.identities.isEmpty());
        var request = new PurchaseOrderRequest(); request.setSupplierId(2L);
        request.setInvoiceSupplierName(names.getFirst()); request.setInvoiceSupplierNames(names);
        request.setInvoiceSupplierTrnNumber("100309212700003");
        f.service.resolve(request);
        assertEquals(2L, f.service.match(invoice).candidates().getFirst().id());
        assertEquals("MATCHED", f.service.match(new InvoiceSupplierService.Identity(names.get(1), "100309212700003", null, null)).status());
        assertEquals(2L, f.service.match(new InvoiceSupplierService.Identity(names.getFirst(), null, null, null)).candidates().getFirst().id());
        assertEquals(0, f.creations);
    }

    @Test void trnWinsOverDifferentCompanyNames() {
        var f = new Fixture(); f.suppliers.add(supplier(1, "GWD LLC", "100-123"));
        var result = f.service.match(new InvoiceSupplierService.Identity("Different invoice heading", "100 123", null, null));
        assertEquals("MATCHED", result.status()); assertEquals(1L, result.candidates().getFirst().id());
        assertEquals("TRN", result.candidates().getFirst().reason());
    }

    @Test void multiplePrintedSellerNamesWithoutTrnRememberTheChosenAccount() {
        var f = new Fixture();
        f.suppliers.add(supplier(1, "KAPICO Investment Co LLC", null));
        f.suppliers.add(supplier(2, "Auto World Spare Parts Est.", null));
        var names = List.of("KAPICO Investment Co LLC", "Auto World Spare Parts Est.");
        var invoice = new InvoiceSupplierService.Identity(names.getFirst(), null, null, null, names);
        assertEquals("CHOOSE_SUPPLIER", f.service.match(invoice).status());
        var request = new PurchaseOrderRequest(); request.setSupplierId(1L); request.setInvoiceSupplierNames(names);
        f.service.resolve(request);
        assertEquals("MATCHED", f.service.match(invoice).status());
        assertEquals(1L, f.service.match(new InvoiceSupplierService.Identity(names.get(1), null, null, null)).candidates().getFirst().id());
    }

    @Test void punctuationAndLegalSuffixesAreNormalizedButDifferentTrnsNeverMatch() {
        var f = new Fixture(); f.suppliers.add(supplier(1, "GWD LLC", "123"));
        assertEquals("MATCHED", f.service.match(new InvoiceSupplierService.Identity("GWD L.L.C.", null, null, null)).status());
        assertEquals("CONFLICT", f.service.match(new InvoiceSupplierService.Identity("GWD LIMITED", "999", null, null)).status());
        f.suppliers.getFirst().setActive(false);
        assertEquals("CONFLICT", f.service.match(new InvoiceSupplierService.Identity("GWD", "123", null, null)).status());
    }

    @Test void similarNamesAreRankedButNotAutomaticallyChosen() {
        var f = new Fixture(); f.suppliers.add(supplier(1, "ALPHA PARTS TRADING LLC", null)); f.suppliers.add(supplier(2, "ALPHA PARTS TRADING LTD", null));
        var result = f.service.match(new InvoiceSupplierService.Identity("Alpha Parts Trading", null, null, null));
        assertEquals("CHOOSE_SUPPLIER", result.status()); assertEquals(2L, result.candidates().getFirst().id());
    }

    @Test void remembersConfirmedNamesWithoutCreatingSupplierDuringMatching() {
        var f = new Fixture(); f.suppliers.add(supplier(1, "GWD LLC", "123"));
        var request = new PurchaseOrderRequest(); request.setSupplierId(1L); request.setInvoiceSupplierName("GWD Automotive Supplies"); request.setInvoiceSupplierTrnNumber("123");
        f.service.resolve(request); f.service.resolve(request);
        assertEquals(1, f.aliases.size());
        assertEquals("MATCHED", f.service.match(new InvoiceSupplierService.Identity("GWD Automotive Supplies", null, null, null)).status());
        assertEquals(0, f.creations);
        request.setInvoiceSupplierTrnNumber("999");
        assertThrows(DuplicateResourceException.class, () -> f.service.resolve(request));
    }

    @Test void newSupplierIsCreatedOnlyWhenPurchaseIsSavedAndReusesTrnMatch() {
        var f = new Fixture();
        assertEquals("NEW_SUPPLIER", f.service.match(new InvoiceSupplierService.Identity("New Parts", "555", null, null)).status());
        assertEquals(0, f.creations);
        var input = new SupplierCreateRequest(); input.setName("New Parts"); input.setTrnNumber("555");
        var request = new PurchaseOrderRequest(); request.setSupplierId(0L); request.setNewSupplier(input);
        assertEquals(99L, f.service.resolve(request).getId()); assertEquals(1, f.creations);
        assertEquals(99L, f.service.resolve(request).getId()); assertEquals(1, f.creations);
    }

    @Test void fuzzyMatchNeedsConfirmationAndCanBeRejectedForANewCompany() {
        var f = new Fixture(); f.suppliers.add(supplier(1, "ALPHA PARTS TRADING", null));
        var input = new SupplierCreateRequest(); input.setName("ALPHA PARTS SERVICES");
        var request = new PurchaseOrderRequest(); request.setSupplierId(0L); request.setNewSupplier(input);
        assertEquals("CHOOSE_SUPPLIER", f.service.match(new InvoiceSupplierService.Identity(input.getName(), null, null, null)).status());
        assertThrows(DuplicateResourceException.class, () -> f.service.resolve(request));
        request.setNewSupplierConfirmed(true);
        assertEquals(99L, f.service.resolve(request).getId());
    }

    @Test void shortenedNamesAndContactDetailsOfferSuggestionsWithoutSilentSelection() {
        var f = new Fixture(); var supplier = supplier(1, "ALPHA AUTOMOTIVE PARTS TRADING LLC", null);
        supplier.setPhone("+971-50-1234567"); f.suppliers.add(supplier);
        assertEquals("CHOOSE_SUPPLIER", f.service.match(new InvoiceSupplierService.Identity("ALPHA", null, null, null)).status());
        assertEquals("CHOOSE_SUPPLIER", f.service.match(new InvoiceSupplierService.Identity("Unfamiliar heading", null, "+971 50 1234567", null)).status());
    }
}
