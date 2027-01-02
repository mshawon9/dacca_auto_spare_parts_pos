# Credit Invoice Editing And Sale Returns

## History Actions

Sale History shows LPO / Reference instead of warehouse and sale type. Credit
invoices (including regular invoices with an outstanding balance) have Edit.
Fully paid regular invoices have Return. Pagination and search remain available;
search also checks LPO/reference. The mobile table uses labeled invoice cards.

Credit editing supports customer, invoice date, LPO/reference, VAT type, existing
prices, and new product lines. The invoice number, warehouse, existing quantities
and units stay fixed. Existing items cannot be deleted. New items deduct pieces
from the original warehouse and stock is floored at zero, matching sale entry.
Existing items are not deducted again. Product-level selling prices are not
changed; PC prices are saved for the selected customer.

Collections are preserved. The customer cannot change after money has been
collected; the new total cannot be below collected money. An invoice date cannot
move later than an existing collection date. Every accepted edit stores before
and after snapshots and the authenticated user (or system for an unauthenticated
session) in `sale_revisions`. Repeated or stale saves require a reload.

## Returns

The Return screen records date, reason, cash/card/bank refund method and selected
quantities. Quantities are in the original sale unit, with restored stock in PC.
Refund VAT uses the invoice VAT mode/rate, with cumulative rounding so partial
returns reconcile to a full return. Returns cannot exceed the sold quantity or
the unrefunded paid amount. Credit/unpaid invoices cannot use the cash-return
workflow. Sale row locks and invoice versions protect against simultaneous saves.

`sale_returns` and `sale_return_lines` preserve each refund record. The original
sale quantities, invoice totals and payment amounts remain unchanged, including
the original invoice PDF. History and sale reports display net invoice values
after returns, with a returned-amount indicator in history. These reports group
by the original invoice date, not refund transaction date; the return screen
shows the actual dates and methods separately. This is not a bank/card payment
integration: staff must process the actual cash/card/bank refund separately.

## Customer VAT And Outstanding Statements

Customer Add/Edit has Default Sale VAT Type (Inclusive or Exclusive). Existing
customers without a preference use Inclusive. Sale entry applies the preference
when selecting a customer, but still allows a manual invoice override. Loading
an existing draft or editing an invoice does not silently replace its VAT type.
Always-credit customers can still choose installment or monthly-statement sales.

The credit statement, and monthly/all-date statements for a selected credit customer,
show outstanding invoices only. Fully paid invoices are excluded from the table,
summary and both PDF/Excel exports. General daily reports and sale history still
include paid sales. Ordinary cash-only customer statements remain unchanged.
Credit customers are recognized by Always Credit, explicit credit/monthly sale
history, or an outstanding regular invoice. Customer Ledger remains the full
sale/payment audit trail.

## Deployment And Verification

Back up the database before production deployment. Restart with the existing
Hibernate schema-update configuration to add the new return/audit tables and
nullable customer VAT, returned amount/quantity, and amendment timestamp fields.
No existing invoices, customers, payments or stock are deleted or backfilled.

### Existing MySQL Audit Columns

If editing fails with `Data too long for column 'after_snapshot'` (or
`before_snapshot`), apply [the snapshot column upgrade](sql/expand-sale-revision-snapshots-mysql.sql)
to the application's database after taking a backup:

```sql
ALTER TABLE sale_revisions
    MODIFY COLUMN before_snapshot LONGTEXT NOT NULL,
    MODIFY COLUMN after_snapshot LONGTEXT NOT NULL;
```

Both fields explicitly map to LONGTEXT for new installations. Existing databases
need the upgrade SQL: Hibernate schema-update does not reliably widen existing
LOB columns. The change preserves revision contents; snapshots must not be
truncated or dropped to make an edit succeed. Deploy the updated application and
retry the failed edit after the upgrade.

Focused tests (no live database or payment provider):

```powershell
mvn '-Dtest=SaleEditPersistenceTest,SaleMaintenanceErrorTest,SaleMaintenanceServiceTest,SaleCreditWorkflowTest,InvoiceMatchingQueryTest,SaleInvoiceReferenceTest' test
$env:POS_TEST_NODE_MODULES = "$env:TEMP/pos-invoice-workflow-test/node_modules"
$env:POS_TEST_BROWSER = "$env:ProgramFiles/Google/Chrome/Application/chrome.exe"
node --test src/test/js/sale-maintenance.test.cjs
```

The browser test needs the same temporary jsdom/playwright-core dependencies as
the purchase workflow tests. It exercises credit editing and cash returns at
desktop and mobile sizes, including confirmation and backdrop cleanup.
