package com.daccaauto.pos.service;

import com.daccaauto.pos.controller.SaleMaintenanceController;
import com.daccaauto.pos.dto.sale.SaleEditRequest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class SaleMaintenanceErrorTest {
    @Test void databaseErrorsReturnTraceableReferenceWithoutLeakingSql() throws Exception {
        var service = new SaleMaintenanceService(null, null, null, null, null, null, null, null, null) {
            @Override public void edit(Long id, SaleEditRequest input, String actor) {
                throw new DataIntegrityViolationException("private SQL details");
            }
        };
        var mvc = MockMvcBuilders.standaloneSetup(new SaleMaintenanceController(service)).build();
        var response = mvc.perform(put("/sales/10/credit").contentType("application/json").content("""
            {"version":0,"customerId":1,"saleDate":"2026-01-01","vatMode":"INCLUSIVE",
             "lines":[{"productId":1,"quantity":1,"unitPrice":5,"saleUnit":"PC","piecesPerUnit":1}]}
            """)).andReturn().getResponse();
        assertEquals(500, response.getStatus());
        String json = response.getContentAsString();
        assertTrue(json.contains("Your changes are still on screen"));
        assertTrue(json.matches("(?s).*SALE-[0-9A-F]{8}.*"));
        assertFalse(json.contains("private SQL details"));
    }
}
