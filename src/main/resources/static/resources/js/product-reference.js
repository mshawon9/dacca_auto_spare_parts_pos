$(function () {
    const element = document.getElementById('productReferenceModal');
    const modal = bootstrap.Modal.getOrCreateInstance(element);
    let kind = 'category';
    let saving = false;
    function select(item) {
        const field = $('#' + kind + 'Id');
        let option = field.find('option').filter(function () { return this.value === String(item.id); });
        if (!option.length) field.append(new Option(item.name, item.id));
        field.val(String(item.id)).trigger('change');
        modal.hide();
    }
    $('[data-product-reference]').on('click', function () {
        kind = $(this).data('product-reference');
        $('#productReferenceTitle').text(kind === 'brand' ? 'New Brand' : 'New Category');
        $('#productReferenceName').val('');
        $('#productReferenceError').addClass('d-none').empty();
        modal.show();
    });
    $(element).on('shown.bs.modal', () => $('#productReferenceName').trigger('focus'))
        .on('hide.bs.modal', function (event) { if (saving) event.preventDefault(); });
    $('#productReferenceForm').on('submit', function (event) {
        event.preventDefault();
        if (saving) return;
        const name = $('#productReferenceName').val().trim().toUpperCase();
        if (!name) { $('#productReferenceError').text('Enter a name.').removeClass('d-none'); return; }
        const existing = $('#' + kind + 'Id option').filter(function () { return this.value && $(this).text().trim().toUpperCase() === name; }).first();
        if (existing.length) { select({id: existing.val(), name: existing.text()}); return; }
        saving = true;
        $('#productReferenceSave').prop('disabled', true).text('Saving...');
        const token = $('meta[name="_csrf"]').attr('content');
        const header = $('meta[name="_csrf_header"]').attr('content');
        $.ajax({url: kind === 'brand' ? '/brands/quick-create' : '/categories/quick-create', method: 'POST',
            contentType: 'application/json', data: JSON.stringify({name, active: true}),
            headers: token && header ? {[header]: token} : {}})
            .done(function (item) { saving = false; select(item); })
            .fail(function (xhr) {
                const body = xhr.responseJSON || {};
                $('#productReferenceError').text(Object.values(body.fieldErrors || {}).join(' ') || body.error || body.message || 'Could not save. Please try again.').removeClass('d-none');
            }).always(function () { saving = false; $('#productReferenceSave').prop('disabled', false).text('Save & Select'); });
    });
});
