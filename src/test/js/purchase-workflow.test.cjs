const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
let JSDOM, chromium;
try {
    const modules = process.env.POS_TEST_NODE_MODULES;
    ({JSDOM} = require(modules ? path.join(modules, 'jsdom') : 'jsdom'));
    ({chromium} = require(modules ? path.join(modules, 'playwright-core') : 'playwright-core'));
} catch (_) { /* Optional browser test dependencies are kept outside the application. */ }

const root = path.resolve(__dirname, '../../..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
function fixtureHtml() {
    const dom = new JSDOM(read('src/main/resources/templates/purchase-order/form.html'));
    const doc = dom.window.document;
    const fragment = new JSDOM(read('src/main/resources/templates/purchase-order/invoice-import.html'));
    doc.querySelector('#purchaseInvoiceTools').innerHTML = fragment.window.document.querySelector('#invoiceImportCard').outerHTML;
    for (const input of doc.querySelectorAll('[th\\:field]')) {
        const name = input.getAttribute('th:field').slice(2, -1); input.name = name; if (!input.id) input.id = name;
    }
    for (const node of doc.querySelectorAll('[th\\:replace]')) node.remove();
    for (const node of doc.querySelectorAll('.alert[th\\:if]')) node.remove();
    doc.querySelector('#purchaseLines').innerHTML = '';
    doc.querySelector('#supplierId').innerHTML = '<option value="">Select supplier</option><option value="7">GWD LLC</option><option value="8">Other Supplier</option>';
    doc.querySelector('#storeId').innerHTML = '<option value="1" selected>Main Warehouse</option>';
    doc.querySelector('#purchaseDate').value = '20-12-2026';
    doc.querySelector('#invoiceSupplierSnapshot').hidden = true;
    doc.querySelectorAll('.pending-supplier-field').forEach(input => { input.disabled = true; });
    doc.querySelectorAll('script').forEach(node => node.remove());
    doc.head.innerHTML = '<meta name="viewport" content="width=device-width, initial-scale=1">' +
        ['/resources/adminlte.css', '/resources/css/select2.min.css', '/resources/css/select2-bootstrap-5-theme.css',
            '/resources/css/purchase-order-form.css'].map(url => '<link rel="stylesheet" href="' + url + '">').join('');
    for (const node of doc.querySelectorAll('*')) {
        for (const attribute of [...node.attributes]) if (attribute.name.startsWith('th:')) node.removeAttribute(attribute.name);
    }
    const scripts = ['/resources/lib/jquery/jquery-3.7.1.min.js', '/resources/lib/bootstrap-5.3.8-dist/js/bootstrap.bundle.min.js',
        '/resources/js/select2.min.js', '/resources/js/purchase-date.js', '/resources/js/purchase-order-form.js',
        '/resources/js/purchase-supplier.js', '/resources/js/purchase-invoice-import.js'];
    doc.body.insertAdjacentHTML('beforeend', scripts.map(url => '<script src="' + url + '"></script>').join(''));
    const html = dom.serialize(); dom.window.close(); fragment.window.close(); return html;
}

async function openFixture(browser, viewport) {
    const page = await browser.newPage({viewport});
    const errors = []; const requests = []; let created = false; let generated = 0;
    page.on('dialog', dialog => dialog.accept());
    page.on('pageerror', error => errors.push(error.message));
    const invoice = {supplierName: 'GWD L.L.C.', supplierNames: ['GWD L.L.C.', 'GWD Trading'], supplierTrnNumber: '123', invoiceId: 'INV-TEST', purchaseDate: '2026-12-20', total: 262.5, warnings: [], currency: 'AED',
        lines: [
            {name: 'EMERGENCY STICKER (12X18)', partNumber: 'CLT29', supplierProductCode: 'SUP-01', quantity: 2, unitPrice: 120, taxPercent: 5, purchaseUnit: 'CTN', piecesPerUnit: 12},
            {name: 'Unlisted Pad', category: 'Brake Pads', brand: 'ACME', quantity: 1, unitPrice: 10, taxPercent: 5, purchaseUnit: 'PC', piecesPerUnit: 1}
        ]};
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.pathname.startsWith('/resources/')) {
            const file = path.join(root, 'src/main/resources/static', url.pathname);
            return fs.existsSync(file) ? route.fulfill({path: file}) : route.fulfill({status: 404, body: ''});
        }
        if (url.pathname === '/purchase-orders/create') return route.fulfill({contentType: 'text/html', body: fixtureHtml()});
        let body = {}; try { body = route.request().postDataJSON() || {}; } catch (_) { }
        requests.push({url: url.pathname, body});
        let result;
        if (url.pathname.endsWith('/demo')) result = invoice;
        else if (url.pathname.endsWith('/duplicate')) result = {duplicate: false};
        else if (url.pathname.endsWith('/supplier-match')) result = body.trn === '123'
            ? {status: 'MATCHED', message: 'Matched by TRN', candidates: [{id: 7, name: 'GWD LLC', score: 100, reason: 'TRN', previousPurchases: 10}]}
            : {status: 'NEW_SUPPLIER', message: 'No supplier matched.', candidates: []};
        else if (url.pathname.endsWith('/match')) result = body.lines.map(line => line.supplierId === 7 && (line.name.startsWith('EMERGENCY') || created)
            ? {status: 'MATCHED', candidates: [{id: line.name.startsWith('EMERGENCY') ? 101 : 202, text: line.name.startsWith('EMERGENCY') ? 'EMERGENCY STICKER | Category: Safety' : 'Catalog Pad | Category: Brake Pads', reason: 'Remembered supplier item'}]}
            : {status: 'NOT_FOUND', candidates: []});
        else if (url.pathname.endsWith('/supplier-product-code')) result = {supplierProductCode: url.searchParams.get('productId') === '101' ? 'SAVED-CODE' : null, priceValue: 10};
        else if (url.pathname.endsWith('/references')) result = {categories: [{id: 1, name: 'Safety'}], brands: [{id: 1, name: 'Generic'}], positions: []};
        else if (url.pathname.endsWith('/part-number')) result = {partNumber: 'PN' + String(++generated).padStart(8, '0')};
        else if (url.pathname.endsWith('/categories')) result = {id: 3, name: body.name.toUpperCase()};
        else if (url.pathname.endsWith('/quick-create')) result = {id: 4, name: body.name.toUpperCase()};
        else if (url.pathname.endsWith('/products')) { created = true; result = {id: 202, text: 'Catalog Pad | Category: Brake Pads | Brand: ACME'}; }
        else if (url.pathname.endsWith('/product-search')) result = [];
        else return route.fulfill({status: 404, contentType: 'application/json', body: '{"error":"Unexpected test request"}'});
        return route.fulfill({contentType: 'application/json', body: JSON.stringify(result)});
    });
    await page.goto('http://pos.test/purchase-orders/create');
    await page.waitForFunction(() => window.jQuery && $('#supplierId').hasClass('select2-hidden-accessible'));
    await page.evaluate(() => $('#invoiceDemo').trigger('click'));
    await page.waitForFunction(() => document.querySelectorAll('#purchaseLines tr').length === 2 && !$('#supplierId').prop('disabled'));
    await page.waitForFunction(() => !document.getElementById('purchaseInvoiceTools').classList.contains('collapsing'));
    return {page, requests, errors, invoice};
}

test('invoice workflow: match, create, remember source fields, filter and stage supplier', {skip: !JSDOM || !chromium, timeout: 60000}, async () => {
    const executablePath = process.env.POS_TEST_BROWSER || path.join(process.env['PROGRAMFILES(X86)'] || 'C:/Program Files (x86)', 'Microsoft/Edge/Application/msedge.exe');
    const browser = await chromium.launch({executablePath, headless: true});
    const screenshots = process.env.POS_WORKFLOW_SCREENSHOTS || path.join(os.tmpdir(), 'pos-invoice-workflow-test');
    fs.mkdirSync(screenshots, {recursive: true});
    try {
        for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
            const {page, requests, errors, invoice} = await openFixture(browser, viewport);
            assert.equal(await page.locator('#supplierId').inputValue(), '7');
            assert.equal(await page.locator('#invoiceMatchedCount').textContent(), '1');
            assert.equal(await page.locator('#invoiceUnresolvedCount').textContent(), '1');
            assert.equal(await page.locator('#grandTotal').textContent(), '262.50');
            await page.screenshot({path: path.join(screenshots, 'purchase-' + viewport.width + '.png'), fullPage: true});
            const newRow = page.locator('#purchaseLines tr').filter({hasText: 'Unlisted Pad'});
            await newRow.locator('.invoice-new-product').click();
            await page.waitForFunction(() => /^PN/.test($('#invoiceProductPart').val()));
            assert.equal(await page.locator('#invoiceProductCategory').inputValue(), '');
            assert.equal(await page.locator('#invoiceProductBrand').inputValue(), '');
            assert.equal(await page.locator('#invoiceNewProductSource').textContent(), 'Unlisted Pad');
            await page.locator('#invoiceSuggestCategory').click();
            await page.waitForFunction(() => $('#invoiceProductCategory').val() === '3');
            await page.locator('#invoiceSuggestBrand').click();
            await page.waitForFunction(() => $('#invoiceProductBrand').val() === '4');
            await page.locator('#invoiceProductName').fill('Catalog Pad');
            await page.locator('#invoiceProductPart').fill('MY-123');
            await page.locator('#invoiceProductExtras summary').click();
            await page.locator('#invoiceProductAlternatives').fill('ALT-1\nALT-2');
            await page.screenshot({path: path.join(screenshots, 'new-product-' + viewport.width + '.png'), fullPage: true});
            await page.locator('#invoiceSaveProduct').click();
            await page.waitForFunction(() => !$('#invoiceNewProductModal').hasClass('show') && $('#invoiceMatchedCount').text() === '2');
            const productRequest = requests.find(request => request.url.endsWith('/products'));
            assert.equal(productRequest.body.alternativePartNumber, 'ALT-1, ALT-2');
            assert.equal(productRequest.body.partNumber, 'MY-123');
            assert.equal(await newRow.locator('.line-invoice-item-name').inputValue(), 'Unlisted Pad');
            const sticker = page.locator('#purchaseLines tr').filter({hasText: 'EMERGENCY'});
            assert.equal(await sticker.locator('.line-invoice-supplier-code').inputValue(), 'SUP-01');
            assert.equal(await sticker.locator('.line-invoice-part-number').inputValue(), 'CLT29');
            assert.deepEqual(requests.find(request => request.url.endsWith('/supplier-match')).body.names, ['GWD L.L.C.', 'GWD Trading']);
            assert.equal(await page.locator('[name="invoiceSupplierNames[1]"]').inputValue(), 'GWD Trading');
            assert.equal(requests.filter(request => request.url.endsWith('/match')).some(request => request.body.lines.some(line => line.partNumber === 'CLT29')), true);
            assert.equal(await sticker.locator('.supplier-code').inputValue(), 'SAVED-CODE');
            await page.locator('#invoiceOnlyUnresolved').check();
            assert.equal(await page.locator('#purchaseLines tr:not(.invoice-filtered)').count(), 0);
            await page.locator('#invoiceOnlyUnresolved').uncheck();
            await page.locator('#supplierId').selectOption('8');
            await page.waitForFunction(() => $('#invoiceUnresolvedCount').text() === '1' && !$('#supplierId').prop('disabled'));
            assert.deepEqual(await page.locator('.line-product-id').evaluateAll(inputs => inputs.map(input => input.value)), ['', '202']);
            await page.evaluate(() => bootstrap.Modal.getOrCreateInstance(document.getElementById('supplierQuickModal')).show());
            await page.locator('#quickSupplierName').fill('New Supplies');
            await page.locator('#quickSupplierTrn').fill('999');
            await page.locator('#saveQuickSupplierButton').click();
            await page.waitForFunction(() => $('#supplierId').val() === '0' && !$('#supplierQuickModal').hasClass('show'));
            assert.equal(await page.locator('[name="newSupplier.name"]').inputValue(), 'New Supplies');
            assert.equal(await page.locator('[name="newSupplier.name"]').isDisabled(), false);
            assert.equal(requests.some(request => request.url === '/api/v1/suppliers'), false);
            invoice.supplierName = 'New Supplies'; invoice.supplierTrnNumber = '999';
            await page.evaluate(() => $('#invoiceDemo').trigger('click'));
            await page.waitForFunction(() => $('#supplierId').val() === '0' && !$('#supplierId').prop('disabled') && $('#invoiceUnresolvedCount').text() === '2');
            assert.equal(await page.locator('[name="newSupplier.name"]').isDisabled(), false);
            assert.deepEqual(errors, []);
            assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), true);
            await page.close();
        }
    } finally { await browser.close(); }
});

test('purchase defaults, visible validation and wheel-safe numeric inputs', {skip: !JSDOM || !chromium, timeout: 60000}, async () => {
    const executablePath = process.env.POS_TEST_BROWSER || path.join(process.env['PROGRAMFILES(X86)'] || 'C:/Program Files (x86)', 'Microsoft/Edge/Application/msedge.exe');
    const browser = await chromium.launch({executablePath, headless: true});
    try {
        for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
            const {page, errors} = await openFixture(browser, viewport);
            await page.evaluate(() => {
                $('#purchaseLines').empty();
                const batch = {lines: [
                    {name: 'Default PC and VAT', quantity: 2, unitPrice: 10, purchaseUnit: null, piecesPerUnit: 1, taxPercent: null},
                    {name: 'Explicit zero VAT set', quantity: 1, unitPrice: 10, purchaseUnit: 'SET', piecesPerUnit: 2, taxPercent: 0},
                    {name: 'Unknown pack', quantity: 1, unitPrice: 10, purchaseUnit: 'UNKNOWN', piecesPerUnit: null, taxPercent: 5}
                ]};
                $(document).trigger('purchase:load-extracted', [batch]);
                $('#purchaseLines .line-product-id').val('101');
            });
            const first = page.locator('#purchaseLines tr').nth(0);
            assert.equal(await first.locator('.line-purchase-unit').inputValue(), 'PC');
            assert.equal(await first.locator('.line-pieces-per-unit').inputValue(), '1');
            assert.equal(await first.locator('.line-tax-percent').inputValue(), '5.00');
            assert.equal(await page.locator('#purchaseLines tr').nth(1).locator('.line-tax-percent').inputValue(), '0');
            assert.equal(await page.locator('#purchaseLines tr').nth(1).locator('.line-purchase-unit').inputValue(), 'SET');
            assert.equal(await page.locator('#purchaseLines tr').nth(2).locator('.line-purchase-unit').inputValue(), '');
            assert.equal(await page.locator('#purchaseLines tr').nth(2).locator('.line-pieces-per-unit').inputValue(), '');
            const quantity = first.locator('.line-quantity');
            await quantity.focus();
            await quantity.hover();
            await page.mouse.wheel(0, 300);
            assert.equal(await quantity.inputValue(), '2');
            await quantity.fill('0');
            await page.evaluate(() => document.getElementById('purchaseForm').requestSubmit());
            assert.equal(await page.locator('#purchaseErrorNotice').isVisible(), true);
            assert.equal(await quantity.evaluate(input => input.classList.contains('is-invalid')), true);
            await page.locator('#purchaseErrorDismiss').click();
            assert.equal(await page.locator('#purchaseErrorNotice').isVisible(), false);
            await page.evaluate(() => document.getElementById('purchaseForm').requestSubmit());
            assert.equal(await page.locator('#purchaseErrorNotice').isVisible(), true);
            await quantity.fill('');
            await page.evaluate(() => $('#purchaseForm').trigger('submit'));
            assert.match(await page.locator('#purchaseErrorText').textContent(), /whole quantity/i);
            assert.match(await first.locator('.purchase-line-error').textContent(), /whole quantity/i);
            assert.equal(await quantity.evaluate(input => input === document.activeElement), true);
            await quantity.fill('2');
            assert.equal(await page.locator('#purchaseErrorNotice').isVisible(), false);
            assert.deepEqual(errors, []);
            assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), true);
            await page.close();
        }
    } finally { await browser.close(); }
});
