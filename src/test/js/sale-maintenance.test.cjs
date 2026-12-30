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
} catch (_) { }
const root = path.resolve(__dirname, '../../..');
function fixture(returning) {
    const dom = new JSDOM(fs.readFileSync(path.join(root, 'src/main/resources/templates/sale/manage.html'), 'utf8'));
    const doc = dom.window.document;
    doc.querySelectorAll('[th\\:replace]').forEach(node => node.remove());
    if (!doc.head) doc.documentElement.prepend(doc.createElement('head'));
    doc.querySelectorAll(returning ? '[th\\:unless="${returning}"]' : '[th\\:if="${returning}"]').forEach(node => node.remove());
    doc.querySelector('#saleManageData').setAttribute('data-sale-id', '10');
    doc.querySelector('#saleManageData').setAttribute('data-returning', String(returning));
    doc.querySelector('#saveSaleManage').textContent = returning ? 'Review Return' : 'Review Changes';
    doc.querySelectorAll('script').forEach(node => node.remove());
    doc.querySelectorAll('*').forEach(node => [...node.attributes].filter(attr => attr.name.startsWith('th:')).forEach(attr => node.removeAttribute(attr.name)));
    doc.head.insertAdjacentHTML('beforeend', '<meta name="viewport" content="width=device-width, initial-scale=1">' +
        ['/resources/adminlte.css', '/resources/css/select2.min.css', '/resources/css/select2-bootstrap-5-theme.css'].map(url => '<link rel="stylesheet" href="' + url + '">').join(''));
    const scripts = ['/resources/lib/jquery/jquery-3.7.1.min.js', '/resources/lib/bootstrap-5.3.8-dist/js/bootstrap.bundle.min.js', '/resources/js/select2.min.js', '/resources/js/sale-manage.js'];
    doc.body.insertAdjacentHTML('beforeend', scripts.map(url => '<script src="' + url + '"></script>').join(''));
    const html = dom.serialize(); dom.window.close(); return html;
}
test('credit invoice edit and cash return review work on desktop and mobile', {skip: !JSDOM || !chromium, timeout: 90000}, async () => {
    const browser = await chromium.launch({headless: true, executablePath: process.env.POS_TEST_BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe'});
    try {
        for (const returning of [false, true]) for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
            const page = await browser.newPage({viewport});
            const errors = [], writes = [];
            page.on('pageerror', error => errors.push(error.message));
            const sale = {id: 10, version: 3, invoiceNo: 'SALE-1000', customerId: 1, customerName: 'Credit Buyer', storeName: 'MAIN', storeId: 2,
                saleDate: '2026-01-01', reference: 'LPO-1', saleType: returning ? 'REGULAR' : 'CREDIT_INSTALLMENT', vatMode: 'INCLUSIVE', vatPercent: 5,
                total: 20, paidAmount: returning ? 20 : 5, balanceDue: returning ? 0 : 15, returnedTotal: 0, returns: [],
                lines: [{id: 11, productId: 5, name: 'BRAKE PAD | BP-1 | ACME', quantity: 2, unitPrice: 10, saleUnit: returning ? 'SET' : 'PC', piecesPerUnit: returning ? 6 : 1, returnedQuantity: 0}]};
            await page.route('**/*', async route => {
                const url = new URL(route.request().url());
                if (url.pathname.startsWith('/resources/')) {
                    const file = path.join(root, 'src/main/resources/static', url.pathname);
                    return fs.existsSync(file) ? route.fulfill({path: file}) : route.fulfill({status: 404, body: ''});
                }
                if (url.pathname === '/sales/10/manage') return route.fulfill({contentType: 'text/html', body: fixture(returning)});
                let body = {}; try { body = route.request().postDataJSON() || {}; } catch (_) { }
                let result;
                if (url.pathname.endsWith('/manage-data')) result = sale;
                else if (url.pathname.endsWith('/credit')) {
                    assert.equal(route.request().method(), 'PUT'); writes.push(body);
                    sale.version++; sale.reference = body.reference; sale.saleDate = body.saleDate; sale.total = 30; sale.balanceDue = 25;
                    sale.lines = body.lines.map((line, index) => ({...line, id: line.id || 12, name: index ? 'NEW FILTER' : sale.lines[0].name, returnedQuantity: 0}));
                    result = {message: 'Credit invoice updated successfully.'};
                } else if (url.pathname.endsWith('/returns')) {
                    assert.equal(route.request().method(), 'POST'); writes.push(body); sale.version++; sale.returnedTotal += body.lines[0].quantity * 10;
                    sale.lines[0].returnedQuantity += body.lines[0].quantity;
                    sale.returns.unshift({id: writes.length, date: body.returnDate, refund: body.lines[0].quantity * 10, method: body.refundMethod, reason: body.reason});
                    result = {message: 'Return and refund recorded. Stock restored.', returnId: 1};
                } else if (url.pathname.endsWith('/product-search')) result = [{id: 6, text: 'FILTER | F-1 | ACME', sellingPrice: 5}];
                else result = [];
                return route.fulfill({contentType: 'application/json', body: JSON.stringify(result)});
            });
            await page.goto('http://pos.test/sales/10/manage');
            await page.waitForFunction(() => document.getElementById('manageFields').disabled === false);
            assert.equal(await page.locator('#fixedWarehouse').textContent(), 'MAIN');
            if (returning) {
                await page.locator('#returnReason').fill('Wrong item');
                await page.locator('.return-quantity').fill('1');
                assert.match(await page.locator('#manageTotal').textContent(), /10.00/);
            } else {
                assert.equal(await page.locator('#editCustomer').isDisabled(), true);
                assert.equal(await page.locator('.edit-quantity').evaluate(input => input.readOnly), true);
                await page.locator('#editReference').fill('NEW-LPO'); await page.locator('#editDate').fill('2026-01-02');
                await page.locator('.edit-price').fill('12.50');
                await page.evaluate(() => $('#editProduct').select2('open'));
                await page.locator('.select2-container--open .select2-search__field').fill('FILTER');
                await page.locator('.select2-results__option').filter({hasText: 'FILTER | F-1 | ACME'}).click();
                await page.locator('#newPrice').fill('5.00');
                await page.locator('#addEditProduct').click();
                assert.equal(await page.locator('#manageLines tr').count(), 2);
                assert.match(await page.locator('#manageTotal').textContent(), /30.00/);
            }
            await page.locator('#saveSaleManage').click();
            await page.waitForFunction(() => $('#manageConfirm').hasClass('show'));
            assert.match(await page.locator('#manageConfirmText').textContent(), returning ? /refund of 10.00/ : /total: 30.00/);
            await page.locator('#confirmSaleManage').click();
            await page.waitForFunction(() => $('#manageMessage').hasClass('alert-success') && !$('#manageConfirm').hasClass('show'));
            assert.equal(writes.length, 1);
            assert.equal(writes[0].version, 3);
            if (returning) {
                assert.equal(writes[0].lines[0].quantity, 1); assert.equal(writes[0].refundMethod, 'CASH');
                await page.waitForFunction(() => $('.return-quantity').attr('max') === '1');
                assert.equal(await page.locator('#returnHistory').isVisible(), true);
                await page.locator('#returnReason').fill('Final return'); await page.locator('.return-quantity').fill('1');
                await page.locator('#saveSaleManage').click(); await page.locator('#confirmSaleManage').click();
                await page.waitForFunction(() => $('#saveSaleManage').text() === 'All Items Returned');
                assert.equal(await page.locator('#saveSaleManage').isDisabled(), true);
                assert.equal(writes[1].version, 4); assert.equal(await page.locator('#returnHistoryRows .list-group-item').count(), 2);
            } else {
                assert.equal(writes[0].reference, 'NEW-LPO'); assert.equal(writes[0].saleDate, '2026-01-02');
                assert.equal(writes[0].lines[0].unitPrice, 12.5); assert.equal(writes[0].lines[0].quantity, 2);
                assert.equal(writes[0].lines[1].productId, 6);
            }
            await page.waitForFunction(() => !document.body.classList.contains('modal-open') && !document.querySelector('.modal-backdrop'));
            assert.deepEqual(errors, []);
            assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), true);
            const dir = path.join(os.tmpdir(), 'pos-invoice-workflow-test'); fs.mkdirSync(dir, {recursive: true});
            await page.screenshot({path: path.join(dir, 'sale-' + (returning ? 'return-' : 'edit-') + viewport.width + '.png'), fullPage: true});
            await page.close();
        }
    } catch (error) { console.error(error); throw error; }
    finally { await browser.close(); }
});

test('customer VAT preference applies without creating an empty draft and ignores stale replies', {skip: !chromium, timeout: 30000}, async () => {
    const browser = await chromium.launch({headless: true, executablePath: process.env.POS_TEST_BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe'});
    try {
        const page = await browser.newPage(); const errors = [], writes = [];
        page.on('pageerror', error => errors.push(error.message));
        await page.route('**/*', async route => {
            const url = new URL(route.request().url());
            if (url.pathname.startsWith('/resources/')) return route.fulfill({path: path.join(root, 'src/main/resources/static', url.pathname)});
            if (url.pathname === '/test-sale') return route.fulfill({contentType: 'text/html', body: `<!DOCTYPE html><html><head></head><body>
                <div id="saleFormPageData"></div><div id="saleReviewModal" class="modal"><div class="modal-dialog"><div class="modal-content"></div></div></div>
                <select id="customerId"><option value=""></option><option value="1">Exclusive buyer</option><option value="2">Inclusive buyer</option></select>
                <select id="storeId"><option value="1">MAIN</option></select><select id="productSelect"><option value=""></option></select>
                <select id="saleType"><option>REGULAR</option><option>CREDIT_INSTALLMENT</option><option>MONTHLY_STATEMENT</option></select>
                <select id="vatMode"><option>INCLUSIVE</option><option>EXCLUSIVE</option></select><select id="paymentMethod"><option>CASH</option><option>CREDIT</option></select>
                <input id="paidAmount" value="0"><button id="addSelectedProductButton"></button><button id="reviewSaleButton"></button>
                <div id="saleToastContainer"></div><table><tbody id="saleLines"></tbody></table>
                <script src="/resources/lib/jquery/jquery-3.7.1.min.js"></script><script src="/resources/lib/bootstrap-5.3.8-dist/js/bootstrap.bundle.min.js"></script>
                <script src="/resources/js/select2.min.js"></script><script src="/resources/js/sale-form.js"></script></body></html>`});
            if (route.request().method() !== 'GET') writes.push(url.pathname);
            if (url.pathname === '/sales/customer-preference') {
                const exclusive = url.searchParams.get('customerId') === '1';
                if (exclusive) await new Promise(resolve => setTimeout(resolve, 200));
                return route.fulfill({contentType: 'application/json', body: JSON.stringify({alwaysCredit: exclusive, vatMode: exclusive ? 'EXCLUSIVE' : 'INCLUSIVE'})});
            }
            return route.fulfill({contentType: 'application/json', body: '[]'});
        });
        await page.goto('http://pos.test/test-sale');
        await page.waitForFunction(() => $('#customerId').hasClass('select2-hidden-accessible'));
        await page.selectOption('#customerId', '1');
        await page.waitForFunction(() => $('#vatMode').val() === 'EXCLUSIVE' && !$('#addSelectedProductButton').prop('disabled'));
        assert.equal(await page.locator('#saleType').inputValue(), 'CREDIT_INSTALLMENT');
        await page.selectOption('#vatMode', 'INCLUSIVE'); assert.equal(await page.locator('#vatMode').inputValue(), 'INCLUSIVE');
        await page.selectOption('#saleType', 'MONTHLY_STATEMENT');
        await page.selectOption('#customerId', '2'); await page.selectOption('#customerId', '1');
        await page.waitForFunction(() => $('#vatMode').val() === 'EXCLUSIVE' && !$('#addSelectedProductButton').prop('disabled'));
        assert.equal(await page.locator('#saleType').inputValue(), 'MONTHLY_STATEMENT');
        await page.selectOption('#customerId', '2'); await page.selectOption('#customerId', '1'); await page.selectOption('#customerId', '2');
        await page.waitForFunction(() => $('#vatMode').val() === 'INCLUSIVE' && !$('#addSelectedProductButton').prop('disabled'));
        await page.waitForTimeout(300);
        assert.equal(await page.locator('#vatMode').inputValue(), 'INCLUSIVE'); assert.deepEqual(writes, []); assert.deepEqual(errors, []);
    } finally { await browser.close(); }
});
