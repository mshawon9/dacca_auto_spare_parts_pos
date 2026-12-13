package com.daccaauto.pos.service;

import com.daccaauto.pos.entity.BrandEntity;
import com.daccaauto.pos.entity.ProductEntity;
import com.daccaauto.pos.repository.ProductRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PurchaseInvoiceMatchServiceTest {
    private ProductEntity product(long id, String brand) {
        var entity = new ProductEntity();
        entity.setId(id); entity.setName("Brake Pad"); entity.setPartNumber("AB-123");
        var maker = new BrandEntity(); maker.setName(brand); entity.setBrand(maker);
        return entity;
    }

    private PurchaseInvoiceMatchService service(Map<String, List<ProductEntity>> results) {
        var repository = (ProductRepository) Proxy.newProxyInstance(ProductRepository.class.getClassLoader(),
            new Class<?>[]{ProductRepository.class}, (proxy, method, args) -> {
                if (method.getName().startsWith("matchInvoice")) return results.getOrDefault(method.getName(), List.of());
                throw new UnsupportedOperationException(method.getName());
            });
        var mappings = (com.daccaauto.pos.repository.ProductSupplierRepository) Proxy.newProxyInstance(
            ProductRepository.class.getClassLoader(), new Class<?>[]{com.daccaauto.pos.repository.ProductSupplierRepository.class},
            (proxy, method, args) -> {
                assertEquals("matchInvoiceSupplierCode", method.getName());
                assertEquals(7L, args[0]);
                return results.getOrDefault(method.getName(), List.of());
            });
        return new PurchaseInvoiceMatchService(repository, mappings);
    }

    @Test void normalizesOnlyPartSeparatorsAndPreservesLeadingZeros() {
        assertEquals("001ABC", PurchaseInvoiceMatchService.normalizePart(" 00-1_ab.c/ "));
    }

    @Test void emergencyStickerNameMatchesSupplierMappingDespiteExtractedBrand() {
        var sticker = product(1, "GENERIC");
        sticker.setName("EMERGENCY STICKER");
        var match = service(Map.of("matchInvoiceSupplierCode", List.of(sticker)))
            .match(new PurchaseInvoiceMatchService.Query("EMERGENCY STICKER (12X18)", null, null,
                "EMERGENCY", 7L, null));
        assertEquals("MATCHED", match.status());
        assertEquals(1L, match.candidates().getFirst().id());
        assertEquals("Supplier code from invoice name", match.candidates().getFirst().reason());
    }

    @Test void supplierCodeWhitespaceNormalizationPreservesSizesAndPunctuation() {
        assertEquals("emergencysticker(12x18)", PurchaseInvoiceMatchService.normalizeSupplierCode(
            "  EMERGENCY\u00a0 STICKER\t(12 X 18)\n"));
        assertNotEquals(PurchaseInvoiceMatchService.normalizeSupplierCode("EMERGENCY STICKER (12X18)"),
            PurchaseInvoiceMatchService.normalizeSupplierCode("EMERGENCY STICKER (12X24)"));
        assertNotEquals(PurchaseInvoiceMatchService.normalizeSupplierCode("AB-12"),
            PurchaseInvoiceMatchService.normalizeSupplierCode("AB12"));
    }

    @Test void supplierMappingsForMultipleBrandsStillRequireChoice() {
        var match = service(Map.of("matchInvoiceSupplierCode", List.of(product(1, "GENERIC"), product(2, "BOSCH"))))
            .match(new PurchaseInvoiceMatchService.Query("EMERGENCY STICKER (12X18)", null, null,
                "EMERGENCY", 7L, null));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertEquals(2, match.candidates().size());
    }

    @Test void supplierCodeMatchesOnlyWithSelectedSupplierAndHandlesConflicts() {
        var query = new PurchaseInvoiceMatchService.Query(null, null, null, null, 7L, " SUP-01 ");
        var found = Map.of("matchInvoiceSupplierCode", List.of(product(1, "KYB")));
        var match = service(found).match(query);
        assertEquals("MATCHED", match.status());
        assertEquals("Supplier code", match.candidates().getFirst().reason());
        var nameFallback = service(found).match(new PurchaseInvoiceMatchService.Query("SUP-01", null, null, null, 7L, null));
        assertEquals("MATCHED", nameFallback.status());
        assertEquals("Supplier code from invoice name", nameFallback.candidates().getFirst().reason());
        assertEquals("NOT_FOUND", service(found).match(new PurchaseInvoiceMatchService.Query(null, null, null, null, null, "SUP-01")).status());
        assertEquals("CHOOSE_PRODUCT", service(Map.of("matchInvoiceSupplierCode", List.of(product(1, "KYB")),
            "matchInvoicePart", List.of(product(2, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, "AB-123", null, null, 7L, "SUP-01")).status());
    }

    @Test void supplierCodeCanBeCatalogIdentifierWithoutExistingSupplierMapping() {
        for (String method : List.of("matchInvoicePart", "matchInvoiceSku", "matchInvoiceBarcode")) {
            var match = service(Map.of(method, List.of(product(1, "KYB"))))
                .match(new PurchaseInvoiceMatchService.Query(null, null, null, null, null, "001-AB"));
            assertEquals("MATCHED", match.status(), method);
            assertEquals(1L, match.candidates().getFirst().id());
        }
    }

    @Test void supplierCodeCanBeProductNameButNeedsConfirmation() {
        var match = service(Map.of("matchInvoiceName", List.of(product(1, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, null, null, null, null, "Brake Pad"));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertTrue(match.candidates().getFirst().reason().contains("Supplier code matches product name"));
    }

    @Test void supplierCodeCrossFieldConflictsRequireChoice() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB")),
            "matchInvoiceBarcode", List.of(product(2, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, null, null, null, null, "001-AB"));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertEquals(2, match.candidates().size());
    }

    @Test void invoiceNameCanMatchDatabasePartNumber() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(" AB-123 ", null, null, null));
        assertEquals("MATCHED", match.status());
        assertEquals("Invoice name matches part number", match.candidates().getFirst().reason());
    }

    @Test void extractedPartNumberCanMatchDatabaseSku() {
        var match = service(Map.of("matchInvoiceSku", List.of(product(1, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, " SKU-123 ", null, null));
        assertEquals("MATCHED", match.status());
        assertEquals("Invoice part number matches SKU", match.candidates().getFirst().reason());
    }

    @Test void invoiceNameAndPartNumberConflictsRequireChoice() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB")),
            "matchInvoiceSupplierCode", List.of(product(2, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query("SUP-01", "AB-123", null, null, 7L, null));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertEquals(2, match.candidates().size());
    }

    @Test void uniquePartNumberIsMatched() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query("Brake Pad", "AB-123", null, "KYB"));
        assertEquals("MATCHED", match.status()); assertEquals(1L, match.candidates().getFirst().id());
    }

    @Test void differentBrandsWithSamePartNeedCashierChoice() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB"), product(2, "BOSCH"))))
            .match(new PurchaseInvoiceMatchService.Query(null, "AB-123", null, null));
        assertEquals("CHOOSE_PRODUCT", match.status()); assertEquals(2, match.candidates().size());
    }

    @Test void nameAloneAlwaysRequiresConfirmation() {
        var match = service(Map.of("matchInvoiceName", List.of(product(1, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query("Brake Pad", null, null, null));
        assertEquals("CHOOSE_PRODUCT", match.status());
    }

    @Test void categoryPrefixedNameCanBeOfferedWithoutAnyIdentifiers() {
        var prefixed = product(1, "BOSCH");
        prefixed.setName("Filters Oil Filter");
        var match = service(Map.of("matchInvoiceName", List.of(prefixed)))
            .match(new PurchaseInvoiceMatchService.Query("Oil Filter", null, null, null));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertEquals(1L, match.candidates().getFirst().id());
        assertTrue(match.candidates().getFirst().reason().contains("category prefix ignored"));
    }

    @Test void similarDescriptionsAreSuggestionsAndRespectBrand() {
        var finder = service(Map.of("matchInvoiceDescription", List.of(product(1, "BOSCH"), product(2, "KYB"))));
        var match = finder.match(new PurchaseInvoiceMatchService.Query("Brake-Pad", null, null, null));
        assertEquals("CHOOSE_PRODUCT", match.status());
        assertEquals(2, match.candidates().size());
        assertTrue(match.candidates().getFirst().reason().contains("Similar description"));
        assertEquals(1, finder.match(new PurchaseInvoiceMatchService.Query("Brake-Pad", null, null, "BOSCH")).candidates().size());
    }

    @Test void descriptionTokensDoNotBecomeSqlWildcards() {
        assertEquals("%oil%filter%", PurchaseInvoiceMatchService.descriptionPattern(" Oil--FILTER "));
        assertEquals("%oil%filter%", PurchaseInvoiceMatchService.descriptionPattern("oil%_filter"));
        assertNull(PurchaseInvoiceMatchService.descriptionPattern("%__"));
        assertNull(PurchaseInvoiceMatchService.descriptionPattern("ab"));
    }

    @Test void conflictingIdentifiersAreNotAutomaticallySelected() {
        var match = service(Map.of("matchInvoicePart", List.of(product(1, "KYB")), "matchInvoiceSku", List.of(product(2, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, "AB-123", "SKU-2", null));
        assertEquals("CHOOSE_PRODUCT", match.status());
        var skuOnly = service(Map.of("matchInvoiceSku", List.of(product(2, "KYB"))))
            .match(new PurchaseInvoiceMatchService.Query(null, "unknown-part", "SKU-2", null));
        assertEquals("MATCHED", skuOnly.status());
    }

    @Test void skuWithoutPartCanMatchButUnknownAndWrongBrandsCannot() {
        var finder = service(Map.of("matchInvoiceSku", List.of(product(1, "KYB"))));
        assertEquals("MATCHED", finder.match(new PurchaseInvoiceMatchService.Query(null, null, "SKU", null)).status());
        assertEquals("NOT_FOUND", finder.match(new PurchaseInvoiceMatchService.Query(null, null, "SKU", "BOSCH")).status());
        assertEquals("NOT_FOUND", service(Map.of()).match(new PurchaseInvoiceMatchService.Query(null, null, null, null)).status());
    }
}
