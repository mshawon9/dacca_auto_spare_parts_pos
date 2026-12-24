package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.product.ProductCreateRequest;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.repository.*;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;

class PurchaseInvoiceProductDefaultsTest {
    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> handler.apply(method.getName(), args));
    }

    @Test void previewsShortPartWithoutWritesAndPreservesManualNumbersAndAlternatives() {
        var brand = new BrandEntity(); brand.setId(2L); brand.setName("GENERIC");
        var category = new ProductCategoryEntity(); category.setId(3L); category.setName("GENERIC");
        var captured = new ProductCreateRequest[1];
        var service = new PurchaseInvoiceProductService(
            stub(ProductService.class, (method, args) -> { captured[0] = (ProductCreateRequest) args[0]; return null; }),
            stub(BrandCategoryRepository.class, (method, args) -> true),
            stub(BrandCategoryService.class, (method, args) -> { throw new AssertionError("Unexpected mapping write"); }),
            stub(BrandRepository.class, (method, args) -> Optional.of(brand)),
            stub(ProductCategoryRepository.class, (method, args) -> Optional.of(category)),
            stub(ProductRepository.class, (method, args) -> false),
            stub(BrandService.class, (method, args) -> { throw new AssertionError("Unexpected brand write"); }),
            stub(ProductCategoryService.class, (method, args) -> { throw new AssertionError("Unexpected category write"); }));
        String preview = service.suggestPartNumber("Emergency Sticker", null, null, false);
        assertTrue(preview.matches("PN[0-9A-F]{8}")); assertNull(captured[0]);
        assertNotEquals(preview, service.suggestPartNumber("Emergency Sticker", null, null, true));
        var request = new ProductCreateRequest(); request.setName("Emergency Sticker");
        request.setAlternativePartNumber("ALT-1, ALT-2");
        service.create(request);
        assertEquals(preview, captured[0].getPartNumber());
        assertEquals(2L, captured[0].getBrandId()); assertEquals(3L, captured[0].getCategoryId());
        assertEquals("ALT-1, ALT-2", captured[0].getAlternativePartNumber());
        request.setPartNumber("MANUAL-123"); service.create(request);
        assertEquals("MANUAL-123", captured[0].getPartNumber());
        request.setAlternativePartNumber("A".repeat(101));
        assertThrows(com.daccaauto.pos.exception.DuplicateResourceException.class, () -> service.create(request));
    }
}
