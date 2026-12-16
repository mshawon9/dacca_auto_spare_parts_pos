package com.daccaauto.pos.service;

import com.daccaauto.pos.entity.PurchaseUnit;
import com.daccaauto.pos.exception.DuplicateResourceException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class PurchaseUnits {
    private PurchaseUnits() { }

    public static int validate(PurchaseUnit unit, Integer pieces) {
        int count = pieces == null && unit == PurchaseUnit.PC ? 1 : pieces == null ? 0 : pieces;
        if (count < 1 || count > 1000000 || (unit == PurchaseUnit.PC && count != 1)) {
            throw new DuplicateResourceException("Enter pieces per CTN/SET between 1 and 1000000. PC must contain exactly 1 piece.");
        }
        return count;
    }

    public static BigDecimal stockQuantity(BigDecimal quantity, int pieces) {
        BigDecimal result = quantity.multiply(BigDecimal.valueOf(pieces));
        if (result.signum() <= 0 || result.precision() - result.scale() > 16) {
            throw new DuplicateResourceException("Converted stock quantity is too large or invalid");
        }
        return result;
    }

    public static BigDecimal pieceCost(BigDecimal unitPrice, int pieces) {
        return unitPrice.divide(BigDecimal.valueOf(pieces), 4, RoundingMode.HALF_UP);
    }
}
