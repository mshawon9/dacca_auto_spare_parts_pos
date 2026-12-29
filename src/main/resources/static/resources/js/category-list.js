$(function () {
    const form = $('#categoryForm');
    const modal = bootstrap.Modal.getOrCreateInstance(document.getElementById('categoryModal'));
    $('#btnCreateCategory').on('click', function () {
        form[0].reset();
        form.attr('action', '/categories/create');
        $('#categoryModalLabel').text('Create Category');
        $('#name, #description').val('');
        $('#hideInInvoice').prop('checked', false);
        $('#active').prop('checked', true);
        $('#categoryEditError').addClass('d-none');
    });
    $('.btn-edit-category').on('click', function () {
        const button = $(this).prop('disabled', true);
        const id = button.data('id');
        $.get('/categories/' + id + '/edit-data').done(function (data) {
            form.attr('action', '/categories/' + id + '/edit');
            $('#categoryModalLabel').text('Edit Category');
            $('#name').val(data.name || ''); $('#description').val(data.description || '');
            $('#hideInInvoice').prop('checked', data.hideInInvoice === true); $('#active').prop('checked', data.active === true);
            $('#categoryEditError').addClass('d-none');
            modal.show();
        }).fail(function () { window.alert('Could not load this category. Please try again.'); })
            .always(function () { button.prop('disabled', false); });
    });
    $('#categoryModal').on('shown.bs.modal', () => $('#name').trigger('focus'));
    $('.category-delete-form').on('submit', () => window.confirm('Delete this category?'));
    $('#categorySearch').on('input', function () {
        const keyword = this.value.trim().toLowerCase();
        let count = 0;
        $('.category-row').each(function () {
            const show = $(this).children().slice(0, 2).text().toLowerCase().includes(keyword);
            $(this).prop('hidden', !show); if (show) count++;
        });
        $('#categoryNoMatches').prop('hidden', count > 0 || !keyword);
    });
    if ($('#categoryPageData').data('show-category-modal') === true) modal.show();
});
