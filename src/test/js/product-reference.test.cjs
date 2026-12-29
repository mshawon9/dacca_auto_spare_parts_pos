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
function fixture() {
    const dom = new JSDOM(fs.readFileSync(path.join(root, 'src/main/resources/templates/product/form.html'), 'utf8'));
    const doc = dom.window.document;
    doc.querySelectorAll('[th\\:replace], .alert[th\\:if], .invalid-feedback, #selectedSimilarProduct .js-similar-chip').forEach(node => node.remove());
    doc.querySelectorAll('script').forEach(node => node.remove());
    doc.querySelectorAll('[th\\:field]').forEach(input => { input.name = input.getAttribute('th:field').slice(2, -1); });
    doc.querySelector('#categoryId').innerHTML = '<option value="">Select category</option><option value="1">FILTERS</option><option value="3">ENGINE PARTS</option>';
    doc.querySelector('#brandId').innerHTML = '<option value="">Select brand</option><option value="2" selected>ACME</option><option value="4">OTHER BRAND</option>';
    for (const id of ['applicationIds', 'modalVehicleMakeName', 'modalVehicleModelName']) doc.querySelector('#' + id).innerHTML = '';
    doc.querySelector('#name').value = 'My unsaved product';
    doc.querySelector('#reorderLevel').value = '2';
    doc.querySelectorAll('*').forEach(node => [...node.attributes].filter(attr => attr.name.startsWith('th:')).forEach(attr => node.removeAttribute(attr.name)));
    doc.head.insertAdjacentHTML('beforeend', '<meta name="viewport" content="width=device-width, initial-scale=1">' +
        ['/resources/adminlte.css', '/resources/css/select2.min.css', '/resources/css/select2-bootstrap-5-theme.css'].map(url => '<link rel="stylesheet" href="' + url + '">').join(''));
    const scripts = ['/resources/lib/jquery/jquery-3.7.1.min.js', '/resources/lib/bootstrap-5.3.8-dist/js/bootstrap.bundle.min.js',
        '/resources/js/select2.min.js', '/resources/js/jquery.bootstrap-duallistbox.min.js', '/resources/lib/jquery-validation/jquery.validate.min.js',
        '/resources/js/product-form.js', '/resources/js/product-reference.js'];
    doc.body.insertAdjacentHTML('beforeend', scripts.map(url => '<script src="' + url + '"></script>').join(''));
    const html = dom.serialize(); dom.window.close(); return html;
}

test('independent category/brand and inline creation preserve the product draft', {skip: !JSDOM || !chromium, timeout: 60000}, async () => {
    const browser = await chromium.launch({headless: true, executablePath: process.env.POS_TEST_BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe'});
    try {
        for (const viewport of [{width: 1440, height: 1000}, {width: 390, height: 844}]) {
            const page = await browser.newPage({viewport});
            const errors = [], requests = [];
            page.on('pageerror', error => errors.push(error.message));
            await page.route('**/*', async route => {
                const url = new URL(route.request().url());
                if (url.pathname.startsWith('/resources/')) {
                    const file = path.join(root, 'src/main/resources/static', url.pathname);
                    return fs.existsSync(file) ? route.fulfill({path: file}) : route.fulfill({status: 404, body: ''});
                }
                if (url.pathname === '/products/create') return route.fulfill({contentType: 'text/html', body: fixture()});
                requests.push(url.pathname);
                let body = {}; try { body = route.request().postDataJSON() || {}; } catch (_) { }
                let result;
                if (url.pathname === '/products/barcode-suggestion') result = {barcode: 'AUTO-' + url.searchParams.get('categoryId')};
                else if (url.pathname === '/categories/quick-create') { assert.equal(body.name, 'SENSORS'); result = {id: 5, name: body.name}; }
                else if (url.pathname === '/brands/quick-create') {
                    if (body.name === 'FAIL') return route.fulfill({status: 400, contentType: 'application/json', body: '{"error":"Brand could not be created"}'});
                    assert.equal(body.name, 'BOSCH'); result = {id: 6, name: body.name};
                }
                else if (url.pathname === '/products/last-copy-source') result = {id: 10, categoryId: 1, brandId: 4, name: 'Previous product', partNumber: 'PN-1', applicationIds: []};
                else result = [];
                return route.fulfill({contentType: 'application/json', body: JSON.stringify(result)});
            });
            await page.goto('http://pos.test/products/create');
            await page.waitForFunction(() => window.jQuery && $('#brandId').hasClass('select2-hidden-accessible'));
            await page.locator('#name').fill('My unsaved product');
            assert.equal(await page.locator('#brandId').inputValue(), '2');
            await page.selectOption('#categoryId', '3');
            assert.equal(await page.locator('#brandId').inputValue(), '2');
            await page.locator('[data-product-reference="category"]').click();
            await page.locator('#productReferenceName').fill('Sensors');
            await page.locator('#productReferenceSave').click();
            await page.waitForFunction(() => $('#categoryId').val() === '5' && !$('#productReferenceModal').hasClass('show'));
            assert.equal(await page.locator('#brandId').inputValue(), '2');
            await page.locator('[data-product-reference="brand"]').click();
            await page.locator('#productReferenceName').fill('FAIL');
            await page.locator('#productReferenceSave').click();
            await page.waitForFunction(() => !$('#productReferenceError').hasClass('d-none'));
            assert.equal(await page.locator('#categoryId').inputValue(), '5');
            await page.locator('#productReferenceName').fill('Bosch');
            await page.locator('#productReferenceSave').click();
            await page.waitForFunction(() => $('#brandId').val() === '6' && !$('#productReferenceModal').hasClass('show'));
            assert.equal(await page.locator('#name').inputValue(), 'My unsaved product');
            assert.equal(await page.locator('#categoryId').inputValue(), '5');
            const before = requests.filter(url => url === '/brands/quick-create').length;
            await page.locator('[data-product-reference="brand"]').click();
            await page.locator('#productReferenceName').fill('acme');
            await page.locator('#productReferenceSave').click();
            await page.waitForFunction(() => $('#brandId').val() === '2' && !$('#productReferenceModal').hasClass('show'));
            assert.equal(requests.filter(url => url === '/brands/quick-create').length, before);
            await page.locator('#loadLastProductButton').click();
            await page.waitForFunction(() => $('#name').val() === 'Previous product');
            assert.equal(await page.locator('#categoryId').inputValue(), '1');
            assert.equal(await page.locator('#brandId').inputValue(), '4');
            await page.waitForFunction(() => !document.body.classList.contains('modal-open') && !document.querySelector('.modal-backdrop'));
            assert.equal(requests.includes('/api/v1/lookups/brands'), false);
            assert.deepEqual(errors, []);
            const dir = path.join(os.tmpdir(), 'pos-invoice-workflow-test'); fs.mkdirSync(dir, {recursive: true});
            await page.screenshot({path: path.join(dir, 'product-independent-' + viewport.width + '.png'), fullPage: true});
            await page.close();
        }
    } finally { await browser.close(); }
});
