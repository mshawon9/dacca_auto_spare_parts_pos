$(function () {
        let lineIndex = $('#purchaseLines tr').length;
        let supplierCheckBusy = false;
        const supplierModal = bootstrap.Modal.getOrCreateInstance(document.getElementById('supplierQuickModal'));
        const defaultTaxPercent = Number($('#purchaseOrderPageData').data('default-tax-percent') ?? 5);
        const dateInput = document.getElementById('purchaseDate');
        let errorTarget = null;
        function goToError() {
            if (!errorTarget || !document.contains(errorTarget)) return;
            const field = $(errorTarget);
            const row = field.closest('tr');
            row.removeClass('invoice-filtered').addClass('is-expanded invoice-editing');
            row.find('.line-options-toggle').attr('aria-expanded', 'true');
            const visible = field.hasClass('select2-hidden-accessible') ? field.next('.select2-container')[0] : errorTarget;
            (visible || errorTarget).scrollIntoView({behavior: 'smooth', block: 'center'});
            if (field.hasClass('select2-hidden-accessible')) field.select2('open');
            else errorTarget.focus({preventScroll: true});
        }
        function showPurchaseError(text, target) {
            errorTarget = target && $(target)[0];
            $('#purchaseFormError').text(text).removeClass('d-none');
            $('#purchaseErrorText').text(text);
            $('#purchaseErrorNotice').removeClass('d-none');
            $('#purchaseErrorGoTo').toggleClass('d-none', !errorTarget);
            if (errorTarget) {
                $(errorTarget).addClass('is-invalid').attr('aria-invalid', 'true');
                const row = $(errorTarget).closest('tr');
                row.find('.purchase-line-error').remove();
                if (row.length) $('<div class="purchase-line-error small" role="alert"></div>').text(text).appendTo(row.children().first());
                goToError();
            }
        }
        $(document).on('purchase:error', (_, text, target) => showPurchaseError(text, target));
        $('#purchaseErrorGoTo').on('click', goToError);
        $('#purchaseErrorDismiss').on('click', () => $('#purchaseErrorNotice').addClass('d-none'));
        const purchaseForm = document.getElementById('purchaseForm');
        purchaseForm.addEventListener('invalid', function (event) {
            event.preventDefault();
            if (purchaseForm.querySelector(':invalid') === event.target) {
                const label = event.target.getAttribute('aria-label') || $('label[for="' + event.target.id + '"]').text().trim();
                showPurchaseError((label ? label + ': ' : '') + event.target.validationMessage, event.target);
            }
            $(event.target).addClass('is-invalid').attr('aria-invalid', 'true');
        }, true);
        document.addEventListener('wheel', function (event) {
            if (event.target.matches('input[type="number"]') && document.activeElement === event.target &&
                event.target.closest('.purchase-entry-page, #invoiceNewProductModal, #supplierQuickModal')) event.target.blur();
        }, {capture: true, passive: true});
        const serverError = $('.purchase-server-error').first().text().trim();
        if (serverError) showPurchaseError(serverError);

        function syncPurchaseDate() {
            const iso = PurchaseDate.toIso(dateInput.value);
            $('#purchaseDateIso').val(iso);
            dateInput.setCustomValidity(iso ? '' : 'Enter a valid date as DD-MM-YYYY.');
            return !!iso;
        }

        $('#purchaseDate').on('input', function () {
            const digits = this.value.replace(/\D/g, '').slice(0, 8);
            if (this.value.length >= 2 && !this.value.includes('-') && digits.length === 8) {
                this.value = digits.slice(0, 2) + '-' + digits.slice(2, 4) + '-' + digits.slice(4);
            }
            syncPurchaseDate();
        }).on('change blur', syncPurchaseDate);
        $(document).on('purchase:set-date', function (_, iso) {
            $('#purchaseDate').val(PurchaseDate.fromIso(iso)).trigger('change');
        });
        syncPurchaseDate();

        $('#supplierId').select2({
            theme: 'bootstrap-5',
            width: '100%',
            allowClear: true,
            placeholder: function () {
                return $(this).data('placeholder') || 'Select';
            }
        });

        $('#productSelect').select2({
            theme: 'bootstrap-5',
            width: '100%',
            allowClear: true,
            minimumInputLength: 2,
            placeholder: $('#productSelect').data('placeholder') || 'Search product, brand, or part number',
            ajax: {
                url: '/purchase-orders/product-search',
                dataType: 'json',
                delay: 250,
                data: function (params) {
                    return { keyword: params.term || '', supplierId: $('#supplierId').val() || null };
                },
                processResults: function (items) {
                    return {
                        results: $.map(items || [], function (item) {
                            return { id: item.id, text: item.text };
                        })
                    };
                }
            }
        });

        function money(value) {
            return (Number(value) || 0).toFixed(2);
        }

        function reindexLines() {
            $('#purchaseLines tr').each(function (index) {
                const productName = $(this).find('.product-label').text();
                $(this).find('.line-quantity').attr('aria-label', 'Quantity for ' + productName);
                $(this).find('.line-unit-price').attr('aria-label', 'Unit price for ' + productName);
                $(this).find('.line-tax-percent').attr('aria-label', 'VAT percent for ' + productName);
                $(this).find('[data-field]').each(function () {
                    $(this).attr('name', 'lines[' + index + '].' + $(this).attr('data-field'));
                });
            });
        }

        function calculateTotals() {
            let subTotalAmount = 0;
            let taxTotalAmount = 0;
            let grandTotal = 0;
            $('#purchaseLines tr').each(function () {
                const quantity = Number($(this).find('.line-quantity').val()) || 0;
                const unitPrice = Number($(this).find('.line-unit-price').val()) || 0;
                const taxPercent = Number($(this).find('.line-tax-percent').val()) || 0;
                const subTotal = quantity * unitPrice;
                const row = $(this);
                const unit = row.find('.line-purchase-unit').val() || 'PC';
                const pieces = Number(row.find('.line-pieces-per-unit').val());
                row.find('.line-pieces-per-unit').prop('readonly', unit === 'PC');
                row.find('.line-piece-cost').text(pieces > 0 ?
                    (unit === 'PC' ? quantity + ' PC stock' : quantity + ' ' + unit + ' x ' + pieces + ' PC = ' + quantity * pieces + ' PC stock') +
                    ' | Cost/PC: ' + (unitPrice / pieces).toFixed(4) + ' (excl. VAT)' : 'Enter pieces per unit');
                const taxAmount = subTotal * taxPercent / 100;
                const lineTotal = subTotal + taxAmount;
                subTotalAmount += subTotal;
                taxTotalAmount += taxAmount;
                grandTotal += lineTotal;
                $(this).find('.line-subtotal').text(money(subTotal));
                $(this).find('.line-tax-amount').text(money(taxAmount));
                $(this).find('.line-total').text(money(lineTotal));
            });
            $('#subTotal').text(money(subTotalAmount));
            $('#taxTotal').text(money(taxTotalAmount));
            $('#grandTotal').text(money(grandTotal));
            const count = $('#purchaseLines tr').length;
            $('#purchaseItemCount').text(count);
            $('#purchaseEmptyState').prop('hidden', count > 0);
            $(document).trigger('purchase:totals-updated', [{total: grandTotal}]);
        }

        function calculateQuickTotal() {
            const quantity = Number($('#quickQuantity').val()) || 0;
            const unitPrice = Number($('#quickUnitPrice').val()) || 0;
            const subTotal = quantity * unitPrice;
            const taxAmount = subTotal * defaultTaxPercent / 100;
            $('#quickLineTotal').text(money(subTotal + taxAmount));
        }

        function loadQuickSupplierProduct(productId) {
            const supplierId = $('#supplierId').val();
            if (!supplierId || Number(supplierId) <= 0 || !productId) {
                return;
            }
            $.get('/purchase-orders/supplier-product-code', {supplierId: supplierId, productId: productId})
                .done(function (response) {
                    if (response.priceValue && !$('#quickUnitPrice').val()) {
                        $('#quickUnitPrice').val(money(response.priceValue));
                        calculateQuickTotal();
                    }
                });
        }

        function addLine(product, imported) {
            const rowId = lineIndex++;
            const row = $(
                '<tr>' +
                '<td class="ps-3">' +
                '<input type="hidden" class="line-id" data-field="id">' +
                '<input type="hidden" class="line-product-id" data-field="productId">' +
                '<input type="hidden" class="line-product-text" data-field="productText">' +
                '<input type="hidden" class="line-invoice-item-name" data-field="invoiceItemName">' +
                '<input type="hidden" class="line-invoice-supplier-code" data-field="invoiceSupplierCode">' +
                '<input type="hidden" class="line-invoice-part-number" data-field="invoicePartNumber">' +
                '<div class="fw-semibold product-label purchase-product-label"></div>' +
                '<div class="d-flex flex-wrap gap-2 mt-1 purchase-unit-fields">' +
                '<label class="small">Unit<select class="form-select form-select-sm line-purchase-unit" data-field="purchaseUnit" aria-label="Purchase unit"><option value="">Select unit</option><option>PC</option><option>CTN</option><option>SET</option></select></label>' +
                '<label class="small">Pieces/unit<input type="number" class="form-control form-control-sm line-pieces-per-unit" data-field="piecesPerUnit" min="1" max="1000000" step="1" value="1" aria-label="Pieces per purchase unit"></label></div>' +
                '<div class="small text-muted line-piece-cost" aria-live="polite"></div>' +
                '<button type="button" class="btn btn-link btn-sm line-options-toggle" aria-expanded="false">Details</button>' +
                '<input type="hidden" class="supplier-code" data-field="supplierProductCode">' +
                '</td>' +
                '<td data-label="Qty"><input type="number" class="form-control form-control-sm line-quantity" data-field="quantity" min="1" step="1" value="1"></td>' +
                '<td data-label="Unit Price"><input type="number" class="form-control form-control-sm line-unit-price" data-field="unitPrice" min="0.01" step="0.01" placeholder="0.00"></td>' +
                '<td class="text-end fw-semibold line-subtotal" data-label="Gross">0.00</td>' +
                '<td class="purchase-line-vat" data-label="VAT %"><input type="number" class="form-control form-control-sm line-tax-percent" data-field="taxPercent" min="0" max="100" step="0.01" value="0"></td>' +
                '<td class="text-end fw-semibold line-tax-amount" data-label="VAT">0.00</td>' +
                '<td class="text-end fw-semibold line-total" data-label="Total incl. VAT">0.00</td>' +
                '<td class="text-center pe-3" data-label="Action"><button type="button" class="btn btn-sm btn-outline-danger remove-line" aria-label="Remove product" title="Remove product"><span aria-hidden="true">&times;</span></button></td>' +
                '</tr>'
            ).attr('data-row-id', rowId);
            row.find('.line-product-id').val(product.id);
            row.find('.line-product-text').val(product.text);
            row.find('.product-label').text(product.text);
            row.find('.line-quantity').val(imported ? imported.quantity : ($('#quickQuantity').val() || '1'));
            row.find('.line-unit-price').val(imported ? imported.unitPrice : ($('#quickUnitPrice').val() || ''));
            row.find('.line-tax-percent').val(imported && imported.taxPercent != null && imported.taxPercent !== '' ? imported.taxPercent : defaultTaxPercent.toFixed(2));
            const importedUnit = imported && String(imported.purchaseUnit || '').trim().toUpperCase();
            const unit = !imported ? 'PC' : ['PC', 'CTN', 'SET'].includes(importedUnit) ? importedUnit
                : importedUnit === '1' || Number(imported.piecesPerUnit) === 1 ? 'PC' : '';
            row.find('.line-purchase-unit').val(unit);
            row.find('.line-pieces-per-unit').val(unit === 'PC' ? 1 : imported.piecesPerUnit || '');
            if (imported) row.find('.supplier-code').val(imported.supplierProductCode || '');
            $('#purchaseLines').prepend(row);
            $('.purchase-lines-wrapper').scrollTop(0);
            reindexLines();
            if (!imported) loadSupplierProduct(row);
            calculateTotals();
            return row;
        }

        $(document).on('purchase:import-invoice', function (_, lines) {
            lines.slice().reverse().forEach(function (line) { addLine(line.product, line); });
        });

        $(document).on('purchase:load-extracted', function (_, batch) {
            batch.rows = batch.lines.slice().reverse().map(function (line) {
                const text = [line.name || 'Unmatched invoice item', line.brand, line.partNumber].filter(Boolean).join(' | ');
                const row = addLine({id: '', text: text}, line).attr('data-invoice-source', 'ai').data('extracted-line', line);
                const name = (line.name || '').trim();
                row.find('.line-invoice-item-name').val(name);
                row.find('.line-invoice-supplier-code').val(line.supplierProductCode || '');
                row.find('.line-invoice-part-number').val(line.partNumber || '');
                const identity = line.partNumber || line.sku || line.barcode || (name.length <= 100 ? name : '');
                if (!row.find('.supplier-code').val()) row.find('.supplier-code').val(identity);
                return row;
            }).reverse();
        });
        $(document).on('purchase:refresh-lines', function () { reindexLines(); calculateTotals(); });

        function loadSupplierProduct(row, supplierChanged) {
            row.find('.supplier-code').removeClass('d-none');
            const supplierId = $('#supplierId').val();
            const productId = row.find('.line-product-id').val();
            if (supplierChanged) row.find('.supplier-code').val('');
            if (!supplierId || Number(supplierId) <= 0 || !productId) {
                return;
            }
            row.find('.supplier-code').addClass('d-none');
            $.get('/purchase-orders/supplier-product-code', {supplierId: supplierId, productId: productId})
                .done(function (response) {
                    if ($('#supplierId').val() !== supplierId || row.find('.line-product-id').val() !== productId || !row.closest(document.documentElement).length) return;
                    if (response.supplierProductCode && response.supplierProductCode.trim()) {
                        row.find('.supplier-code').val(response.supplierProductCode);
                    }
                    if (response.priceValue && row.find('.line-purchase-unit').val() === 'PC' && !row.find('.line-unit-price').val()) {
                        row.find('.line-unit-price').val(money(response.priceValue));
                    }
                    row.find('.supplier-code').toggleClass('d-none', !!(response.supplierProductCode && response.supplierProductCode.trim()));
                    calculateTotals();
                }).fail(function () {
                    if ($('#supplierId').val() === supplierId && row.find('.line-product-id').val() === productId) {
                        row.find('.supplier-code').removeClass('d-none');
                    }
                });
        }

        $('#supplierId').on('change', function () {
            $('.pending-supplier-field').prop('disabled', this.value !== '0');
            $('#purchaseLines tr').each(function () {
                const row = $(this);
                const imported = row.is('[data-invoice-source]');
                if (imported) {
                    const name = row.find('.line-invoice-item-name').val() || '';
                    row.find('.supplier-code').val(row.find('.line-invoice-supplier-code').val() || row.find('.line-invoice-part-number').val() || (name.length <= 100 ? name : ''));
                }
                loadSupplierProduct(row, !imported);
            });
            if ($('#productSelect').val()) {
                $('#quickUnitPrice').val('');
                calculateQuickTotal();
                loadQuickSupplierProduct($('#productSelect').val());
            }
        });

        $(document).on('purchase:product-selected', function (_, row) { loadSupplierProduct(row); });

        $('#purchaseLines').on('change', '.line-purchase-unit', function () {
            const row = $(this).closest('tr');
            row.find('.line-pieces-per-unit').val(this.value === 'PC' ? 1 : '').prop('readonly', this.value === 'PC');
            calculateTotals();
            if (this.value !== 'PC') row.find('.line-pieces-per-unit').trigger('focus');
        });
        $('#purchaseLines').on('input', '.line-quantity, .line-unit-price, .line-tax-percent, .line-pieces-per-unit', calculateTotals);

        $('#purchaseLines').on('click', '.line-options-toggle', function () {
            const expanded = $(this).closest('tr').toggleClass('is-expanded').hasClass('is-expanded');
            $(this).attr('aria-expanded', String(expanded)).text(expanded ? 'Hide details' : 'Details');
        });

        $('#purchaseLines').on('click', '.remove-line', function () {
            $(this).closest('tr').remove();
            reindexLines();
            calculateTotals();
        });

        $('#purchaseLines').on('keydown', '.line-unit-price', function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                $('#productSelect').select2('open');
            }
        });

        $('#addSelectedProductButton').on('click', function () {
            const selectedProductId = $('#productSelect').val();
            if (!selectedProductId) {
                showPurchaseError('Please select a product from search results.', document.getElementById('productSelect'));
                $('#productSelect').select2('open');
                return;
            }
            const quantity = Number($('#quickQuantity').val()) || 0;
            if (quantity <= 0 || quantity % 1 !== 0) {
                showPurchaseError('Quantity must be a whole number greater than zero.', document.getElementById('quickQuantity'));
                $('#quickQuantity').trigger('focus').select();
                return;
            }
            const unitPrice = Number($('#quickUnitPrice').val()) || 0;
            if (unitPrice <= 0) {
                showPurchaseError('Unit price must be greater than zero.', document.getElementById('quickUnitPrice'));
                $('#quickUnitPrice').trigger('focus').select();
                return;
            }
            const selectedOption = $('#productSelect').select2('data')[0];
            addLine({
                id: selectedProductId,
                text: selectedOption ? selectedOption.text : 'Selected product'
            });
            $('#productSelect').val('').trigger('change');
            $('#quickQuantity').val('1');
            $('#quickUnitPrice').val('');
            calculateQuickTotal();
            $('#productSelect').select2('open');
        });

        $('#productSelect').on('select2:select', function () {
            $('#quickUnitPrice').val('');
            calculateQuickTotal();
            loadQuickSupplierProduct($('#productSelect').val());
            $('#quickQuantity').trigger('focus').select();
        });

        $('#quickQuantity, #quickUnitPrice').on('input', calculateQuickTotal);

        $('#quickQuantity').on('keydown', function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                $('#quickUnitPrice').trigger('focus').select();
            }
        });

        $('#quickUnitPrice').on('keydown', function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                $('#addSelectedProductButton').trigger('click');
            }
        });

        $('#purchaseForm').on('input change', 'input:not([type="hidden"]), select, textarea', function () {
            $('#purchaseFormError').addClass('d-none').empty();
            if (errorTarget === this) $('#purchaseErrorNotice').addClass('d-none');
            $(this).closest('tr').find('.purchase-line-error').remove();
            $('.purchase-server-error').filter(function () { return $(this).text().trim() === 'Please check purchase order details.'; }).addClass('d-none');
            const valid = typeof this.checkValidity === 'function' && this.checkValidity();
            $(this).removeClass('is-invalid').toggleClass('is-valid', valid && !!$(this).val())
                .attr('aria-invalid', String(!valid));
            if (this.id === 'storeId' && this.value) {
                $('.purchase-server-error').filter(function () { return /\b(warehouse|store)\b/i.test($(this).text()); }).addClass('d-none');
                const notice = $('#invoiceImportMessage');
                if (notice.hasClass('alert-danger') && /\b(warehouse|store)\b/i.test(notice.text())) {
                    notice.removeClass('alert-danger').addClass('alert-light').text('Warehouse selected. Review your purchase items before saving.');
                }
            }
        });

        $('#purchaseForm').on('submit', function (event) {
            if (!syncPurchaseDate()) {
                event.preventDefault();
                showPurchaseError('Enter a valid invoice date as DD-MM-YYYY.', dateInput);
                return;
            }
            let error = null;
            let field = null;
            $('#purchaseLines tr').each(function (index) {
                const row = $(this);
                const quantity = Number(row.find('.line-quantity').val());
                const pieces = Number(row.find('.line-pieces-per-unit').val());
                if (!['PC', 'CTN', 'SET'].includes(row.find('.line-purchase-unit').val()) || !Number.isInteger(pieces) || pieces < 1 || pieces > 1000000 ||
                    (row.find('.line-purchase-unit').val() === 'PC' && pieces !== 1)) {
                    if (!error) { error = 'Enter valid pieces per unit for item ' + (index + 1) + '.'; field = row.find('.line-purchase-unit').val() ? row.find('.line-pieces-per-unit')[0] : row.find('.line-purchase-unit')[0]; }
                }
                const price = Number(row.find('.line-unit-price').val());
                const tax = Number(row.find('.line-tax-percent').val());
                if (!row.find('.line-product-id').val()) error = error || 'Choose or create a product for item ' + (index + 1) + '.';
                else if (!Number.isSafeInteger(quantity) || quantity <= 0) error = error || 'Enter a whole quantity greater than zero for item ' + (index + 1) + '.';
                else if (!Number.isFinite(price) || price <= 0) error = error || 'Enter a valid unit price for item ' + (index + 1) + '.';
                else if (row.find('.line-tax-percent').val() === '' || !Number.isFinite(tax) || tax < 0 || tax > 100) error = error || 'Enter VAT between 0 and 100 for item ' + (index + 1) + '.';
                else if ([price, tax].some(value => Math.abs(value * 100 - Math.round(value * 100)) > 0.000001)) error = error || 'Use at most two decimals for unit price and VAT for item ' + (index + 1) + '.';
                if (error && !field) {
                    field = !row.find('.line-product-id').val() ? row.find('.invoice-product-select, .invoice-new-product')[0] || row.find('.remove-line')[0]
                        : !Number.isSafeInteger(quantity) || quantity <= 0 ? row.find('.line-quantity')[0]
                        : !Number.isFinite(price) || price <= 0 || Math.abs(price * 100 - Math.round(price * 100)) > 0.000001 ? row.find('.line-unit-price')[0]
                        : row.find('.line-tax-percent')[0];
                }
            });
            if (error) {
                event.preventDefault();
                showPurchaseError(error, field);
                return;
            }
            $('#purchaseFormError').addClass('d-none').empty();
            let validLines = 0;
            $('#purchaseLines tr').each(function () {
                if ($(this).find('.line-product-id').val()) {
                    validLines++;
                }
            });
            if (validLines === 0) {
                event.preventDefault();
                showPurchaseError('Add at least one product.', document.getElementById('productSelect'));
                $('#productSelect').select2('open');
            }
        });

        $('#supplierQuickForm').on('submit', function (event) {
            event.preventDefault();
            if (supplierCheckBusy) return;
            $('#supplierQuickError').addClass('d-none').empty();
            if (!this.checkValidity()) { this.reportValidity(); return; }
            supplierCheckBusy = true;
            $('#saveQuickSupplierButton').prop('disabled', true).text('Checking supplier...');
            const supplierInput = {
                name: ($('#quickSupplierName').val() || '').trim(),
                contactPerson: ($('#quickSupplierContactPerson').val() || '').trim() || null,
                phone: ($('#quickSupplierPhone').val() || '').trim() || null,
                email: ($('#quickSupplierEmail').val() || '').trim() || null,
                trnNumber: ($('#quickSupplierTrn').val() || '').replace(/\s+/g, '') || null,
                address: ($('#quickSupplierAddress').val() || '').trim() || null,
                active: true
            };
            $.ajax({
                url: '/purchase-orders/invoice/supplier-match',
                method: 'POST',
                contentType: 'application/json',
                data: JSON.stringify({name: supplierInput.name, trn: supplierInput.trnNumber, phone: supplierInput.phone, email: supplierInput.email})
            }).done(function (match) {
                const canCreate = match.status === 'CHOOSE_SUPPLIER' && match.candidates.every(candidate => candidate.score < 90);
                $('#supplierNewConfirmation').toggleClass('d-none', !canCreate);
                if (match.status !== 'MATCHED' && match.status !== 'NEW_SUPPLIER' && !(canCreate && $('#confirmNewSupplier').is(':checked'))) {
                    $('#supplierQuickError').text(match.message + ' Close this dialog and select an existing supplier if appropriate.').removeClass('d-none');
                    $(document).trigger('purchase:supplier-options', [match, supplierInput.name]);
                    return;
                }
                const supplier = match.status === 'MATCHED' ? match.candidates[0] : {id: 0, name: 'New: ' + supplierInput.name + ' (saved with PO)'};
                if (supplier.id === 0) {
                    $('#newSupplierConfirmed').val($('#confirmNewSupplier').is(':checked') ? 'true' : 'false');
                    $('.pending-supplier-field').each(function () { $(this).val(supplierInput[$(this).data('supplier-field')] || '').prop('disabled', false); });
                }
                $('#supplierId option[value="' + supplier.id + '"]').remove();
                const option = $('<option>', {value: supplier.id, text: supplier.name});
                $('#supplierId').append(option).val(supplier.id).trigger('change');
                $(document).trigger('purchase:supplier-created', [supplier]);
                $('#invoiceSupplierStatus').text(supplier.id === 0 ? 'New supplier prepared. It will be created only when this PO is saved.' : 'Existing supplier selected.');
                $('#quickSupplierName, #quickSupplierContactPerson, #quickSupplierPhone, #quickSupplierEmail, #quickSupplierTrn, #quickSupplierAddress').val('');
                $('#quickSupplierActive').prop('checked', true);
                supplierCheckBusy = false;
                supplierModal.hide();
                $('.modal-backdrop').remove();
                $('body').removeClass('modal-open').css('padding-right', '');
                $('#invoiceId').trigger('focus');
            }).fail(function (xhr) {
                const message = xhr.responseJSON && (xhr.responseJSON.error || xhr.responseJSON.message)
                    ? (xhr.responseJSON.error || xhr.responseJSON.message)
                    : 'Could not add supplier.';
                $('#supplierQuickError').text(message).removeClass('d-none');
            }).always(function () {
                supplierCheckBusy = false;
                $('#saveQuickSupplierButton').prop('disabled', false).text('Use Supplier Details');
            });
        });
        $('#supplierQuickModal').on('hide.bs.modal', function (event) {
            if (supplierCheckBusy) event.preventDefault();
        }).on('hidden.bs.modal', function () {
            $('#confirmNewSupplier').prop('checked', false);
            $('#supplierNewConfirmation').addClass('d-none');
            $('.modal-backdrop').remove();
            $('body').removeClass('modal-open').css('padding-right', '');
        });

        reindexLines();
        calculateTotals();
        calculateQuickTotal();
        $('#purchaseLines tr').each(function () {
            if ($(this).find('.line-product-id').val()) loadSupplierProduct($(this));
        });
    });
