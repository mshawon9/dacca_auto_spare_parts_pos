package com.daccaauto.pos.controller;

import com.daccaauto.pos.dto.sale.*;
import com.daccaauto.pos.entity.PaymentMethod;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.repository.CustomerRepository;
import com.daccaauto.pos.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Controller @RequestMapping("/customer-statements") @RequiredArgsConstructor
public class CustomerStatementController {
    private final CustomerStatementService statements;
    private final CustomerLedgerService collections;
    private final CustomerRepository customers;
    private final ReportPdfService pdf;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    @GetMapping
    public String page(@RequestParam(required = false) Long customerId, @RequestParam(defaultValue = "regular") String type,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
                       @RequestParam(required = false) String month, Model model) {
        YearMonth selected = month(month); String normalized = CustomerStatementService.normalizeType(type);
        var statement = statements.build(customerId, start(fromDate), toDate, normalized, selected);
        var collectible = statements.collectible(customerId, normalized, selected);
        model.addAttribute("statement", statement); model.addAttribute("customerId", customerId); model.addAttribute("type", normalized);
        model.addAttribute("month", selected.toString()); model.addAttribute("fromDate", statement.fromDate()); model.addAttribute("toDate", statement.toDate());
        model.addAttribute("customers", customers.findAll(Sort.by("name")));
        model.addAttribute("collectible", collectible); model.addAttribute("collectibleTotal", collectible.stream().map(CustomerAccountStatement.Invoice::balance).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("paymentMethods", Arrays.stream(PaymentMethod.values()).filter(method -> method != PaymentMethod.CREDIT).toList());
        model.addAttribute("collectionToken", UUID.randomUUID().toString()); model.addAttribute("today", LocalDate.now());
        model.addAttribute("pageTitle", "Customer Accounts");
        model.addAttribute("statementTitle", "monthly".equals(normalized) ? "Monthly Customer Statement" : "Account Activity");
        return "customer-statement/list";
    }

    @GetMapping("/export.pdf")
    public ResponseEntity<byte[]> export(@RequestParam Long customerId, @RequestParam(defaultValue = "regular") String type,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate, @RequestParam(required = false) String month) {
        var statement = statements.build(customerId, start(fromDate), toDate, type, month(month));
        boolean monthly = "monthly".equals(statement.type());
        Map<String, Object> params = new HashMap<>();
        params.put("REPORT_TITLE", monthly ? "MONTHLY STATEMENT OF ACCOUNT" : "RUNNING ACCOUNT STATEMENT");
        params.put("P_CUSTOMER_NAME", statement.customerName()); params.put("P_CUSTOMER_ADDRESS", statement.address()); params.put("P_CUSTOMER_TRN", statement.trn());
        params.put("P_PERIOD", date(statement.fromDate()) + " to " + date(statement.toDate()));
        params.put("P_AS_OF", date(statement.toDate())); params.put("P_GENERATED", date(LocalDate.now()));
        params.put("P_STATEMENT_NO", (monthly ? "MS-" : "RA-") + customerId + "-" + statement.toDate());
        params.put("P_OPENING", statement.openingBalance()); params.put("P_INVOICED", statement.invoiced()); params.put("P_RECEIVED", statement.received()); params.put("P_CLOSING", statement.closingBalance());
        for (int i = 0; i < 5; i++) params.put("P_AGING_" + i, statement.aging().get(i));
        List<Map<String, Object>> rows = new ArrayList<>();
        if (monthly) {
            for (var invoice : statement.outstandingInvoices()) rows.add(row("Outstanding Invoices at Month-End", date(invoice.date()), invoice.invoiceNo(),
                "LPO: " + dash(invoice.reference()) + "\nDue: " + date(invoice.dueDate()), "", invoice.total(), invoice.paid(), invoice.balance()));
            if (statement.outstandingInvoices().isEmpty()) rows.add(row("Outstanding Invoices at Month-End", "", "", "No unpaid invoices as at the statement date.", "", null, null, null));
        } else for (var entry : statement.entries()) rows.add(row("", date(entry.entryDate()), entry.reference(), entry.entryType() +
            (entry.description() == null ? "" : " | " + entry.description()) + cheque(entry.paymentMethod(), entry.chequeNumber(), entry.chequeDate()),
            method(entry.paymentMethod()), entry.debit().signum() == 0 ? null : entry.debit(), entry.credit().signum() == 0 ? null : entry.credit(), entry.balance()));
        byte[] bytes = pdf.generate(monthly ? "account-monthly" : "account-running", params, rows);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION,
            "inline; filename=\"" + (monthly ? "monthly-statement-" : "running-statement-") + customerId + "-" + statement.toDate() + ".pdf\"").body(bytes);
    }

    @PostMapping("/collect")
    public String collect(@RequestParam Long customerId, @RequestParam(defaultValue = "regular") String type,
        @RequestParam(required = false) String month, @RequestParam(required = false) String fromDate, @RequestParam(required = false) String toDate,
        @Valid @ModelAttribute CreditCollectionRequest request, BindingResult errors, RedirectAttributes flash) {
        String normalized = CustomerStatementService.normalizeType(type);
        String redirect = "redirect:/customer-statements?customerId=" + customerId + "&type=" + normalized + "&month=" + month(month)
            + (fromDate == null || fromDate.isBlank() ? "" : "&fromDate=" + LocalDate.parse(fromDate)) + (toDate == null || toDate.isBlank() ? "" : "&toDate=" + LocalDate.parse(toDate));
        if (errors.hasErrors()) { flash.addFlashAttribute("errorMessage", "Check the receive date, amount and payment details."); return redirect; }
        try {
            collections.collectCustomerPayment(customerId, normalized, month(month), request);
            flash.addFlashAttribute("successMessage", "Payment recorded and allocated. It appears on statements for its receive date.");
        } catch (DuplicateResourceException ex) { flash.addFlashAttribute("errorMessage", ex.getMessage()); }
        return redirect;
    }
    private static Map<String, Object> row(String section, String date, String reference, String details, String method, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
        Map<String, Object> row = new HashMap<>(); row.put("section", section); row.put("entryDate", date); row.put("reference", reference);
        row.put("details", details); row.put("method", method); row.put("debit", debit); row.put("credit", credit); row.put("balance", balance); return row;
    }
    private static LocalDate start(LocalDate value) { return value == null ? YearMonth.now().atDay(1) : value; }
    private static YearMonth month(String value) { return value == null || value.isBlank() ? YearMonth.now() : YearMonth.parse(value); }
    private static String date(LocalDate value) { return value == null ? "-" : DATE.format(value); }
    private static String dash(String value) { return value == null || value.isBlank() ? "-" : value; }
    private static String method(PaymentMethod value) { return value == null ? "" : switch (value) {
        case BANK_TRANSFER -> "Bank transfer"; case CHEQUE -> "Cheque received"; case CASH -> "Cash"; case CARD -> "Card"; case OTHER -> "Other"; case CREDIT -> "Credit";
    }; }
    private static String cheque(PaymentMethod method, String number, LocalDate date) { return method == PaymentMethod.CHEQUE ? "\nCheque: " + dash(number) + " | Date: " + date(date) : ""; }
}
