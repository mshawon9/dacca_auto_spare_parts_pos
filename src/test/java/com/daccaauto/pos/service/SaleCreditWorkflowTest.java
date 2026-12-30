package com.daccaauto.pos.service;

import com.daccaauto.pos.controller.SaleReportController;
import com.daccaauto.pos.dto.customer.CustomerCreateRequest;
import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.repository.*;
import com.daccaauto.pos.service.serviceImpl.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class SaleCreditWorkflowTest {
    @org.springframework.stereotype.Controller
    static class ManagePage {
        @org.springframework.web.bind.annotation.GetMapping("/test/manage")
        String page(@org.springframework.web.bind.annotation.RequestParam boolean returning, org.springframework.ui.Model model) {
            model.addAttribute("saleId", 10L); model.addAttribute("returning", returning); model.addAttribute("pageTitle", "Manage Sale");
            return "sale/manage";
        }
    }
    @SuppressWarnings("unchecked") private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> call) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> call.apply(method.getName(), args));
    }
    @Test void customerVatPreferenceIsPersistedAndNullLegacyValuesDefaultToInclusive() {
        var entity = new CustomerEntity(); entity.setId(1L); entity.setDefaultVatMode(null);
        assertEquals(VatMode.INCLUSIVE, entity.getDefaultVatMode());
        var service = new CustomerServiceImpl(stub(CustomerRepository.class, (method, args) -> switch (method) {
            case "findById" -> Optional.of(entity); case "save" -> args[0]; default -> false;
        }));
        var request = new CustomerCreateRequest(); request.setName("Credit buyer"); request.setAlwaysCredit(true); request.setDefaultVatMode(VatMode.EXCLUSIVE);
        assertEquals(VatMode.EXCLUSIVE, service.create(request).defaultVatMode());
        assertEquals(VatMode.EXCLUSIVE, service.update(1L, request).defaultVatMode());
        request.setDefaultVatMode(VatMode.INCLUSIVE); assertEquals(VatMode.INCLUSIVE, service.update(1L, request).defaultVatMode());
    }
    @Test void saleUsesCustomerDefaultVatButStillAllowsExplicitOverride() {
        var customer = new CustomerEntity(); customer.setId(1L); customer.setAlwaysCredit(true); customer.setDefaultVatMode(VatMode.EXCLUSIVE);
        var store = new StoreEntity(); store.setId(2L); store.setName("Main");
        var draft = new SaleDraftEntity(); draft.setId(3L); draft.setStore(store); draft.setSaleDate(LocalDate.now()); draft.setVatPercent(new BigDecimal("5.00"));
        var service = new SaleServiceImpl(stub(SaleDraftRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.of(draft)),
            null, null, stub(SaleDraftActionRepository.class, (method, args) -> args[0]),
            stub(CustomerRepository.class, (method, args) -> Optional.of(customer)), null, null, null, null, null, null);
        ReflectionTestUtils.setField(service, "defaultVatPercent", new BigDecimal("5.00"));
        assertEquals(VatMode.EXCLUSIVE, service.customerPreference(1L).vatMode());
        var request = new SaleDraftHeaderRequest(); request.setCustomerId(1L);
        assertEquals(VatMode.EXCLUSIVE, service.updateHeader(3L, request).vatMode());
        request.setVatMode(VatMode.INCLUSIVE);
        assertEquals(VatMode.INCLUSIVE, service.updateHeader(3L, request).vatMode());
        request.setSaleType(SaleType.MONTHLY_STATEMENT);
        assertEquals(SaleType.MONTHLY_STATEMENT, service.updateHeader(3L, request).saleType());
    }
    @Test void historyReflectsRefundButOriginalInvoiceDetailStaysUnchanged() {
        var sale = new SaleEntity(); sale.setId(1L); sale.setInvoiceNo("SALE-1000"); sale.setSaleDate(LocalDate.now()); sale.setSaleType(SaleType.REGULAR);
        var store = new StoreEntity(); store.setName("Main"); sale.setStore(store); sale.setVatMode(VatMode.EXCLUSIVE);
        sale.setSubTotal(new BigDecimal("20.00")); sale.setVatAmount(new BigDecimal("1.00")); sale.setTotal(new BigDecimal("21.00"));
        sale.setPaidAmount(new BigDecimal("21.00")); sale.setBalanceDue(BigDecimal.ZERO); sale.setReturnedTotal(new BigDecimal("10.50")); sale.setReturnedVat(new BigDecimal("0.50")); sale.setNote("LPO-42");
        var reports = new SaleReportServiceImpl(stub(SaleRepository.class, (method, args) -> method.equals("findWithLinesById") ? Optional.of(sale) : new PageImpl<>(List.of(sale))));
        var row = reports.search(null, null, null, null, false, PageRequest.of(0, 15)).getContent().getFirst();
        assertEquals("LPO-42", row.reference()); assertEquals(new BigDecimal("10.50"), row.total()); assertEquals(new BigDecimal("10.00"), row.subTotal()); assertEquals(new BigDecimal("0.50"), row.vatAmount());
        assertEquals(new BigDecimal("21.00"), reports.getDetail(1L).total());
    }
    @Test void historyAndOutstandingStatementsRenderAndExcelUsesSameFilter() throws Exception {
        List<Boolean> filters = new ArrayList<>();
        var rows = List.of(new SaleHistoryRow(1L, "SALE-1000", LocalDate.now(), "Credit buyer", "Main", SaleType.CREDIT_INSTALLMENT, VatMode.INCLUSIVE, PaymentMethod.CREDIT,
            1, new BigDecimal("19.05"), new BigDecimal("0.95"), new BigDecimal("20.00"), BigDecimal.ZERO, new BigDecimal("20.00"), "LPO-42", BigDecimal.ZERO),
            new SaleHistoryRow(2L, "SALE-1001", LocalDate.now(), "Walk-in", "Main", SaleType.REGULAR, VatMode.INCLUSIVE, PaymentMethod.CASH,
                1, new BigDecimal("19.05"), new BigDecimal("0.95"), new BigDecimal("20.00"), new BigDecimal("20.00"), BigDecimal.ZERO, null, BigDecimal.ZERO));
        var reports = stub(SaleReportService.class, (method, args) -> {
            if (method.equals("hasCreditSales")) return false;
            if (method.equals("search")) { filters.add((Boolean) args[4]); return new PageImpl<>((Boolean) args[4] ? rows.subList(0, 1) : rows); }
            if (method.equals("summarize")) { filters.add((Boolean) args[3]); return new SaleStatementSummary(1L, new BigDecimal("19.05"), new BigDecimal("0.95"), new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("20")); }
            throw new AssertionError(method);
        });
        var customer = new CustomerEntity(); customer.setId(1L); customer.setName("Credit buyer"); customer.setAlwaysCredit(true);
        var controller = new SaleReportController(reports, null, null, stub(CustomerRepository.class, (method, args) -> method.equals("findById") ? Optional.of(customer) : List.of(customer)));
        try (var context = new GenericWebApplicationContext()) {
            context.setServletContext(new MockServletContext()); context.refresh();
            var resolver = new SpringResourceTemplateResolver(); resolver.setApplicationContext(context); resolver.setPrefix("classpath:/templates/"); resolver.setSuffix(".html"); resolver.setTemplateMode("HTML");
            var engine = new SpringTemplateEngine(); engine.setTemplateResolver(resolver); var views = new ThymeleafViewResolver(); views.setTemplateEngine(engine);
            var mvc = MockMvcBuilders.standaloneSetup(controller, new ManagePage()).setViewResolvers(views).build();
            for (boolean returning : new boolean[]{false, true}) {
                var page = mvc.perform(get("/test/manage").param("returning", String.valueOf(returning))).andReturn();
                assertEquals(200, page.getResponse().getStatus());
                String body = page.getResponse().getContentAsString();
                assertTrue(body.contains("sale-manage.js")); assertTrue(body.contains(returning ? "id=\"returnReason\"" : "id=\"editCustomer\""));
                assertFalse(body.contains(returning ? "id=\"editCustomer\"" : "id=\"returnReason\""));
            }
            var history = mvc.perform(get("/sales/history")).andReturn(); assertEquals(200, history.getResponse().getStatus());
            String html = history.getResponse().getContentAsString(); assertTrue(html.contains("LPO / Reference")); assertFalse(html.contains("<th>Warehouse</th>")); assertFalse(html.contains("<th>Type</th>")); assertTrue(html.contains("operation=edit")); assertTrue(html.contains("operation=return"));
            filters.clear();
            var statement = mvc.perform(get("/sales/statements").param("statementType", "monthly").param("customerId", "1")).andReturn();
            assertEquals(200, statement.getResponse().getStatus()); assertTrue(statement.getResponse().getContentAsString().contains("Fully paid invoices are excluded"));
            assertTrue(filters.stream().allMatch(Boolean::booleanValue));
            filters.clear();
            var excel = mvc.perform(get("/sales/statements/export.xlsx").param("statementType", "monthly").param("customerId", "1")).andReturn();
            assertEquals(200, excel.getResponse().getStatus()); assertTrue(excel.getResponse().getContentAsByteArray().length > 1000); assertTrue(filters.stream().allMatch(Boolean::booleanValue));
            filters.clear(); customer.setAlwaysCredit(false);
            var cashStatement = mvc.perform(get("/sales/statements").param("statementType", "monthly").param("customerId", "1")).andReturn();
            assertEquals(200, cashStatement.getResponse().getStatus()); assertTrue(filters.stream().noneMatch(Boolean::booleanValue));
        }
    }
}
