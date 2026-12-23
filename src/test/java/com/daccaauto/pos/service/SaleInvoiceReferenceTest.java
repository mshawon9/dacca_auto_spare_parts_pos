package com.daccaauto.pos.service;

import java.util.HashMap;
import net.sf.jasperreports.engine.JREmptyDataSource;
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
                    var print = JasperFillManager.fillReport(report, parameters, new JREmptyDataSource(1));
                    boolean printed = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                        .anyMatch(text -> text.getFullText() != null && text.getFullText().startsWith("LPO / Reference:")
                            && (reference.isBlank() || text.getFullText().contains(reference)));
                    boolean logoPrinted = print.getPages().stream().flatMap(page -> page.getElements().stream())
                        .anyMatch(JRPrintImage.class::isInstance);
                    assertEquals(!reference.isBlank(), printed);
                    assertTrue(logoPrinted);
                }
            }
        }
    }
}
