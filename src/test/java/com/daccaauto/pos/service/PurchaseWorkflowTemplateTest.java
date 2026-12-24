package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.purchase.PurchaseOrderRequest;
import com.daccaauto.pos.dto.supplier.SupplierCreateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.mock.web.MockServletContext;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class PurchaseWorkflowTemplateTest {
    @Controller
    static class Page {
        final boolean pending;
        Page(boolean pending) { this.pending = pending; }
        @GetMapping("/test/purchase")
        String render(Model model) {
            var form = new PurchaseOrderRequest();
            if (pending) {
                var supplier = new SupplierCreateRequest(); supplier.setName("New Supplies"); form.setNewSupplier(supplier); form.setSupplierId(0L);
                form.setInvoiceSupplierNames(List.of("KAPICO Investment Co LLC", "Auto World Spare Parts Est."));
                var line = new PurchaseOrderRequest.Line(); line.setProductId(1L); line.setProductText("Catalog name");
                line.setInvoiceItemName("Original supplier item"); line.setInvoiceSupplierCode("SUP-1");
                line.setInvoicePartNumber("CLT29");
                line.setQuantity(BigDecimal.ONE); line.setUnitPrice(BigDecimal.TEN); line.setTaxPercent(BigDecimal.ZERO);
                form.setLines(List.of(line));
            }
            model.addAttribute("form", form); model.addAttribute("formTitle", "Purchase Entry");
            model.addAttribute("formAction", "/purchase-orders"); model.addAttribute("submitLabel", "Save & Update Stock");
            model.addAttribute("suppliers", List.of()); model.addAttribute("stores", List.of());
            model.addAttribute("defaultTaxPercent", BigDecimal.valueOf(5)); model.addAttribute("invoiceAiTimeoutSeconds", 180);
            return "purchase-order/form";
        }
    }

    @Test void rendersBlankAndPendingSupplierFormsWithOriginalItemData() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.setServletContext(new MockServletContext()); context.refresh();
            var templates = new SpringResourceTemplateResolver(); templates.setApplicationContext(context);
            templates.setPrefix("classpath:/templates/"); templates.setSuffix(".html"); templates.setTemplateMode("HTML");
            var engine = new SpringTemplateEngine(); engine.setTemplateResolver(templates);
            for (boolean pending : new boolean[]{false, true}) {
                var views = new ThymeleafViewResolver(); views.setTemplateEngine(engine); views.setCharacterEncoding("UTF-8");
                var mvc = MockMvcBuilders.standaloneSetup(new Page(pending)).setViewResolvers(views).build();
                var result = mvc.perform(get("/test/purchase")).andReturn();
                assertEquals(200, result.getResponse().getStatus());
                String html = result.getResponse().getContentAsString();
                assertTrue(html.contains("Show unresolved only"));
                if (pending) {
                    assertTrue(html.contains("Original supplier item")); assertTrue(html.contains("New: New Supplies (saved with PO)"));
                    assertTrue(html.contains("invoiceSupplierNames[1]")); assertTrue(html.contains("Auto World Spare Parts Est.")); assertTrue(html.contains("CLT29"));
                }
            }
        }
    }
}
