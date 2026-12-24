/*
 * Dialogs with a form: put the focus on the first field to fill in, send only once, and open again
 * when the server has refused the input.
 */
(function () {
  'use strict';

  document.querySelectorAll('[data-dialog]').forEach(function (dialog) {
    var form = dialog.querySelector('form');
    var confirm = form.querySelector('[type="submit"]');

    dialog.addEventListener('show.bs.modal', function () {
      // Still disabled when a slow request was stopped.
      confirm.disabled = false;
    });
    dialog.addEventListener('shown.bs.modal', function () {
      var field =
        form.querySelector('.is-invalid') ||
        form.querySelector('input:not([type="hidden"]), select, textarea');
      if (field) {
        field.focus();
      }
    });
    // A second click would answer that the record has changed.
    form.addEventListener('submit', function () {
      confirm.disabled = true;
    });

    if (dialog.hasAttribute('data-dialog-open')) {
      window.bootstrap.Modal.getOrCreateInstance(dialog).show();
    }
  });
})();
