package com.daccaauto.pos.service;

import com.daccaauto.pos.controller.CustomerStatementController;
import com.daccaauto.pos.controller.CustomerLedgerController;
import com.daccaauto.pos.entity.*;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class CustomerStatementReportTest {
    @Test void rendersBothStatementsAndExportsReadablePdfsWithPaymentDatesAndChequeDetails() throws Exception {
        var f = new CustomerStatementServiceTest.Fixture();
        var regular = f.invoice(1, "2020-01-05", "200.00", SaleType.CREDIT_INSTALLMENT);
        f.payment(regular, "2020-02-05", "50.00", PaymentMethod.CASH, "CASH-RECEIPT");
        f.payment(regular, "2020-02-06", "25.00", PaymentMethod.CARD, "CARD-RECEIPT");
        f.payment(regular, "2020-02-07", "25.00", PaymentMethod.BANK_TRANSFER, "BANK-RECEIPT");
        var monthly = f.invoice(2, "2020-01-15", "500.00", SaleType.MONTHLY_STATEMENT);
        var cheque = f.payment(monthly, "2020-03-05", "200.00", PaymentMethod.CHEQUE, "COL-CHEQUE-123");
        cheque.setChequeNumber("123456"); cheque.setChequeDate(LocalDate.of(2020, 3, 10)); cheque.setNote("Part payment of January statement");
        final Map<String, JasperPrint> rendered = new HashMap<>();
        ReportPdfService pdf = (name, parameters, rows) -> {
            try (var input = getClass().getResourceAsStream("/reports/" + name + ".jrxml")) {
                var report = JasperCompileManager.compileReport(input);
                var print = JasperFillManager.fillReport(report, parameters, new JRMapCollectionDataSource(new ArrayList<>(rows)));
                rendered.put(name, print);
                javax.imageio.ImageIO.write((BufferedImage) JasperPrintManager.printPageToImage(print, 0, 1.5f), "png", new File("target/" + name + "-preview.png"));
                return JasperExportManager.exportReportToPdf(print);
            } catch (Exception ex) { throw new IllegalStateException(ex); }
        };
        var controller = new CustomerStatementController(f.service, f.collections(), f.customers, pdf);
        try (var context = new GenericWebApplicationContext()) {
            context.setServletContext(new MockServletContext()); context.refresh();
            var resolver = new SpringResourceTemplateResolver(); resolver.setApplicationContext(context); resolver.setPrefix("classpath:/templates/"); resolver.setSuffix(".html"); resolver.setTemplateMode("HTML");
            var engine = new SpringTemplateEngine(); engine.setTemplateResolver(resolver); var views = new ThymeleafViewResolver(); views.setTemplateEngine(engine); views.setCharacterEncoding("UTF-8");
            var mvc = MockMvcBuilders.standaloneSetup(controller, new CustomerLedgerController(f.collections(), pdf, f.customers)).setViewResolvers(views).build();
            for (String type : List.of("regular", "monthly")) {
                var page = mvc.perform(get("/customer-statements").param("customerId", "1").param("type", type).param("month", "2020-03").param("fromDate", "2020-02-01").param("toDate", "2020-02-29")).andReturn();
                assertEquals(200, page.getResponse().getStatus());
                String html = page.getResponse().getContentAsString(); assertTrue(html.contains("Sample Trading LLC")); assertTrue(html.contains("collectionToken"));
                assertTrue(html.contains(type.equals("monthly") ? "Payments Received During Month" : "Account Activity"));
                assertTrue(html.contains("Customer Accounts")); assertTrue(html.contains("Invoice Follow-up"));
                assertFalse(html.contains("<p>Customer Ledger</p>")); assertFalse(html.contains("<p>Credit Collection</p>"));
                assertFalse(html.contains("<p>Customer Statements</p>")); assertTrue(html.contains("<p>Sales Reports</p>"));
                java.nio.file.Files.writeString(java.nio.file.Path.of("target/customer-statement-" + type + ".html"), html);
                var result = mvc.perform(get("/customer-statements/export.pdf").param("customerId", "1").param("type", type).param("month", "2020-03").param("fromDate", "2020-02-01").param("toDate", "2020-02-29")).andReturn();
                assertEquals(200, result.getResponse().getStatus()); assertTrue(result.getResponse().getContentAsByteArray().length > 2000);
                assertEquals("application/pdf", result.getResponse().getContentType());
                var print = rendered.get(type.equals("monthly") ? "account-monthly" : "account-running");
                String text = text(print); assertTrue(text.contains("DACCA AUTO SPARE PARTS LLC"));
                if (type.equals("monthly")) {
                    assertTrue(text.contains("Outstanding Invoices at Month-End"));
                    assertTrue(text.contains("LPO / REF")); assertTrue(text.contains("LPO-1"));
                    assertFalse(text.contains("Due Date")); assertFalse(text.contains("Due:"));
                    assertFalse(text.contains("04-02-2020")); assertFalse(text.contains("14-02-2020"));
                    assertTrue(html.contains("<th>LPO / REF</th>")); assertFalse(html.contains("<th>Due Date</th>"));
                    assertTrue(text.contains("05-01-2020")); assertTrue(text.contains("15-01-2020"));
                    assertTrue(text.contains("Total outstanding (AED)")); assertTrue(text.contains("400.00"));
                    for (String excluded : List.of("Payments Received", "123456", "Cheque received", "OUTSTANDING AGEING", "OPENING BALANCE", "INVOICED THIS PERIOD", "PAYMENTS THIS PERIOD", "CLOSING BALANCE"))
                        assertFalse(text.contains(excluded), excluded);
                } else { assertTrue(text.contains("Closing balance")); assertTrue(text.contains("Cash")); assertTrue(text.contains("Card")); assertTrue(text.contains("Bank transfer")); assertTrue(text.contains("05-02-2020")); }
            }
            var empty = mvc.perform(get("/customer-statements")).andReturn(); assertEquals(200, empty.getResponse().getStatus()); assertTrue(empty.getResponse().getContentAsString().contains("Choose a customer"));
            for (String ledgerType : List.of("all", "monthly")) {
                var legacy = mvc.perform(get("/customer-ledgers").param("customerId", "1").param("ledgerType", ledgerType)
                    .param("statementMonth", "2020-03").param("fromDate", "2020-02-01").param("toDate", "2020-02-29")).andReturn();
                assertEquals(302, legacy.getResponse().getStatus());
                String redirect = legacy.getResponse().getRedirectedUrl();
                assertTrue(redirect.startsWith("/customer-statements?"));
                assertTrue(redirect.contains("type=" + (ledgerType.equals("monthly") ? "monthly" : "regular")));
                assertTrue(redirect.contains("customerId=1")); assertTrue(redirect.contains("month=2020-03"));
                assertTrue(redirect.contains("fromDate=2020-02-01")); assertTrue(redirect.contains("toDate=2020-02-29"));
            }
            String token = UUID.randomUUID().toString(); int before = f.paid.size();
            for (int i = 0; i < 2; i++) {
                var collection = mvc.perform(post("/customer-statements/collect").param("customerId", "1").param("type", "regular")
                    .param("amount", "10.00").param("receiveDate", "2020-02-10").param("paymentMethod", "CASH").param("collectionToken", token)).andReturn();
                assertEquals(302, collection.getResponse().getStatus()); assertTrue(collection.getResponse().getRedirectedUrl().startsWith("/customer-statements?"));
            }
            assertEquals(before + 1, f.paid.size());
        }
    }

    @Test void longStatementsPaginateWithoutLosingTheTotal() throws Exception {
        for (String name : List.of("account-running", "account-monthly")) try (var input = getClass().getResourceAsStream("/reports/" + name + ".jrxml")) {
            var report = JasperCompileManager.compileReport(input); Map<String, Object> params = new HashMap<>();
            params.put("REPORT_TITLE", "ACCOUNT STATEMENT"); params.put("P_CUSTOMER_NAME", "Sample Customer"); params.put("P_CUSTOMER_ADDRESS", "Sharjah, UAE");
            params.put("P_CUSTOMER_TRN", "100000000000003"); params.put("P_PERIOD", "01-02-2020 to 29-02-2020"); params.put("P_AS_OF", "29-02-2020"); params.put("P_GENERATED", "01-03-2020"); params.put("P_STATEMENT_NO", "STATEMENT-TEST");
            for (String key : List.of("P_OPENING", "P_INVOICED", "P_RECEIVED", "P_CLOSING", "P_AGING_0", "P_AGING_1", "P_AGING_2", "P_AGING_3", "P_AGING_4")) params.put(key, new BigDecimal("100.00"));
            List<Map<String, ?>> rows = new ArrayList<>();
            for (int i = 0; i < 45; i++) rows.add(Map.of("section", name.equals("account-monthly") ? "Outstanding Invoices at Month-End" : "Payments Received During Period", "entryDate", "10-02-2020", "reference", "REFERENCE-" + i,
                "details", "Invoice allocation and bank transfer reference. ".repeat(5), "method", "Bank transfer", "debit", new BigDecimal("100.00"), "credit", new BigDecimal("10.00"), "balance", new BigDecimal("90.00")));
            var print = JasperFillManager.fillReport(report, params, new JRMapCollectionDataSource(rows));
            assertTrue(print.getPages().size() > 1); assertTrue(text(print).contains("REFERENCE-44"));
            assertTrue(text(print).contains(name.equals("account-monthly") ? "Total outstanding (AED)" : "Closing balance"));
            assertTrue(JasperExportManager.exportReportToPdf(print).length > 2000);
        }
    }
    private static String text(JasperPrint print) {
        return print.getPages().stream().flatMap(page -> page.getElements().stream()).filter(JRPrintText.class::isInstance).map(JRPrintText.class::cast)
            .map(JRPrintText::getFullText).collect(java.util.stream.Collectors.joining("\n"));
    }
}
