package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.product.ProductCreateRequest;
import com.daccaauto.pos.dto.product.ProductUpdateRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class ProductPartNumbersTest {
    @Test void generatesReadableShortReferencesAndAvoidsCollisions() {
        assertEquals("EME-STK", ProductPartNumbers.generate("Emergency Sticker", "Labels", part -> false));
        assertEquals("OIL-FLT", ProductPartNumbers.generate("Oil Filter", null, part -> false));
        assertEquals("BRA-PAD", ProductPartNumbers.generate("Brake Pad", null, part -> false));
        assertEquals("EME-STK", ProductPartNumbers.generate("The Emergency Sticker", null, part -> false));
        assertEquals("EME-STK-3", ProductPartNumbers.generate("Emergency Sticker", "Labels",
            Set.of("EME-STK", "EME-STK-2")::contains));
        String longName = ProductPartNumbers.generate("Very long product name ".repeat(20), "Labels", part -> false);
        assertTrue(longName.length() <= 11); assertTrue(longName.matches("[A-Z0-9]+(-[A-Z0-9]+)*"));
    }

    @Test void handlesAccentsPunctuationAndMissingNames() {
        assertEquals("CAF-12X", ProductPartNumbers.generate("Caf\u00e9 (12x18)", null, part -> false));
        assertEquals("LAB", ProductPartNumbers.generate("!!!", "Labels", part -> false));
        assertEquals("PRD", ProductPartNumbers.generate(null, null, part -> false));
    }

    @Test void purchaseReferencesCheckNormalizedNumbers() {
        assertEquals("EME-STK-2", PurchaseInvoiceProductService.generatePartNumber("Labels", "Generic",
            "Emergency Sticker", Set.of("EMESTK")::contains));
    }

    @Test void createAndUpdateAllowBlankButRejectInvalidManualPartNumbers() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var create = new ProductCreateRequest(); var update = new ProductUpdateRequest();
            for (String input : new String[]{null, "", "ABC-12"}) {
                create.setPartNumber(input); update.setPartNumber(input);
                assertTrue(validator.validateProperty(create, "partNumber").isEmpty());
                assertTrue(validator.validateProperty(update, "partNumber").isEmpty());
            }
            create.setPartNumber("ABC 12"); update.setPartNumber("ABC@12");
            assertFalse(validator.validateProperty(create, "partNumber").isEmpty());
            assertFalse(validator.validateProperty(update, "partNumber").isEmpty());
        }
    }
}
