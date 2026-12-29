package com.daccaauto.pos.service;

import java.util.HashMap;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaleInvoiceReferenceTest {
    @Test
    void printsLpoOnlyWhenPresent() throws Exception {
        try (var source = getClass().getResourceAsStream("/reports/dacca_invoice.jrxml")) {
            var report = JasperCompileManager.compileReport(source);
            for (String reference : new String[]{"LPO-482", " "}) {
                try (var logo = getClass().getResourceAsStream("/images/dacca_auto_spare.jpg")) {
                    var parameters = new HashMap<String, Object>();
                    parameters.put("P_COMPANY_LOGO", logo);
                    parameters.put("P_INVOICE_REFERENCE", reference);
                    parameters.put("REPORT_TITLE", "TAX INVOICE");
                    parameters.put("P_CUSTOMER_NAME", "Sample Customer");
                    parameters.put("P_CUSTOMER_ADDRESS", "Sharjah, United Arab Emirates");
                    parameters.put("P_CUSTOMER_MOBILE", "0500000000");
                    parameters.put("P_CUSTOMER_TRN", "");
                    parameters.put("P_INVOICE_NO", "1000");
                    parameters.put("P_INVOICE_DATE", "09-10-2026");
                    parameters.put("P_INVOICE_PAYMENT", "CASH");
                    parameters.put("P_INVOICE_NET_AMOUNT", new java.math.BigDecimal("50.00"));
                    parameters.put("P_INVOICE_VAT", new java.math.BigDecimal("2.50"));
                    parameters.put("P_INVOICE_TOTAL", new java.math.BigDecimal("52.50"));
                    parameters.put("P_PAID_AMOUNT", new java.math.BigDecimal("52.50"));
                    parameters.put("P_BALANCE_DUE", java.math.BigDecimal.ZERO);
                    parameters.put("P_TOTAL_IN_WORDS", "FIFTY TWO DIRHAMS AND FIFTY FILS ONLY");
                    var items = java.util.List.<java.util.Map<String, ?>>of(java.util.Map.of(
                        "sno", 1, "productName", "Sample brake pad", "partNumber", "BP-001",
                        "quantity", new java.math.BigDecimal("2"), "saleUnit", "CTN",
                        "unitPrice", new java.math.BigDecimal("25.00"),
                        "subTotal", new java.math.BigDecimal("50.00"), "vatPercent", new java.math.BigDecimal("5"),
                        "vatAmount", new java.math.BigDecimal("2.50"), "lineTotal", new java.math.BigDecimal("52.50")));
                    var print = JasperFillManager.fillReport(report, parameters, new net.sf.jasperreports.engine.data.JRMapCollectionDataSource(items));
                    boolean printed = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                        .anyMatch(text -> text.getFullText() != null && text.getFullText().startsWith("LPO / Reference:")
                            && (reference.isBlank() || text.getFullText().contains(reference)));
                    boolean logoPrinted = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .anyMatch(JRPrintImage.class::isInstance);
                    assertEquals(!reference.isBlank(), printed);
                    assertTrue(logoPrinted);
                    var quantity = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                        .anyMatch(text -> "2 CTN".equals(text.getFullText()));
                    assertTrue(quantity, "Invoice quantity must use the selected sale unit");
                    boolean partNumberPrinted = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                        .anyMatch(text -> "Part Number".equals(text.getFullText()) || "BP-001".equals(text.getFullText()));
                    assertTrue(!partNumberPrinted, "Sale invoice must not print a part number");
                    var header = print.getPages().getFirst().getElements().stream()
                        .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                        .filter(text -> text.getY() < 110).toList();
                    var company = header.stream().filter(text -> text.getFullText().contains("DACCA AUTO SPARE PARTS LLC")).findFirst().orElseThrow();
                    var email = header.stream().filter(text -> text.getFullText().contains("Email:")).findFirst()
                        .orElseThrow(() -> new AssertionError(header.stream().map(text -> text.getY() + ":" + text.getFullText()).toList()));
                    var phone = header.stream().filter(text -> text.getFullText().contains("Phone:")).findFirst().orElseThrow();
                    assertEquals(email, phone, "Email and phone must share one compact text line");
                    var address = header.stream().filter(text -> text.getFullText().contains("Industrial Area 1")).findFirst().orElseThrow();
                    assertTrue(address.getFullText().contains("Industrial Area 1, BMW Road, Sharjah, United Arab Emirates"));
                    assertTrue(!address.getFullText().contains("\n"));
                    assertEquals(14, address.getHeight());
                    assertTrue(company.getFontsize() >= 22);
                    assertTrue(company.getTextHeight() <= company.getHeight());
                    assertTrue(address.getY() + address.getHeight() <= email.getY());
                    var font = new java.awt.Font(company.getFontName(), java.awt.Font.BOLD, 1).deriveFont(company.getFontsize());
                    double titleWidth = font.getStringBounds(company.getFullText(), new java.awt.font.FontRenderContext(null, true, true)).getWidth();
                    for (var text : header) {
                        if (text == company) continue;
                        assertTrue(text.getX() >= company.getX());
                        assertTrue(text.getX() + text.getWidth() <= company.getX() + titleWidth + 1, "Header exceeds title width: " + titleWidth);
                        assertTrue(text.getTextHeight() <= text.getHeight(), "Header text is clipped: " + text.getFullText());
                    }
                    assertTrue(email.getFullText().contains("daccaautoparts@yahoo.com"));
                    assertTrue(phone.getFullText().contains("065394489"));
                    if (!reference.isBlank()) {
                        var image = net.sf.jasperreports.engine.JasperPrintManager.printPageToImage(print, 0, 1.5f);
                        javax.imageio.ImageIO.write((java.awt.image.BufferedImage) image, "png", new java.io.File("target/sale-invoice-preview.png"));
                    }
                }
            }
        }
    }
}
