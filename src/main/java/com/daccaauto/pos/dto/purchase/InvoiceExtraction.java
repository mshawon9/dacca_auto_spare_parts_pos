package com.daccaauto.pos.dto.purchase;

import java.math.BigDecimal;
import java.util.List;

public record InvoiceExtraction(String supplierName, String invoiceId, String purchaseDate,
                                String currency, BigDecimal total, List<Line> lines, List<String> warnings,
                                String supplierContactPerson, String supplierPhone, String supplierEmail,
                                String supplierAddress, String supplierTrnNumber, List<String> supplierNames) {
    public InvoiceExtraction(String supplierName, String invoiceId, String purchaseDate, String currency,
                             BigDecimal total, List<Line> lines, List<String> warnings, String contact,
                             String phone, String email, String address, String trn) {
        this(supplierName, invoiceId, purchaseDate, currency, total, lines, warnings, contact, phone, email, address, trn, List.of());
    }
    public InvoiceExtraction(String supplierName, String invoiceId, String purchaseDate,
                             String currency, BigDecimal total, List<Line> lines, List<String> warnings) {
        this(supplierName, invoiceId, purchaseDate, currency, total, lines, warnings, null, null, null, null, null);
    }
    public InvoiceExtraction {
        lines = List.copyOf(lines);
        warnings = List.copyOf(warnings);
        supplierNames = supplierNames == null ? List.of() : List.copyOf(supplierNames);
    }

    public record Line(String name, String partNumber, String sku, String brand, String category,
                       String supplierProductCode, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal taxPercent, String purchaseUnit, BigDecimal piecesPerUnit, String barcode) {
        public Line(String name, String partNumber, String sku, String brand, String category,
                    String supplierProductCode, BigDecimal quantity, BigDecimal unitPrice, BigDecimal taxPercent) {
            this(name, partNumber, sku, brand, category, supplierProductCode, quantity, unitPrice, taxPercent, "PC", BigDecimal.ONE, null);
        }
    }
}
