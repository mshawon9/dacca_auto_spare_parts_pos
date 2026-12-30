$(function () {
    $('#statementCustomer').select2({theme: 'bootstrap-5', width: '100%', placeholder: 'Search customer', allowClear: true});
    const method = $('#statementPaymentMethod');
    function chequeFields() {
        const cheque = method.val() === 'CHEQUE';
        $('.statement-cheque').prop('hidden', !cheque);
        $('#statementChequeNumber, #statementChequeDate').prop('disabled', !cheque).prop('required', cheque);
    }
    method.on('change', chequeFields); chequeFields();
    $('#paymentInvoice').on('change', function () {
        const maximum = this.value ? Number($(this).find('option:selected').data('due')) : Number($('#currentCollectible').data('total'));
        $('#statementAmount').attr('max', maximum.toFixed(2));
        if (Number($('#statementAmount').val()) > maximum) $('#statementAmount').val(maximum.toFixed(2));
    });
    $('#statementPaymentModal').on('shown.bs.modal', () => $('#statementAmount').trigger('focus'));
    $('#statementPaymentForm').on('submit', function () { $('#statementSavePayment').prop('disabled', true).text('Recording...'); });
    document.addEventListener('wheel', function (event) {
        if (event.target.matches('#statementAmount') && document.activeElement === event.target) event.target.blur();
    }, {capture: true, passive: true});
});
