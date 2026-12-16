const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.resolve(__dirname, '../../main/resources/static/resources/js/purchase-order-form.js'), 'utf8');
const start = source.indexOf('        function loadSupplierProduct(');
const end = source.indexOf("        $('#supplierId').on('change'", start);
assert.ok(start >= 0 && end > start);

function fixture(code = 'INVOICE CODE') {
    let supplierId = '7';
    let done;
    let failed;
    const field = value => ({
        value, hidden: false,
        val(next) { if (arguments.length) { this.value = next; return this; } return this.value; },
        addClass() { this.hidden = true; return this; },
        removeClass() { this.hidden = false; return this; },
        toggleClass(name, hidden) { this.hidden = hidden; return this; }
    });
    const fields = {
        '.supplier-code': field(code), '.line-product-id': field('1'),
        '.line-unit-price': field('120'), '.line-purchase-unit': field('CTN')
    };
    const row = {find: selector => fields[selector], closest: () => ({length: 1})};
    const $ = () => ({val: () => supplierId});
    $.get = () => ({done(callback) { done = callback; return this; }, fail(callback) { failed = callback; return this; }});
    const context = { $, document: {documentElement: {}}, calculateTotals() {}, money: String };
    vm.runInNewContext(source.slice(start, end), context);
    return {
        fields, row, load: changed => context.loadSupplierProduct(row, changed),
        respond: response => done(response), fail: () => failed(),
        supplier: value => { supplierId = value; }
    };
}

test('existing supplier code is retained for saving and hidden even when invoice code differs', () => {
    const f = fixture(); f.load(); f.respond({supplierProductCode: 'SAVED CODE', priceValue: 10});
    assert.equal(f.fields['.supplier-code'].value, 'SAVED CODE');
    assert.equal(f.fields['.supplier-code'].hidden, true);
    assert.equal(f.fields['.line-unit-price'].value, '120');
});

test('missing or blank saved code exposes the draft code for entry', () => {
    for (const saved of [null, '', '   ']) {
        const f = fixture('NEW CODE'); f.load(); f.respond({supplierProductCode: saved});
        assert.equal(f.fields['.supplier-code'].hidden, false);
        assert.equal(f.fields['.supplier-code'].value, 'NEW CODE');
    }
});

test('late lookup cannot overwrite a different selected product or supplier', () => {
    const f = fixture(); f.load(); f.fields['.line-product-id'].value = '2';
    f.respond({supplierProductCode: 'OLD PRODUCT CODE'});
    assert.equal(f.fields['.supplier-code'].value, 'INVOICE CODE');
    const g = fixture(); g.load(); g.supplier('8'); g.respond({supplierProductCode: 'OTHER SUPPLIER'});
    assert.equal(g.fields['.supplier-code'].value, 'INVOICE CODE');
});

test('lookup failure restores access to the code input', () => {
    const f = fixture(); f.load(); f.fail();
    assert.equal(f.fields['.supplier-code'].hidden, false);
});
