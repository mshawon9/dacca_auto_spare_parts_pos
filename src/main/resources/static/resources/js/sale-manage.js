$(function () {
    const id = $('#saleManageData').data('sale-id');
    const returning = $('#saleManageData').data('returning') === true;
    const root = '/sales/' + id;
    let sale, lines = [], selectedProduct, saving = false, payload;
    const confirmModal = bootstrap.Modal.getOrCreateInstance(document.getElementById('manageConfirm'));
    const money = value => Number(value || 0).toFixed(2);
    const round = value => Math.round((value + Number.EPSILON) * 100) / 100;
    function amounts(qty, price) {
        const gross = round(qty * price), rate = Number(sale.vatPercent) / 100;
        if ((returning ? sale.vatMode : $('#editVatMode').val()) === 'INCLUSIVE') {
            const net = round(gross / (1 + rate)); return {total: gross, vat: round(gross - net)};
        }
        const vat = round(gross * rate); return {total: round(gross + vat), vat};
    }
    function message(text, error) {
        $('#manageMessage').text(text).removeClass('d-none alert-danger alert-success').addClass(error ? 'alert-danger' : 'alert-success');
        document.getElementById('manageMessage').scrollIntoView({behavior: 'smooth', block: 'center'});
        $('#manageMessage').trigger('focus');
    }
    function calculate() {
        let total = 0, vat = 0;
        $('#manageLines tr').each(function (index) {
            const line = lines[index], row = $(this);
            let value;
            if (returning) {
                const quantity = Number(row.find('.return-quantity').val()) || 0;
                const before = amounts(Number(line.returnedQuantity), Number(line.unitPrice));
                const after = amounts(Number(line.returnedQuantity) + quantity, Number(line.unitPrice));
                value = {total: round(after.total - before.total), vat: round(after.vat - before.vat)};
            } else {
                line.unitPrice = row.find('.edit-price').val(); line.quantity = row.find('.edit-quantity').val();
                value = amounts(Number(line.quantity), Number(line.unitPrice));
                row.find('.row-vat').text(money(value.vat));
            }
            row.find('.row-total').text(money(value.total)); total += value.total; vat += value.vat;
        });
        $('#manageTotal').text((returning ? 'Refund: ' : 'Total: ') + money(total));
        $('#manageVat').text('VAT: ' + money(vat));
        $('#paidSummary').text(returning ? 'Previously returned: ' + money(sale.returnedTotal)
            : 'Already collected: ' + money(sale.paidAmount) + ' | Updated due: ' + money(total - Number(sale.paidAmount)));
        return {total: round(total), vat: round(vat)};
    }
    function render() {
        $('#manageLines').empty();
        lines.forEach((line, index) => {
            const row = $('<tr></tr>');
            $('<td class="manage-product fw-semibold"></td>').text(line.name).append($('<div class="small text-muted fw-normal"></div>').text(line.saleUnit + (line.saleUnit === 'PC' ? '' : ' / ' + line.piecesPerUnit + ' PC'))).appendTo(row);
            if (returning) {
                const available = Number(line.quantity) - Number(line.returnedQuantity);
                $('<td data-label="Available"></td>').text(available + ' ' + line.saleUnit).appendTo(row);
                $('<td data-label="Unit Price"></td>').text(money(line.unitPrice)).appendTo(row);
                $('<td data-label="Return Qty"></td>').append($('<input type="number" class="form-control return-quantity" aria-label="Return quantity" min="0" step="1" value="0">').attr('max', available).prop('disabled', available <= 0)).appendTo(row);
            } else {
                $('<td data-label="Quantity"></td>').append($('<input type="number" class="form-control edit-quantity" aria-label="Quantity" min="1" step="1" required>').val(line.quantity).prop('readonly', !!line.id)).appendTo(row);
                $('<td data-label="Unit Price"></td>').append($('<input type="number" class="form-control edit-price" aria-label="Unit price" min="0.01" step="0.01" required>').val(line.unitPrice)).appendTo(row);
                $('<td data-label="VAT" class="row-vat"></td>').appendTo(row);
            }
            $('<td data-label="' + (returning ? 'Refund' : 'Total') + '" class="row-total text-end fw-semibold"></td>').appendTo(row);
            if (!returning) {
                const action = $('<td></td>').appendTo(row);
                if (!line.id) $('<button type="button" class="btn btn-sm btn-outline-danger">Remove</button>').on('click', () => { lines.splice(index, 1); render(); }).appendTo(action);
                else action.text('Existing').addClass('small text-muted');
            }
            $('#manageLines').append(row);
        });
        calculate();
    }
    function history() {
        $('#returnHistoryRows').empty(); $('#returnHistory').toggleClass('d-none', !sale.returns.length);
        sale.returns.forEach(item => $('<div class="list-group-item"></div>').append($('<strong></strong>').text('Return #' + item.id + ' | ' + item.date + ' | ' + money(item.refund) + ' | ' + item.method))
            .append($('<div class="small text-muted"></div>').text(item.reason)).appendTo('#returnHistoryRows'));
    }
    function load() {
        $('#manageFields').prop('disabled', true);
        $('#editCustomer, #editProduct').prop('disabled', true);
        return $.get(root + '/manage-data').done(function (data) {
            sale = data; lines = data.lines.map(line => ({...line}));
            $('#invoiceHeading').text(sale.invoiceNo + ' | ' + sale.customerName);
            $('#fixedWarehouse').text(sale.storeName);
            if (returning) {
                const today = new Date(), local = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
                $('#returnDate').val(local).attr({min: sale.saleDate, max: local});
                $('#returnReason').val('');
            } else {
                $('#editDate').val(sale.saleDate); $('#editReference').val(sale.reference); $('#editVatMode').val(sale.vatMode);
                $('#editCustomer').empty().append(new Option('', ''));
                if (sale.customerId) $('#editCustomer').append(new Option(sale.customerName, sale.customerId, true, true)).trigger('change.select2');
                $('#editCustomer').prop('disabled', Number(sale.paidAmount) > 0);
                $('#customerEditHelp').text(Number(sale.paidAmount) > 0 ? 'Customer is fixed because a collection has already been recorded.' : 'Customer may be changed before collecting money.');
            }
            $('#editProduct').prop('disabled', false);
            $('#manageFields').prop('disabled', false); render(); history();
            if (returning) {
                const complete = lines.every(line => Number(line.returnedQuantity) >= Number(line.quantity));
                $('#saveSaleManage').prop('disabled', complete).text(complete ? 'All Items Returned' : 'Review Return');
            }
        }).fail(xhr => message(errorText(xhr, 'Could not load invoice.'), true));
    }
    function errorText(xhr, fallback) { const data = xhr.responseJSON || {}; return Object.values(data.fieldErrors || {}).join(' ') || data.error || data.message || fallback; }
    if (!returning) {
        $('#editCustomer').select2({theme: 'bootstrap-5', width: '100%', placeholder: 'Search customer', minimumInputLength: 2,
            ajax: {url: '/sales/customer-search', dataType: 'json', delay: 250, data: params => ({keyword: params.term}), processResults: items => ({results: items})}});
        $('#editProduct').select2({theme: 'bootstrap-5', width: '100%', placeholder: 'Search product, part number or category', minimumInputLength: 2,
            ajax: {url: '/sales/product-search', dataType: 'json', delay: 250, data: params => ({keyword: params.term, storeId: sale.storeId, customerId: $('#editCustomer').val()}),
                processResults: items => ({results: items.map(item => ({...item, text: item.text}))})}})
            .on('select2:select', function (event) { selectedProduct = event.params.data; $('#newPrice').val(selectedProduct.customerPrice || selectedProduct.sellingPrice || ''); $('#newQuantity').trigger('focus').select(); });
        $('#addEditProduct').on('click', function () {
            const qty = Number($('#newQuantity').val()), price = Number($('#newPrice').val());
            if (!selectedProduct || !Number.isSafeInteger(qty) || qty <= 0 || !Number.isFinite(price) || price <= 0 || Math.abs(price * 100 - Math.round(price * 100)) > .000001) { message('Choose a product, a whole quantity and a positive price with at most two decimals.', true); return; }
            calculate(); lines.push({id: null, productId: selectedProduct.id, name: selectedProduct.text, quantity: qty, unitPrice: price, saleUnit: 'PC', piecesPerUnit: 1, returnedQuantity: 0}); render();
            selectedProduct = null; $('#editProduct').val(null).trigger('change'); $('#newQuantity').val('1'); $('#newPrice').val('');
        });
        $('#newQuantity').on('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); $('#newPrice').trigger('focus').select(); } });
        $('#newPrice').on('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); $('#addEditProduct').trigger('click'); } });
        $('#editVatMode').on('change', calculate);
    }
    $('#manageLines').on('input', 'input', calculate);
    document.addEventListener('wheel', event => { if (event.target.matches('#saleManageForm input[type="number"]') && event.target === document.activeElement) event.target.blur(); }, {capture: true, passive: true});
    $('#saleManageForm').on('submit', function (event) {
        event.preventDefault(); if (saving || !sale) return;
        const totals = calculate();
        if (returning) {
            const chosen = [];
            $('#manageLines tr').each(function (index) { const quantity = Number($(this).find('.return-quantity').val()); if (quantity > 0) chosen.push({lineId: lines[index].id, quantity}); });
            if (!chosen.length) { message('Enter a quantity for at least one item to return.', true); return; }
            payload = {version: sale.version, returnDate: $('#returnDate').val(), reason: $('#returnReason').val().trim(), refundMethod: $('#refundMethod').val(), lines: chosen};
        } else {
            if (totals.total < Number(sale.paidAmount)) { message('Updated total cannot be less than money already collected.', true); return; }
            payload = {version: sale.version, customerId: Number($('#editCustomer').val()), saleDate: $('#editDate').val(), reference: $('#editReference').val().trim(), vatMode: $('#editVatMode').val(),
                lines: lines.map(line => ({id: line.id, productId: line.productId, quantity: Number(line.quantity), unitPrice: Number(line.unitPrice), saleUnit: line.saleUnit, piecesPerUnit: line.piecesPerUnit}))};
        }
        $('#manageConfirmTitle').text(returning ? 'Confirm Return & Refund' : 'Confirm Credit Invoice Changes');
        $('#manageConfirmText').text(sale.invoiceNo + ' | ' + (returning ? 'Record a refund of ' : 'Updated invoice total: ') + money(totals.total) + ' (VAT ' + money(totals.vat) + '). ' + (returning ? 'Stock will be restored. The original invoice remains unchanged.' : 'Existing collections remain unchanged.'));
        confirmModal.show();
    });
    document.getElementById('saleManageForm').addEventListener('invalid', function (event) {
        event.preventDefault();
        if (this.querySelector(':invalid') !== event.target) return;
        message(event.target.validationMessage, true);
        if ($(event.target).hasClass('select2-hidden-accessible')) $(event.target).select2('open');
        else { event.target.scrollIntoView({behavior: 'smooth', block: 'center'}); event.target.focus({preventScroll: true}); }
    }, true);
    $('#confirmSaleManage').on('click', function () {
        if (saving) return; saving = true; $(this).prop('disabled', true).text('Saving...');
        const csrf = $('meta[name="_csrf"]').attr('content'), header = $('meta[name="_csrf_header"]').attr('content');
        $.ajax({url: root + (returning ? '/returns' : '/credit'), method: returning ? 'POST' : 'PUT', contentType: 'application/json',
            headers: csrf && header ? {[header]: csrf} : {}, data: JSON.stringify(payload)})
            .done(function (result) { confirmModal.hide(); message(result.message, false); load(); })
            .fail(function (xhr) { confirmModal.hide(); message(errorText(xhr, 'Could not save. Your changes have been kept; correct the issue and try again.'), true); })
            .always(function () { saving = false; $('#confirmSaleManage').prop('disabled', false).text('Confirm & Save'); });
    });
    load();
});
