package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.purchase.PurchaseOrderRequest;
import com.daccaauto.pos.entity.SupplierEntity;
import com.daccaauto.pos.entity.SupplierInvoiceAliasEntity;
import com.daccaauto.pos.exception.DuplicateResourceException;
import com.daccaauto.pos.exception.ResourceNotFoundException;
import com.daccaauto.pos.repository.*;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvoiceSupplierService {
    private final SupplierRepository suppliers;
    private final SupplierInvoiceAliasRepository aliases;
    private final PurchaseOrderRepository purchases;
    private final SupplierService supplierService;
    private final SupplierInvoiceIdentityRepository identities;

    public record Identity(@Size(max = 150) String name, @Size(max = 50) String trn,
                           @Size(max = 30) String phone, @Size(max = 120) String email,
                           @Size(max = 8) List<@Size(max = 150) String> names) {
        public Identity(String name, String trn, String phone, String email) { this(name, trn, phone, email, List.of()); }
    }
    public record Candidate(Long id, String name, String reason, int score, long previousPurchases) { }
    public record Match(String status, String message, List<Candidate> candidates) { }

    public Match match(Identity invoice) {
        List<SupplierEntity> all = suppliers.findAllByOrderByNameAsc();
        String trn = key(invoice.trn());
        List<String> names = new ArrayList<>();
        if (invoice.name() != null && !invoice.name().isBlank()) names.add(invoice.name());
        if (invoice.names() != null) invoice.names().stream().filter(Objects::nonNull).filter(value -> !value.isBlank()).forEach(names::add);
        if (!trn.isEmpty()) {
            List<SupplierEntity> found = all.stream().filter(s -> key(s.getTrnNumber()).equals(trn)).toList();
            var preferred = identities.findByTrnKey(trn);
            if (preferred.isPresent()) {
                SupplierEntity chosen = preferred.get().getSupplier();
                boolean valid = chosen.isActive() && (key(chosen.getTrnNumber()).equals(trn) || (key(chosen.getTrnNumber()).isEmpty() && found.isEmpty()));
                if (valid) return new Match("MATCHED", "Remembered supplier choice for this invoice TRN", List.of(new Candidate(chosen.getId(), chosen.getName(), "Confirmed invoice identity", 100, 0)));
                return new Match("CONFLICT", "The remembered supplier is inactive or its TRN changed. Check supplier records.", List.of());
            }
            if (found.size() > 1 && found.stream().filter(SupplierEntity::isActive).count() > 1) {
                return new Match("CHOOSE_SUPPLIER", "This TRN appears on multiple supplier accounts. Choose the account to use; saving the PO remembers your choice.", found.stream().filter(SupplierEntity::isActive)
                    .map(s -> new Candidate(s.getId(), s.getName(), "Same invoice TRN - choose account", 100, purchases.countBySupplierId(s.getId())))
                    .sorted(Comparator.comparingLong(Candidate::previousPurchases).reversed()).toList());
            }
            if (!found.isEmpty()) return result(found, "TRN", 100);
        }
        Set<Long> remembered = names.stream().map(InvoiceSupplierService::key).filter(value -> !value.isEmpty()).distinct()
            .flatMap(value -> aliases.findByAliasKey(value).stream()).map(a -> a.getSupplier().getId()).collect(Collectors.toSet());
        List<SupplierEntity> rememberedSuppliers = all.stream().filter(s -> remembered.contains(s.getId()) && s.isActive())
            .filter(s -> trn.isEmpty() || key(s.getTrnNumber()).isEmpty() || key(s.getTrnNumber()).equals(trn)).toList();
        if (rememberedSuppliers.size() == 1) return result(rememberedSuppliers, "confirmed invoice name", 98);
        List<Candidate> candidates = new ArrayList<>();
        boolean conflict = false;
        for (SupplierEntity supplier : all) {
            int score = remembered.contains(supplier.getId()) ? 98 : names.stream().mapToInt(value -> !key(value).isEmpty() && key(value).equals(key(supplier.getName())) ? 95
                : !nameCore(value).isEmpty() && nameCore(value).equals(nameCore(supplier.getName())) ? 90 : similarity(value, supplier.getName())).max().orElse(0);
            boolean contact = (!key(invoice.phone()).isEmpty() && key(invoice.phone()).equals(key(supplier.getPhone())))
                || (invoice.email() != null && invoice.email().equalsIgnoreCase(supplier.getEmail()));
            if (score < 90 && contact) score = Math.max(65, Math.min(89, score + 15));
            if (score < 40) continue;
            boolean wrongTrn = !trn.isEmpty() && !key(supplier.getTrnNumber()).isEmpty() && !trn.equals(key(supplier.getTrnNumber()));
            if (wrongTrn) { conflict |= score >= 90; continue; }
            if (!supplier.isActive()) { conflict |= score >= 90; continue; }
            candidates.add(new Candidate(supplier.getId(), supplier.getName(), score >= 90 ? "Company name / remembered name" : "Similar name - confirm supplier",
                score, purchases.countBySupplierId(supplier.getId())));
        }
        candidates.sort(Comparator.comparingInt(Candidate::score).reversed()
            .thenComparing(Comparator.comparingLong(Candidate::previousPurchases).reversed()).thenComparing(Candidate::name));
        long strong = candidates.stream().filter(c -> c.score() >= 90).count();
        if (strong == 1 && !conflict) return new Match("MATCHED", "Supplier recognized", List.of(candidates.getFirst()));
        if (!candidates.isEmpty()) return new Match(conflict ? "CONFLICT" : "CHOOSE_SUPPLIER", conflict
            ? "A close company name has a conflicting TRN or is inactive. Verify supplier identity before continuing."
            : "Choose the correct supplier; previous purchases are shown first within similar matches.", candidates.stream().limit(8).toList());
        return new Match(conflict ? "CONFLICT" : "NEW_SUPPLIER", conflict
            ? "An existing supplier has a conflicting TRN or is inactive. Check supplier details before continuing."
            : "No supplier matched. Review the invoice details to prepare a new supplier.", List.of());
    }

    private Match result(List<SupplierEntity> found, String reason, int score) {
        if (found.size() == 1 && found.getFirst().isActive()) {
            var s = found.getFirst();
            return new Match("MATCHED", "Matched by " + reason, List.of(new Candidate(s.getId(), s.getName(), reason, score, 0)));
        }
        return new Match("CONFLICT", "The TRN belongs to an inactive supplier or multiple records. Resolve it on Suppliers first.", List.of());
    }

    @Transactional
    public SupplierEntity resolve(PurchaseOrderRequest request) {
        Long id = request.getSupplierId();
        if (Long.valueOf(0).equals(id)) {
            var input = request.getNewSupplier();
            if (input == null) throw new DuplicateResourceException("Review the new supplier details before saving.");
            Match match = match(new Identity(input.getName(), input.getTrnNumber(), input.getPhone(), input.getEmail()));
            if (match.status().equals("MATCHED")) id = match.candidates().getFirst().id();
            else if (!match.status().equals("NEW_SUPPLIER") && !(match.status().equals("CHOOSE_SUPPLIER") && request.isNewSupplierConfirmed()
                && match.candidates().stream().allMatch(candidate -> candidate.score() < 90))) {
                throw new DuplicateResourceException("Possible existing supplier: select it before saving to avoid a duplicate.");
            }
            else id = supplierService.create(input).id();
        }
        SupplierEntity supplier = suppliers.findById(id == null ? -1L : id)
            .orElseThrow(() -> new ResourceNotFoundException("Select a supplier before saving."));
        if (!supplier.isActive()) throw new DuplicateResourceException("Selected supplier is inactive.");
        String trn = key(request.getInvoiceSupplierTrnNumber());
        if (!trn.isEmpty() && !key(supplier.getTrnNumber()).isEmpty() && !trn.equals(key(supplier.getTrnNumber()))) {
            throw new DuplicateResourceException("Invoice TRN does not match the selected supplier. Check the supplier.");
        }
        if (!trn.isEmpty() && key(supplier.getTrnNumber()).isEmpty() && suppliers.findAllByOrderByNameAsc().stream()
            .anyMatch(s -> !s.getId().equals(supplier.getId()) && key(s.getTrnNumber()).equals(trn))) {
            throw new DuplicateResourceException("Invoice TRN belongs to another supplier. Select that supplier.");
        }
        List<String> invoiceNames = new ArrayList<>();
        if (request.getInvoiceSupplierName() != null) invoiceNames.add(request.getInvoiceSupplierName());
        if (request.getInvoiceSupplierNames() != null) invoiceNames.addAll(request.getInvoiceSupplierNames());
        for (String alias : invoiceNames.stream().filter(Objects::nonNull).map(InvoiceSupplierService::key).distinct().toList()) {
            if (!alias.isEmpty() && alias.length() <= 150 && !aliases.existsBySupplierIdAndAliasKey(supplier.getId(), alias)) {
                var memory = new SupplierInvoiceAliasEntity(); memory.setSupplier(supplier); memory.setAliasKey(alias); aliases.save(memory);
            }
        }
        if (!trn.isEmpty()) {
            var identity = identities.findByTrnKey(trn).orElseGet(com.daccaauto.pos.entity.SupplierInvoiceIdentityEntity::new);
            identity.setTrnKey(trn); identity.setSupplier(supplier); identities.save(identity);
        }
        return supplier;
    }

    static String key(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static String nameCore(String value) {
        String words = value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}]", " ").strip();
        words = words.replaceAll("\\bl\\s+l\\s+c\\b", "llc").replaceAll("\\bf\\s+z\\s+e\\b", "fze").replaceAll("\\bf\\s+z\\s+c\\b", "fzc");
        return key(words.replaceAll("(?:\\s+(?:llc|ltd|limited|fze|fzc|inc|company|co))+$", ""));
    }

    private static int similarity(String left, String right) {
        String a = nameCore(left), b = nameCore(right);
        if (a.length() < 4 || b.length() < 4) return 0;
        if (a.contains(b) || b.contains(a)) return 40 + (int) (30.0 * Math.min(a.length(), b.length()) / Math.max(a.length(), b.length()));
        Set<String> x = words(left), y = words(right);
        Set<String> union = new HashSet<>(x); union.addAll(y); x.retainAll(y);
        return union.isEmpty() ? 0 : (int) (80.0 * x.size() / union.size());
    }

    private static Set<String> words(String value) {
        return Arrays.stream((value == null ? "" : value.toLowerCase(Locale.ROOT)).split("[^\\p{L}\\p{N}]+"))
            .filter(w -> w.length() > 2 && !Set.of("llc", "ltd", "limited", "company", "fze", "fzc").contains(w)).collect(Collectors.toSet());
    }
}
