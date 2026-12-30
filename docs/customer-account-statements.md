# Customer Account Statements

Open **Regular Work > Customer Accounts** to view balances, receive payments and
download statements. The sidebar has one customer-account entry rather than
separate Ledger, Credit Collection and Customer Statements entries.
**Account Activity** shows the running account; **Monthly Statement** prepares
the month-end view. Period totals, monthly receipt history and ageing can be
expanded when needed. **Invoice Follow-up** is a secondary action for searching
unpaid/overdue invoices and managing due dates. **Sales Reports** is separate:
it reports business sales, rather than collecting customer payments.

Two independent PDF formats
are available, each with an on-screen preview and a customer-ready PDF:

* **Running Account**: customer invoices and dated payments in a
  selected period, with brought-forward opening balance and running balance.
  Payment method, receipt reference, invoice allocation and bank/cheque details
  are shown. Paid transactions remain in this account history so receipts can
  be reconciled; this is not the separate outstanding-only credit invoice list.
* **Monthly Statement**: all customer invoices, including unpaid
  earlier months. The screen shows opening balance, period invoicing/receipts, closing
  balance, outstanding invoices as at month-end, a separate receipts section,
  and ageing from due date (invoice date when no due date exists). The monthly PDF
  shows only **Outstanding Invoices at Month-End** and its total, with company,
  customer and statement details. Receipt history and ageing remain on screen.

Both formats reconcile the complete customer account, regardless of the sale
type on individual invoices. Mixed sale types do not hide outstanding debt.
Existing sale types are preserved; the update does not reclassify invoices.
Download a PDF to send to the customer. Automatic emailing is not configured.

## Dates And Payment Allocation

Opening balance includes earlier activity. Receipt dates, not cheque maturity
dates, determine which statement a payment appears on. Later receipts are not
included in a historical statement or mistaken for initial invoice payments.
Thus an invoice paid in March can correctly remain outstanding on a January
statement; invoices fully settled by the selected cutoff are omitted from its
monthly outstanding schedule. Statements use current invoice data, including
approved amendments; they are not immutable archived statement snapshots.

Payments received at sale are inferred as stored paid amount less all recorded
collection allocations, including later-dated records. This matches the existing
sale model. Unknown legacy collections without dated records cannot be dated
retroactively and will appear as initial payments; correct those records before
sending a historical statement.

Cheque receive date and cheque date are separate and printed on the running account statement.
Future cheque dates are allowed; future receive dates are not. A cheque receipt
is recorded according to the application's existing credit policy and does not
confirm bank clearance. Cheque clearing/bouncing is not implemented here.

## Receiving Money

From either statement choose **Receive Payment**:

1. Choose **Total account** to allocate oldest unpaid invoices first, or choose
   a **specific invoice**. No individual product-line allocations are required.
2. Enter receive date, amount, cash/card/bank transfer/cheque method and reference.
   Cheques require a number and cheque date.
3. Save. Split invoice allocations share one receipt reference and appear as a
   single receipt with all invoice allocations, not duplicated collections.

Monthly total-account collection can settle earlier unpaid months through the
selected statement month. The selected monthly statement reference is retained
on its receipt even when the payment arrives in a later month. The dialog displays the current collectible balance,
which can differ from historical month-end balance after later payments.
Overpayments, foreign/settled invoices and pre-invoice payment dates are rejected.
Customer/invoice row locks and receipt request tokens protect new statement
collections against concurrent updates and repeated form submissions.

Old Customer Ledger page links redirect to Customer Accounts, preserving the
customer, dates and monthly selection. Existing export and payment endpoints
remain compatible. Cash sale returns/refunds remain in their separate
return workflow; these statements are customer credit-account statements, not a
cash/bank movement or cheque-clearance report. No live funds are transferred.

## Reports And Checks

Jasper templates: `account-running.jrxml` (A4 landscape) and
`account-monthly.jrxml` (A4 portrait). Existing general sale statement templates
are unchanged. No additional database tables are needed for this statement work.

```powershell
mvn '-Dtest=CustomerStatementServiceTest,CustomerStatementReportTest,InvoiceMatchingQueryTest' test
$env:POS_TEST_NODE_MODULES = "$env:TEMP/pos-invoice-workflow-test/node_modules"
$env:POS_TEST_BROWSER = "$env:ProgramFiles/Google/Chrome/Application/chrome.exe"
node --test src/test/js/customer-statement.test.cjs
```

The report test generates synthetic-data previews/PDF checks and HTML fixtures in
`target`. Run it before the optional desktop/mobile browser test. Tests do not
write live customer balances or send statements to customers.
