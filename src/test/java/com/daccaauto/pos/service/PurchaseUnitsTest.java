package com.daccaauto.pos.service;

import com.daccaauto.pos.entity.PurchaseOrderLineEntity;
import com.daccaauto.pos.entity.PurchaseUnit;
import com.daccaauto.pos.exception.DuplicateResourceException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class PurchaseUnitsTest {
    @Test void cartonsAndSetsConvertToPiecesWithoutChangingInvoiceTotals() {
        assertEquals(12, PurchaseUnits.validate(PurchaseUnit.CTN, 12));
        assertEquals(new BigDecimal("24"), PurchaseUnits.stockQuantity(new BigDecimal("2"), 12));
        assertEquals(new BigDecimal("10.0000"), PurchaseUnits.pieceCost(new BigDecimal("120.00"), 12));
        assertEquals(new BigDecimal("1.6667"), PurchaseUnits.pieceCost(new BigDecimal("5.00"), 3));
        assertEquals(3, PurchaseUnits.validate(PurchaseUnit.SET, 3));
    }

    @Test void rejectsMissingOrInvalidPackSizesAndInvalidPieceUnit() {
        for (Integer count : new Integer[]{null, 0, -1, 1000001}) {
            assertThrows(DuplicateResourceException.class, () -> PurchaseUnits.validate(PurchaseUnit.CTN, count));
        }
        assertThrows(DuplicateResourceException.class, () -> PurchaseUnits.validate(PurchaseUnit.PC, 12));
        assertThrows(DuplicateResourceException.class, () -> PurchaseUnits.stockQuantity(new BigDecimal("9999999999999999"), 12));
    }

    @Test void legacyPurchasesRemainOnePiecePerUnit() {
        var line = new PurchaseOrderLineEntity();
        line.setPurchaseUnit(null);
        line.setPiecesPerUnit(null);
        assertEquals(PurchaseUnit.PC, line.getPurchaseUnit());
        assertEquals(1, line.getPiecesPerUnit());
        assertEquals(1, PurchaseUnits.validate(PurchaseUnit.PC, null));
    }
}
