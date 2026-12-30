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
const ready = fs.existsSync(path.join(root, 'target/customer-statement-regular.html'));
function fixture(type, saved) {
    const dom = new JSDOM(fs.readFileSync(path.join(root, 'target/customer-statement-' + type + '.html'), 'utf8'));
    const doc = dom.window.document;
    doc.querySelectorAll('script, .app-sidebar, .app-header').forEach(node => node.remove());
    if (saved) doc.querySelector('.app-content .container-fluid').insertAdjacentHTML('afterbegin', '<div id="testSaved" class="alert alert-success">Payment recorded.</div>');
    const scripts = ['/resources/lib/jquery/jquery-3.7.1.min.js', '/resources/lib/bootstrap-5.3.8-dist/js/bootstrap.bundle.min.js', '/resources/js/select2.min.js', '/resources/js/customer-statement.js'];
    doc.body.insertAdjacentHTML('beforeend', scripts.map(url => '<script src="' + url + '"></script>').join(''));
    const html = dom.serialize(); dom.window.close(); return html;
}

test('legacy account tools keep Customer Accounts selected in navigation', {skip: !JSDOM}, () => {
    const script = fs.readFileSync(path.join(root, 'src/main/resources/static/resources/js/sidebar-navigation.js'), 'utf8');
    for (const route of ['/customer-statements', '/customer-ledgers', '/credit-collections']) {
        const dom = new JSDOM('<ul class="sidebar-menu"><li data-menu-group="daily"><a href="#">Daily</a><ul><li><a class="nav-link" href="/customer-statements">Customer Accounts</a></li></ul></li></ul>',
            {url: 'http://pos.test' + route, runScripts: 'outside-only'});
        try {
            dom.window.eval(script);
            dom.window.document.dispatchEvent(new dom.window.Event('DOMContentLoaded'));
            const active = dom.window.document.querySelector('a[aria-current="page"]');
            assert.equal(active.textContent, 'Customer Accounts');
            assert.equal(dom.window.document.querySelector('[data-menu-group]').classList.contains('menu-open'), true);
        } finally { dom.window.close(); }
    }
});
test('professional statement previews and total/invoice collections work on desktop and mobile', {skip: !ready || !JSDOM || !chromium, timeout: 90000}, async () => {
    const browser = await chromium.launch({headless: true, executablePath: process.env.POS_TEST_BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe'});
    try {
        for (const type of ['regular', 'monthly']) for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
            const page = await browser.newPage({viewport}); const errors = [], posted = [];
            page.on('pageerror', error => errors.push(error.message));
            await page.route('**/*', async route => {
                const request = route.request(), url = new URL(request.url());
                if (url.pathname.startsWith('/resources/')) {
                    const file = path.join(root, 'src/main/resources/static', url.pathname);
                    return fs.existsSync(file) ? route.fulfill({path: file}) : route.fulfill({status: 404, body: ''});
                }
                if (url.pathname === '/customer-statements/collect') {
                    posted.push(Object.fromEntries(new URLSearchParams(request.postData())));
                    return route.fulfill({contentType: 'text/html', body: fixture(type, true)});
                }
                if (url.pathname === '/customer-statements') return route.fulfill({contentType: 'text/html', body: fixture(type, url.searchParams.has('saved'))});
                return route.fulfill({status: 404, body: ''});
            });
            await page.goto('http://pos.test/customer-statements?type=' + type);
            await page.waitForFunction(() => $('#statementCustomer').hasClass('select2-hidden-accessible'));
            assert.equal(await page.locator('.statement-preview').isVisible(), true);
            assert.equal(await page.locator('a[href*="export.pdf"]').isVisible(), true);
            assert.equal(await page.locator('.app-content-header h3').textContent(), 'Customer Accounts');
            assert.equal(await page.locator('.account-balance').isVisible(), true);
            assert.equal(await page.locator('.statement-totals').isVisible(), false);
            await page.locator('summary').filter({hasText: 'Period totals'}).click();
            assert.equal(await page.locator('.statement-totals').isVisible(), true);
            if (type === 'monthly') {
                const receipts = page.locator('details').filter({has: page.locator('summary', {hasText: 'Payments Received During Month'})});
                assert.equal(await receipts.locator('table').isVisible(), false);
                await receipts.locator('summary').click();
                assert.equal(await receipts.locator('table').isVisible(), true);
            }
            if (type === 'monthly') assert.match(await page.locator('.statement-preview').textContent(), /Payments Received During Month/);
            else assert.match(await page.locator('.statement-preview').textContent(), /CASH|CARD|BANK TRANSFER/);
            const dir = path.join(os.tmpdir(), 'pos-invoice-workflow-test'); fs.mkdirSync(dir, {recursive: true});
            await page.screenshot({path: path.join(dir, 'statement-' + type + '-' + viewport.width + '.png'), fullPage: true});
            await page.locator('[data-bs-target="#statementPaymentModal"]').click();
            await page.waitForFunction(() => $('#statementPaymentModal').hasClass('show'));
            if (type === 'monthly') {
                assert.equal(await page.locator('#statementPaymentMethod').inputValue(), 'CHEQUE');
                assert.equal(await page.locator('#statementChequeNumber').evaluate(input => input.required), true);
                await page.selectOption('#paymentInvoice', '2');
                assert.equal(await page.locator('#statementAmount').getAttribute('max'), '300.00');
                await page.locator('#statementChequeNumber').fill('CHQ-786');
                await page.locator('#statementChequeDate').fill('2027-01-10');
            } else {
                await page.selectOption('#statementPaymentMethod', 'BANK_TRANSFER');
                assert.equal(await page.locator('#statementChequeNumber').isDisabled(), true);
            }
            await page.locator('#statementAmount').fill('50.00'); await page.locator('#statementPaymentNote').fill('BANK-REF-1');
            const validation = await page.locator('#statementPaymentForm').evaluate(form => ({valid: form.checkValidity(), invalid: [...form.querySelectorAll(':invalid')].map(input => ({id: input.id, value: input.value, message: input.validationMessage}))}));
            assert.equal(validation.valid, true, JSON.stringify({type, viewport, validation}));
            await page.locator('#statementSavePayment').click();
            try { await page.locator('#testSaved').waitFor({timeout: 10000}); }
            catch (error) {
                const state = await page.evaluate(() => ({url: location.href, body: document.body.innerText.slice(0, 300), action: document.getElementById('statementPaymentForm')?.getAttribute('action'), invalid: [...document.querySelectorAll('#statementPaymentForm :invalid')].map(input => ({id: input.id, value: input.value, message: input.validationMessage}))}));
                throw new Error(JSON.stringify({type, viewport, posted, state, errors}) + '\n' + error.message);
            }
            assert.equal(posted.length, 1); assert.equal(posted[0].amount, '50.00'); assert.equal(posted[0].customerId, '1');
            assert.equal(posted[0].collectionToken.length, 36); assert.equal(posted[0].saleId, type === 'monthly' ? '2' : '');
            assert.equal(posted[0].paymentMethod, type === 'monthly' ? 'CHEQUE' : 'BANK_TRANSFER');
            if (type === 'monthly') assert.equal(posted[0].chequeNumber, 'CHQ-786'); else assert.equal(posted[0].chequeNumber, undefined);
            assert.equal(await page.locator('#testSaved').isVisible(), true); assert.deepEqual(errors, []);
            assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), true);
            await page.close();
        }
    } finally { await browser.close(); }
});
