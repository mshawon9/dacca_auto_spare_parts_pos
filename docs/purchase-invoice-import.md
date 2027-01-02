# Purchase order invoice images

## Workflow

On Purchase Order Entry, use Upload Image, Take Photo, or Use Phone.
Phone pairing transfers a photo to the laptop with a private, one-use link
that expires in ten minutes. Both devices must reach the app at the same
address. Open the laptop page at its reachable HTTPS address before generating
the connection QR; localhost links cannot reach the laptop from a phone.
Phone photo capture uses the operating system file picker instead of requesting
a browser video stream. Gallery upload is also available.

Preview the photo, then explicitly select Extract with AI. That sends the image
to the configured provider. Images are resized locally; the server accepts real
JPEG/PNG images up to 3 MB and 25 million pixels. One image represents one invoice
page; extraction is capped at 100 product lines. Multi-page/PDF import is not
included. Images are not saved to disk. Phone uploads are temporarily held in
memory until received/disconnected/expired or the server restarts.

Extraction fills the existing PO supplier, invoice ID and date fields directly,
and puts every extracted item in the normal Purchase Items table, including
quantities, unit prices and VAT. Select the warehouse manually. Unknown suppliers
show an Add Supplier suggestion with the extracted name prefilled. Review the
currency/printed-total warnings and correct values in the normal form.
A unique part-number or SKU
match may be selected automatically; brand disambiguates shared part numbers.
Name-only, conflicting identifiers, and multiple-brand matches require a choice.
Name matching checks the stored name and the name with its category prefix
removed. If those do not match, ordered description words provide suggestions.
Supplier invoices do not need a SKU, barcode or part number for these name
suggestions. They still require confirmation to avoid choosing a wrong brand.
Unmatched items remain visible and must be resolved with product search or
New Product before saving. Remove a row with its normal delete button to exclude
it. Matched rows show a compact status; Change product reveals the selector.

New Product opens a prefilled modal. Choose or create category and brand inside
the same modal. Category and brand are independent selections. Creating a product creates its
catalog record immediately, but does not set cost or stock. New categories and
brands are also created immediately and remain if you later cancel the PO.
Duplicate names/brand+part numbers use the application's existing validation.

Categories no longer contain a brand picker or filter. Product entry offers
separate + New Category / + New Brand dialogs with Save & Select, keeping the
unsaved product fields intact. Product filters load all brands and changing
category does not clear a selected brand. Imports and purchase quick-create no
longer create category-brand mappings. Existing products and legacy mapping rows
are preserved; legacy links are cleaned up only when deleting their category or
brand, while product references still prevent unsafe deletion.

The PO uses tax-exclusive unit prices plus a tax percentage per line. If only
tax-inclusive prices are readable, extraction leaves the unit price blank for
manual correction. Discounts/freight/unsupported adjustments produce warnings;
the existing PO has no separate discount/freight fields. Reconcile those amounts
before saving. Differences between selected-line and printed totals are shown.
Prices and tax must have at most two decimal places; quantities must be positive
whole numbers. Unknown tax is left blank, never silently assumed to be 5%.

Tick the invoice review confirmation, then use the normal Save & Update Stock.
There is no separate copy/apply step. Re-extraction replaces only the earlier
extracted rows, preserving manual rows after confirmation. Conflicting invoice
or supplier headers are blocked when manual/saved lines already exist. Missing
products and invalid amounts block submission. The normal save remains responsible
for PO persistence, supplier-product mapping, stock adjustments, cost and history.
Re-extraction changes only the form; database stock/cost changes occur on PO save.

## Configuration and demo

The default provider is `demo`. Try Sample Demo loads a fixed, clearly labelled
example without reading the image, making an external API call, or requiring a
key. The real Extract action never falls back to fabricated demo results.

For free-tier Gemini testing, create a key in https://aistudio.google.com/apikey
and set environment variables in the process that starts Spring Boot:

```powershell
$env:INVOICE_AI_PROVIDER = 'gemini'
$env:INVOICE_AI_API_KEY = 'your-key'
$env:INVOICE_AI_MODEL = 'gemini-3.1-flash-lite'
```

For Anthropic:

```powershell
$env:INVOICE_AI_PROVIDER = 'anthropic'
$env:INVOICE_AI_API_KEY = 'your-key'
$env:INVOICE_AI_MODEL = 'claude-haiku-5-5'
```

Restart the app after changing environment variables. Keys stay on the server;
never place them in JavaScript or commit them. `GEMINI_API_KEY` remains an
alternative when `INVOICE_AI_API_KEY` is unset. The model must support image
input and structured JSON. Both providers use bounded requests, timeouts and
strict response validation. No paid request is made automatically or retried
automatically. Phone pairing requires a single server instance or session
affinity; a multi-server deployment needs shared temporary photo storage.
The extraction deadline defaults to 180 seconds and can be changed with
`app.purchase.invoice-ai.timeout-seconds` or `INVOICE_AI_TIMEOUT_SECONDS`
(positive, at most 600). The UI displays elapsed processing time. Connection
timeouts report network/firewall/proxy issues separately. Logs include provider,
model, status and duration, never API keys or invoice contents. Gemini 3.8/3.7
Flash requests use low thinking to reduce extraction latency. A reverse proxy
or tunnel must allow requests at least as long as the configured deadline.
When no model is set, the service chooses the default model for the selected
provider. Importing into an existing PO requires an explicit duplicate-item
confirmation; a different supplier/invoice header is blocked.

## Cost comparison

Checked against official pages on 2026-10-24. USD standard rates per million
tokens; model tokenization, image resolution and output/reasoning affect the
actual bill, so these are not fixed prices per invoice.

| Model | Input | Output | Use |
| --- | ---: | ---: | --- |
| Claude Haiku 5.5, prompts up to 100k tokens | $0.10 | $0.50 | Lower paid token rates among these current options |
| Gemini 3.1 Flash-Lite | $0.25 | $1.50 | Free tier for eligible accounts; useful for demos |
| Gemini 3.5 Flash-Lite | $0.30 | $2.50 | Newer option; higher standard rates |

For illustration only, 3,000 input tokens plus 1,500 output tokens would cost
about $0.00105 on Haiku 5.5 or $0.003 on Gemini 3.1 Flash-Lite, excluding any
additional reasoning/other billing. Test real supplier invoices to compare
accuracy and total cost rather than token rates alone. Gemini's free tier uses
content to improve its products; paid-tier content is not used for that purpose.
Use synthetic/redacted invoices when evaluating the free tier.

Sources:
- https://ai.google.dev/gemini-api/docs/pricing
- https://ai.google.dev/gemini-api/docs/models/gemini-3.1-flash-lite
- https://platform.claude.com/docs/en/models/haiku-5-5/overview
- https://platform.claude.com/docs/en/about-claude/pricing

## Verification

Run the focused image validation/provider parsing, phone transfer and matching
tests with:

```powershell
mvn '-Dtest=PurchaseInvoiceAiServiceTest,PurchaseInvoicePhoneServiceTest,PurchaseInvoiceMatchServiceTest' test
```

These tests use local HTTP fixtures and do not contact a paid provider. Real
provider extraction requires a configured API key and a readable test invoice.

## Purchase Review Workflow

The purchase page has two steps: supplier/invoice identification and item review.
Invoice extraction fills the existing form; it never posts stock by itself.
The upload panel folds after extraction. Ready rows stay compact and their unit
controls can be opened with Details. Use Show unresolved only to find missing
products, quantities, prices, VAT, or carton/set conversions.

Purchase errors appear in a floating notification with a Go to field action;
item validation also highlights and expands the affected row. Mouse-wheel
scrolling blurs focused numeric inputs so it scrolls without stepping values.
Missing extracted VAT uses `app.purchase.default-tax-percent` (5% by default);
an explicit zero rate is preserved. An unknown unit with pieces-per-unit 1, or
a printed unit of `1`, uses PC. CTN/SET without a known pack size still needs
confirmation; pack sizes are never inferred from purchase quantity.

Supplier recognition checks normalized TRN first, then confirmed company-name
aliases and normalized company names. Partial names and matching contact details
produce ranked suggestions, not a silent selection. Conflicting TRNs and inactive
suppliers need explicit resolution. New supplier details are staged in the form;
the supplier is created in the purchase-save transaction. Similar but distinct
companies can be prepared as new only after explicit confirmation. Duplicate
supplier/invoice numbers are flagged before saving and checked again server-side.

Confirmed product selections teach supplier-specific aliases only when the PO is
saved. Multiple invoice descriptions and codes are retained in
`supplier_product_aliases`; the previous single description/code remain supported
for older records. Matching preserves sizes and punctuation, ignores whitespace
and case, and checks supplier mappings, barcode, SKU, primary and alternative
part numbers. Conflicting identifiers and name-only suggestions require a choice.
Changing supplier rechecks automatic matches while keeping explicitly selected
products. The original invoice name/code are saved on each purchase line,
independent of the catalog name and the existing supplier code.

Invoices can provide up to eight printed seller names (legal and trading names).
For example, KAPICO and Auto World on one header are remembered against the
supplier account chosen when saving the PO. A TRN-to-account preference takes
priority on later imports; duplicate accounts are not merged. Different nonempty
TRNs still block an incorrect selection. Without a TRN, confirmed name aliases
are used; ambiguous aliases require confirmation.

Item codes and printed references are separate from descriptions. `Item Code`
is extracted as the supplier code and `Ref No` as the invoice part/reference.
Both are retained even if the user assigns an entirely different catalog name
or internal part number. A shared description such as STABILIZER LINK cannot
automatically match a new, different item code. A description-only invoice with
multiple previously mapped products requires a choice. Handwritten return marks
are warnings, not automatic deductions from printed quantities.

New Product shows the invoice description separately from the editable catalog
name. Category and brand can use existing entries, approved suggestions, or
Generic defaults. A readable internal reference is previewed from the catalog
name, for example `EME-STK`, with `-2`, `-3` etc. when already used.
It can be regenerated or replaced with a real manufacturer part number.
The regular product form also accepts a blank part number and generates this
reference on save. Clearing the field on edit preserves the existing number;
renaming a product does not change its identity. Sale product labels omit the
part number, but existing number-based search remains available.
Alternative part numbers accept commas or one number per line (255
characters total); SKU and position are in optional details. Creating a product
explicitly adds it to the catalog immediately, but it creates no stock until the
purchase is saved.

### Schema And Deployment

With the existing Hibernate schema-update setting, restarting adds
`supplier_invoice_aliases`, `supplier_invoice_identities`, `purchase_order_supplier_names`,
`supplier_product_aliases`, and nullable `invoice_item_name`, `invoice_supplier_code`
and `invoice_part_number` columns on `purchase_order_lines`.
Back up and review production schema changes before deployment. Existing stock,
purchase totals, product names and supplier codes are not migrated or renumbered.
Aliases accumulate as purchases are confirmed; older descriptions that were
never stored cannot be reconstructed.

### Additional Tests

```powershell
mvn '-Dtest=InvoiceSupplierServiceTest,InvoiceMatchingQueryTest,PurchaseWorkflowTemplateTest,PurchaseOrderUnitsTest,PurchaseInvoiceMatchServiceTest,PurchaseInvoiceAiServiceTest,GeneratedPurchasePartNumberTest' test
```

An optional browser regression uses isolated fixtures and no live database or AI:

```powershell
npm install --prefix "$env:TEMP/pos-invoice-workflow-test" playwright-core@1.51.1 jsdom@26.1.0 --no-save --ignore-scripts --no-audit --no-fund
$env:POS_TEST_NODE_MODULES = "$env:TEMP/pos-invoice-workflow-test/node_modules"
$env:POS_TEST_BROWSER = "$env:ProgramFiles/Google/Chrome/Application/chrome.exe"
node --test src/test/js/purchase-workflow.test.cjs
```

It exercises the real purchase scripts at desktop and phone widths, including
suggestions, manual overrides, alternatives, filtering, supplier changes and
deferred supplier creation. Screenshots are written in the temporary test folder.
