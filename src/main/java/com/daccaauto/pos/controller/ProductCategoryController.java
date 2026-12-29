package com.daccaauto.pos.controller;

import com.daccaauto.pos.dto.category.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.exception.ResourceNotFoundException;
import com.daccaauto.pos.service.ProductCategoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/categories")
@RequiredArgsConstructor
public class ProductCategoryController {
    private final ProductCategoryService productCategoryService;

    @GetMapping
    public String page(Model model) {
        prepare(model, new ProductCategoryCreateRequest(), null, false);
        return "category/list";
    }

    @PostMapping("/quick-create")
    @ResponseBody
    public ProductCategoryResponse quickCreate(@Valid @RequestBody ProductCategoryCreateRequest request) {
        return productCategoryService.create(request);
    }

    @GetMapping("/{id}")
    public String details(@PathVariable Long id, Model model) {
        model.addAttribute("category", productCategoryService.getById(id));
        return "category/details";
    }

    @GetMapping("/{id}/edit-data")
    @ResponseBody
    public ProductCategoryUpdateRequest getEditData(@PathVariable Long id) {
        var category = productCategoryService.getById(id);
        var form = new ProductCategoryUpdateRequest();
        form.setName(category.name()); form.setDescription(category.description());
        form.setHideInInvoice(category.hideInInvoice()); form.setActive(category.active());
        return form;
    }

    @PostMapping("/create")
    public String create(@Valid @ModelAttribute("form") ProductCategoryCreateRequest request, BindingResult errors,
                         Model model, RedirectAttributes flash) {
        if (!errors.hasErrors()) {
            try {
                productCategoryService.create(request);
                flash.addFlashAttribute("successMessage", "Category created successfully.");
                return "redirect:/categories";
            } catch (DuplicateResourceException | ResourceNotFoundException ex) { model.addAttribute("errorMessage", ex.getMessage()); }
        }
        prepare(model, request, null, true);
        return "category/list";
    }

    @PostMapping("/{id}/edit")
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") ProductCategoryUpdateRequest request,
                         BindingResult errors, Model model, RedirectAttributes flash) {
        if (!errors.hasErrors()) {
            try {
                productCategoryService.update(id, request);
                flash.addFlashAttribute("successMessage", "Category updated successfully.");
                return "redirect:/categories";
            } catch (DuplicateResourceException | ResourceNotFoundException ex) { model.addAttribute("errorMessage", ex.getMessage()); }
        }
        prepare(model, request, id, true);
        return "category/list";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes flash) {
        try {
            productCategoryService.delete(id);
            flash.addFlashAttribute("successMessage", "Category deleted successfully.");
        } catch (DuplicateResourceException | ResourceNotFoundException ex) { flash.addFlashAttribute("errorMessage", ex.getMessage()); }
        return "redirect:/categories";
    }

    private void prepare(Model model, Object form, Long id, boolean showModal) {
        model.addAttribute("categories", productCategoryService.getAll());
        model.addAttribute("form", form);
        model.addAttribute("modalTitle", id == null ? "Create Category" : "Edit Category");
        model.addAttribute("modalAction", id == null ? "/categories/create" : "/categories/" + id + "/edit");
        model.addAttribute("editMode", id != null);
        model.addAttribute("showCategoryModal", showModal);
    }
}
