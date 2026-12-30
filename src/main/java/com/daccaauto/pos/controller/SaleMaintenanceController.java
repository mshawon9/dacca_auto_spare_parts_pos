package com.daccaauto.pos.controller;

import com.daccaauto.pos.dto.sale.SaleEditRequest;
import com.daccaauto.pos.dto.sale.SaleReturnRequest;
import com.daccaauto.pos.entity.SaleType;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.service.SaleMaintenanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.Map;

@Controller @RequestMapping("/sales") @RequiredArgsConstructor
public class SaleMaintenanceController {
    private final SaleMaintenanceService maintenance;
    @GetMapping("/{id}/manage")
    public String page(@PathVariable Long id, @RequestParam(defaultValue = "edit") String operation, Model model) {
        var sale = maintenance.view(id);
        boolean returning = "return".equals(operation);
        if (!returning && sale.saleType() == SaleType.REGULAR && sale.balanceDue().signum() <= 0) throw new DuplicateResourceException("Cash invoices cannot be edited. Use Return.");
        if (returning && (sale.saleType() != SaleType.REGULAR || sale.balanceDue().signum() > 0)) throw new DuplicateResourceException("Use credit editing for unpaid credit invoices.");
        model.addAttribute("saleId", id); model.addAttribute("returning", returning);
        model.addAttribute("pageTitle", returning ? "Return Sale Items" : "Edit Credit Invoice");
        return "sale/manage";
    }
    @GetMapping("/{id}/manage-data") @ResponseBody
    public Object data(@PathVariable Long id) { return maintenance.view(id); }
    @PutMapping("/{id}/credit") @ResponseBody
    public Object edit(@PathVariable Long id, @Valid @RequestBody SaleEditRequest input, Principal principal) {
        maintenance.edit(id, input, principal == null ? "system" : principal.getName());
        return Map.of("message", "Credit invoice updated successfully.");
    }
    @PostMapping("/{id}/returns") @ResponseBody
    public Object returnItems(@PathVariable Long id, @Valid @RequestBody SaleReturnRequest input, Principal principal) {
        return Map.of("returnId", maintenance.returnItems(id, input, principal == null ? "system" : principal.getName()), "message", "Return and refund recorded. Stock restored.");
    }
}
