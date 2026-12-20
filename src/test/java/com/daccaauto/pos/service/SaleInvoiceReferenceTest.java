package com.daccaauto.pos.service;

import java.util.HashMap;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SaleInvoiceReferenceTest {
    @Test
    void printsLpoOnlyWhenPresent() throws Exception {
        try (var source = getClass().getResourceAsStream("/reports/dacca_invoice.jrxml")) {
            var report = JasperCompileManager.compileReport(source);
            for (String reference : new String[]{"LPO-482", " "}) {
                var parameters = new HashMap<String, Object>();
                parameters.put("P_INVOICE_REFERENCE", reference);
                var print = JasperFillManager.fillReport(report, parameters, new JREmptyDataSource(1));
                boolean printed = print.getPages().stream().flatMap(page -> page.getElements().stream())
                    .filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
                    .anyMatch(text -> text.getFullText() != null && text.getFullText().startsWith("LPO No. / Reference:")
                        && (reference.isBlank() || text.getFullText().contains(reference)));
                assertEquals(!reference.isBlank(), printed);
            }
        }
    }
}
