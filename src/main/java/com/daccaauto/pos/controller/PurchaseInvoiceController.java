package com.daccaauto.pos.controller;

import com.daccaauto.pos.dto.category.ProductCategoryCreateRequest;
import com.daccaauto.pos.dto.category.ProductCategoryResponse;
import com.daccaauto.pos.dto.product.ProductCreateRequest;
import com.daccaauto.pos.dto.purchase.InvoiceExtraction;
import com.daccaauto.pos.entity.ProductPosition;
import com.daccaauto.pos.service.*;
import com.daccaauto.pos.service.PurchaseInvoiceMatchService.Query;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/purchase-orders/invoice")
@RequiredArgsConstructor
public class PurchaseInvoiceController {
    private final PurchaseInvoiceAiService ai;
    private final PurchaseInvoiceMatchService matches;
    private final PurchaseInvoiceProductService products;
    private final ProductCategoryService categories;
    private final BrandService brands;
    private final InvoiceSupplierService suppliers;
    private final com.daccaauto.pos.repository.PurchaseOrderRepository orders;

    @GetMapping("/duplicate")
    public Map<String, Boolean> duplicate(@RequestParam Long supplierId, @RequestParam String invoiceId,
                                          @RequestParam(required = false) Long purchaseId) {
        String number = invoiceId.trim();
        if (number.length() > 80) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Invoice number is too long.");
        return Map.of("duplicate", supplierId > 0 && !number.isEmpty() && (purchaseId == null
            ? orders.existsBySupplierIdAndInvoiceIdIgnoreCase(supplierId, number)
            : orders.existsBySupplierIdAndInvoiceIdIgnoreCaseAndIdNot(supplierId, number, purchaseId)));
    }

    @PostMapping("/supplier-match")
    public InvoiceSupplierService.Match supplierMatch(@Valid @RequestBody InvoiceSupplierService.Identity identity) {
        return suppliers.match(identity);
    }

    @PostMapping("/extract")
    public InvoiceExtraction extract(@RequestParam("file") MultipartFile file) { return ai.extract(file); }

    @PostMapping("/demo")
    public InvoiceExtraction demo() { return ai.demo(); }

    public record MatchBatch(@NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Query> lines) { }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> extractionError(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("error", ex.getReason() == null ? "Invoice request failed." : ex.getReason()));
    }

    @PostMapping("/match")
    public List<PurchaseInvoiceMatchService.Match> match(@Valid @RequestBody MatchBatch batch) {
        return batch.lines().stream().map(matches::match).toList();
    }

    @GetMapping("/references")
    public Map<String, Object> references() {
        return Map.of("categories", categories.getAll().stream().filter(ProductCategoryResponse::active).toList(),
            "brands", brands.getAll().stream().filter(b -> b.active()).toList(),
            "positions", Arrays.stream(ProductPosition.values()).map(p -> Map.of("value", p.name(), "text", p.getDisplayName())).toList());
    }

    @PostMapping("/categories")
    public ProductCategoryResponse category(@Valid @RequestBody ProductCategoryCreateRequest request) { return categories.create(request); }

    public record QuickProduct(@jakarta.validation.constraints.NotBlank @Size(max = 200) String name,
                               @Size(max = 100) String partNumber, @Size(max = 100) String sku,
                               Long categoryId, Long brandId, ProductPosition position,
                               @Size(max = 255) @jakarta.validation.constraints.Pattern(regexp = "^[A-Za-z0-9._/\\- ,]*$") String alternativePartNumber) { }

    public record PartRequest(@jakarta.validation.constraints.NotBlank @Size(max = 200) String name, Long categoryId, Long brandId, boolean regenerate) { }

    @PostMapping("/part-number")
    public Map<String, String> suggestPartNumber(@Valid @RequestBody PartRequest input) {
        return Map.of("partNumber", products.suggestPartNumber(input.name(), input.categoryId(), input.brandId(), input.regenerate()));
    }

    @PostMapping("/products")
    public PurchaseOrderController.ProductOption product(@Valid @RequestBody QuickProduct input) {
        var request = new ProductCreateRequest();
        request.setName(input.name());
        request.setPartNumber(input.partNumber());
        request.setSku(input.sku());
        request.setCategoryId(input.categoryId());
        request.setBrandId(input.brandId());
        request.setPosition(input.position());
        request.setAlternativePartNumber(input.alternativePartNumber());
        var product = products.create(request);
        return new PurchaseOrderController.ProductOption(product.id(), product.name() + " | Category: " + product.categoryName()
            + " | Brand: " + product.brandName() + " | Part: " + product.partNumber());
    }
}
