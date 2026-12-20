package com.daccaauto.pos.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GeneratedPurchasePartNumberTest {
    @Test
    void staysShortAndSkipsExistingCodes() {
        String first = PurchaseInvoiceProductService.generatePartNumber("Safety Equipment", "Generic",
            "Emergency Sticker (12X18)", code -> false);
        assertTrue(first.matches("PN[0-9A-F]{8}"));
        assertEquals(first, PurchaseInvoiceProductService.generatePartNumber(" safety equipment ", "GENERIC",
            "emergency sticker (12x18)", code -> false));
        String next = PurchaseInvoiceProductService.generatePartNumber("Safety Equipment", "Generic",
            "Emergency Sticker (12X18)", first::equals);
        assertTrue(next.matches("PN[0-9A-F]{8}"));
        assertNotEquals(first, next);
    }
}
