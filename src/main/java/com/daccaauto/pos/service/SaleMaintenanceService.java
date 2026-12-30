package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.exception.ResourceNotFoundException;
import com.daccaauto.pos.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional
public class SaleMaintenanceService {
    private final SaleRepository sales;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final ProductStockRepository stocks;
    private final StockAdjustmentRepository adjustments;
    private final SalePaymentRepository payments;
    private final SaleRevisionRepository revisions;
    private final SaleReturnRepository returns;
    private final CustomerProductPriceRepository customerPrices;

    public record Item(Long id, Long productId, String name, BigDecimal quantity, BigDecimal unitPrice,
                       PurchaseUnit saleUnit, Integer piecesPerUnit, BigDecimal returnedQuantity) { }
    public record ReturnSummary(Long id, LocalDate date, BigDecimal refund, PaymentMethod method, String reason) { }
    public record View(Long id, Long version, String invoiceNo, Long customerId, String customerName, String storeName,
                       Long storeId, LocalDate saleDate, String reference, SaleType saleType, VatMode vatMode,
                       BigDecimal vatPercent, BigDecimal total, BigDecimal paidAmount, BigDecimal balanceDue,
                       BigDecimal returnedTotal, List<Item> lines, List<ReturnSummary> returns) { }

    @Transactional(readOnly = true)
    public View view(Long id) {
        return map(sales.findWithLinesById(id).orElseThrow(() -> new ResourceNotFoundException("Sale not found.")));
    }

    public void edit(Long id, SaleEditRequest input, String actor) {
        SaleEntity sale = locked(id, input.getVersion());
        if (sale.getSaleType() == SaleType.REGULAR && sale.getBalanceDue().signum() <= 0) fail("Only credit invoices can be edited. Use Return for a cash invoice.");
        CustomerEntity customer = customers.findById(input.getCustomerId()).orElseThrow(() -> new ResourceNotFoundException("Select a customer."));
        if (!customer.isActive() && (sale.getCustomer() == null || !customer.getId().equals(sale.getCustomer().getId()))) fail("Select an active customer.");
        List<SalePaymentEntity> collections = payments.findBySaleIdOrderByReceiveDateDescIdDesc(id);
        boolean customerChanged = sale.getCustomer() == null || !Objects.equals(customer.getId(), sale.getCustomer().getId());
        if (customerChanged && (sale.getPaidAmount().signum() > 0 || !collections.isEmpty())) fail("Customer cannot be changed after money has been collected for this invoice.");
        if (input.getSaleDate() == null || input.getVatMode() == null || input.getLines() == null || input.getLines().isEmpty()) fail("Date, VAT type and invoice items are required.");
        if (input.getReference() != null && input.getReference().length() > 250) fail("LPO / Reference must be 250 characters or fewer.");
        if (collections.stream().anyMatch(p -> p.getReceiveDate().isBefore(input.getSaleDate()))) fail("Invoice date cannot be later than an existing collection date.");
        Map<Long, SaleLineEntity> existing = new HashMap<>();
        sale.getLines().forEach(line -> existing.put(line.getId(), line));
        Set<Long> seen = new HashSet<>();
        Map<Long, ProductEntity> newProducts = new HashMap<>();
        BigDecimal subtotal = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (SaleEditRequest.Line line : input.getLines()) {
            validate(line.quantity(), line.unitPrice(), line.saleUnit(), line.piecesPerUnit());
            if (line.id() != null) {
                var old = existing.get(line.id());
                if (old == null || !seen.add(line.id())) fail("Invoice item is invalid or repeated. Reload the invoice.");
                if (!Objects.equals(old.getProduct().getId(), line.productId()) || old.getQuantity().compareTo(line.quantity()) != 0
                    || old.getSaleUnit() != line.saleUnit() || !Objects.equals(old.getPiecesPerUnit(), line.piecesPerUnit())) {
                    fail("Existing product quantities and units are fixed. You can change prices or add new items.");
                }
            } else {
                ProductEntity product = products.findById(line.productId()).orElseThrow(() -> new ResourceNotFoundException("Product not found."));
                if (!product.isActive()) fail("New items must use active products.");
                newProducts.put(product.getId(), product);
            }
            Amount amount = amount(line.quantity(), line.unitPrice(), input.getVatMode(), sale.getVatPercent());
            subtotal = subtotal.add(amount.net()); vat = vat.add(amount.vat());
        }
        if (seen.size() != existing.size()) fail("Existing items cannot be removed from a completed credit invoice.");
        BigDecimal total = money(subtotal.add(vat));
        if (total.compareTo(sale.getPaidAmount()) < 0) fail("Updated total cannot be less than the amount already collected.");
        String before = snapshot(sale);
        sale.setCustomer(customer); sale.setSaleDate(input.getSaleDate()); sale.setNote(trim(input.getReference())); sale.setVatMode(input.getVatMode());
        sale.setSubTotal(money(subtotal)); sale.setVatAmount(money(vat)); sale.setTotal(total);
        sale.setBalanceDue(money(total.subtract(sale.getPaidAmount())));
        sale.setLastAmendedAt(java.time.OffsetDateTime.now());
        if (customer.getDefaultCreditDays() != null) sale.setDueDate(input.getSaleDate().plusDays(customer.getDefaultCreditDays()));
        else if (sale.getSaleType() == SaleType.MONTHLY_STATEMENT) sale.setDueDate(input.getSaleDate().plusMonths(1));
        for (var line : input.getLines().stream().sorted(Comparator.comparing(SaleEditRequest.Line::productId)).toList()) {
            SaleLineEntity entity = line.id() == null ? new SaleLineEntity() : existing.get(line.id());
            if (line.id() == null) {
                ProductEntity product = newProducts.get(line.productId());
                entity.setSale(sale); entity.setProduct(product); entity.setQuantity(line.quantity());
                entity.setSaleUnit(line.saleUnit()); entity.setPiecesPerUnit(line.piecesPerUnit());
                BigDecimal pieces = PurchaseUnits.stockQuantity(line.quantity(), line.piecesPerUnit());
                ProductStockEntity stock = stock(sale, product);
                entity.setCostPrice(stock.getCostPrice());
                changeStock(sale, stock, stock.getQuantity().subtract(pieces).max(BigDecimal.ZERO), "Credit invoice addition " + sale.getInvoiceNo());
                sale.getLines().add(entity);
            }
            entity.setUnitPrice(money(line.unitPrice()));
            entity.setLineTotal(amount(line.quantity(), line.unitPrice(), sale.getVatMode(), sale.getVatPercent()).total());
            if (entity.getSaleUnit() == PurchaseUnit.PC) {
                var price = customerPrices.findByCustomerIdAndProductId(customer.getId(), entity.getProduct().getId()).orElseGet(CustomerProductPriceEntity::new);
                price.setCustomer(customer); price.setProduct(entity.getProduct()); price.setUnitPrice(entity.getUnitPrice()); customerPrices.save(price);
            }
        }
        var revision = new SaleRevisionEntity(); revision.setSale(sale); revision.setChangedBy(actor(actor));
        revision.setBeforeSnapshot(before); revision.setAfterSnapshot(snapshot(sale)); revisions.save(revision);
        sales.saveAndFlush(sale);
    }

    public Long returnItems(Long id, SaleReturnRequest input, String actor) {
        SaleEntity sale = locked(id, input.getVersion());
        if (sale.getSaleType() != SaleType.REGULAR || sale.getBalanceDue().signum() > 0) fail("Returns are available for fully paid regular/cash invoices only.");
        if (input.getReturnDate() == null || input.getReturnDate().isBefore(sale.getSaleDate()) || input.getReturnDate().isAfter(LocalDate.now())) fail("Return date must be between the invoice date and today.");
        if (input.getReason() == null || input.getReason().isBlank() || input.getReason().length() > 250) fail("Enter a return reason (up to 250 characters).");
        if (input.getRefundMethod() == null || !Set.of(PaymentMethod.CASH, PaymentMethod.CARD, PaymentMethod.BANK_TRANSFER).contains(input.getRefundMethod())) fail("Choose Cash, Card or Bank Transfer for the refund.");
        if (input.getLines() == null || input.getLines().isEmpty()) fail("Select at least one item to return.");
        Map<Long, SaleLineEntity> existing = new HashMap<>(); sale.getLines().forEach(line -> existing.put(line.getId(), line));
        Set<Long> seen = new HashSet<>();
        var note = new SaleReturnEntity(); note.setSale(sale); note.setReturnDate(input.getReturnDate());
        note.setReason(input.getReason().trim()); note.setRefundMethod(input.getRefundMethod()); note.setRecordedBy(actor(actor));
        BigDecimal refund = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (var requested : input.getLines()) {
            SaleLineEntity line = existing.get(requested.lineId());
            if (line == null || !seen.add(requested.lineId())) fail("Return item is invalid or repeated.");
            validate(requested.quantity(), line.getUnitPrice(), line.getSaleUnit(), line.getPiecesPerUnit());
            BigDecimal returned = line.getReturnedQuantity().add(requested.quantity());
            if (returned.compareTo(line.getQuantity()) > 0) fail("Return quantity exceeds the remaining quantity for " + line.getProduct().getName() + ".");
            // Use cumulative amounts so partial returns reconcile exactly with the original invoice rounding.
            Amount previous = amount(line.getReturnedQuantity(), line.getUnitPrice(), sale.getVatMode(), sale.getVatPercent());
            Amount current = amount(returned, line.getUnitPrice(), sale.getVatMode(), sale.getVatPercent());
            var item = new SaleReturnLineEntity(); item.setSaleReturn(note); item.setSaleLine(line); item.setQuantity(requested.quantity());
            item.setRefundAmount(money(current.total().subtract(previous.total()))); item.setVatAmount(money(current.vat().subtract(previous.vat())));
            note.getLines().add(item); refund = refund.add(item.getRefundAmount()); vat = vat.add(item.getVatAmount());
        }
        if (sale.getReturnedTotal().add(refund).compareTo(sale.getPaidAmount()) > 0) fail("Refund cannot exceed the unrefunded amount paid.");
        for (var item : note.getLines().stream().sorted(Comparator.comparing(line -> line.getSaleLine().getProduct().getId())).toList()) {
            SaleLineEntity line = item.getSaleLine();
            ProductStockEntity stock = stock(sale, line.getProduct());
            BigDecimal pieces = PurchaseUnits.stockQuantity(item.getQuantity(), line.getPiecesPerUnit());
            changeStock(sale, stock, stock.getQuantity().add(pieces), "Sale return " + sale.getInvoiceNo() + " - " + note.getReason());
            line.setReturnedQuantity(line.getReturnedQuantity().add(item.getQuantity()));
        }
        note.setRefundAmount(money(refund)); note.setVatAmount(money(vat));
        sale.setReturnedTotal(money(sale.getReturnedTotal().add(refund))); sale.setReturnedVat(money(sale.getReturnedVat().add(vat)));
        // The original invoice/payment amounts stay unchanged; refund records supply the financial reversal.
        sales.saveAndFlush(sale);
        return returns.save(note).getId();
    }

    private SaleEntity locked(Long id, Long version) {
        SaleEntity sale = sales.findForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Sale not found."));
        if (version == null || !Objects.equals(version, sale.getVersion())) fail("This invoice changed in another window. Reload before saving.");
        return sale;
    }
    private ProductStockEntity stock(SaleEntity sale, ProductEntity product) {
        return stocks.findForUpdate(sale.getStore().getId(), product.getId()).orElseGet(() -> {
            var stock = new ProductStockEntity(); stock.setStore(sale.getStore()); stock.setProduct(product); stock.setQuantity(BigDecimal.ZERO); return stock;
        });
    }
    private void changeStock(SaleEntity sale, ProductStockEntity stock, BigDecimal next, String reason) {
        if (next.signum() < 0 || (long) next.precision() - next.scale() > 16) fail("Updated stock quantity is too large or invalid.");
        var record = new StockAdjustmentEntity(); record.setStore(sale.getStore()); record.setProduct(stock.getProduct());
        record.setPreviousQuantity(stock.getQuantity()); record.setNewQuantity(next);
        record.setAdjustmentQuantity(next.subtract(stock.getQuantity()).abs());
        record.setAdjustmentType(next.compareTo(stock.getQuantity()) >= 0 ? StockAdjustmentType.INCREASE : StockAdjustmentType.DECREASE);
        record.setNote(reason.length() > 250 ? reason.substring(0, 250) : reason); adjustments.save(record);
        stock.setQuantity(next); stocks.save(stock);
    }
    private View map(SaleEntity sale) {
        return new View(sale.getId(), sale.getVersion(), sale.getInvoiceNo(), sale.getCustomer() == null ? null : sale.getCustomer().getId(),
            sale.getCustomer() == null ? "Walk-in customer" : sale.getCustomer().getName(), sale.getStore().getName(), sale.getStore().getId(),
            sale.getSaleDate(), sale.getNote(), sale.getSaleType(), sale.getVatMode(), sale.getVatPercent(), sale.getTotal(), sale.getPaidAmount(), sale.getBalanceDue(), sale.getReturnedTotal(),
            sale.getLines().stream().map(line -> new Item(line.getId(), line.getProduct().getId(), line.getProduct().getName() + " | " + line.getProduct().getPartNumber()
                + (line.getProduct().getBrand() == null ? "" : " | " + line.getProduct().getBrand().getName()), line.getQuantity(), line.getUnitPrice(), line.getSaleUnit(), line.getPiecesPerUnit(), line.getReturnedQuantity())).toList(),
            returns.findBySaleIdOrderByIdDesc(sale.getId()).stream().map(r -> new ReturnSummary(r.getId(), r.getReturnDate(), r.getRefundAmount(), r.getRefundMethod(), r.getReason())).toList());
    }
    private String snapshot(SaleEntity sale) {
        Map<String, Object> snapshot = new LinkedHashMap<>(); snapshot.put("invoice", sale.getInvoiceNo());
        snapshot.put("customerId", sale.getCustomer() == null ? null : sale.getCustomer().getId()); snapshot.put("date", sale.getSaleDate().toString());
        snapshot.put("reference", sale.getNote()); snapshot.put("vatMode", sale.getVatMode().name()); snapshot.put("total", sale.getTotal());
        snapshot.put("paid", sale.getPaidAmount()); snapshot.put("balance", sale.getBalanceDue());
        snapshot.put("lines", sale.getLines().stream().map(line -> Map.of("productId", line.getProduct().getId(), "quantity", line.getQuantity(),
            "price", line.getUnitPrice(), "unit", line.getSaleUnit().name(), "piecesPerUnit", line.getPiecesPerUnit())).toList());
        return JsonMapper.builder().build().writeValueAsString(snapshot);
    }
    private static void validate(BigDecimal quantity, BigDecimal price, PurchaseUnit unit, Integer pieces) {
        if (quantity == null || quantity.signum() <= 0 || quantity.stripTrailingZeros().scale() > 0 || (long) quantity.precision() - quantity.scale() > 15) fail("Quantity must be a positive whole number within the supported limit.");
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 2 || (long) price.precision() - price.scale() > 17) fail("Price must be positive, within the supported limit, with at most two decimals.");
        if (unit == null) fail("Select a unit.");
        if (pieces == null) fail("Enter pieces per unit.");
        PurchaseUnits.validate(unit, pieces); PurchaseUnits.stockQuantity(quantity, pieces);
    }
    private static Amount amount(BigDecimal qty, BigDecimal price, VatMode mode, BigDecimal rate) {
        BigDecimal gross = money(qty.multiply(price));
        if (mode == VatMode.INCLUSIVE) {
            BigDecimal net = gross.divide(BigDecimal.ONE.add(rate.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)), 2, RoundingMode.HALF_UP);
            return new Amount(net, gross.subtract(net), gross);
        }
        BigDecimal vat = gross.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        return new Amount(gross, vat, gross.add(vat));
    }
    private static BigDecimal money(BigDecimal value) {
        BigDecimal result = value.setScale(2, RoundingMode.HALF_UP);
        if (result.precision() > 19) fail("Invoice amount is too large. Reduce the quantity or unit price.");
        return result;
    }
    private static String trim(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private static String actor(String value) { return value == null ? "system" : value.substring(0, Math.min(100, value.length())); }
    private static void fail(String message) { throw new DuplicateResourceException(message); }
    private record Amount(BigDecimal net, BigDecimal vat, BigDecimal total) { }
}
