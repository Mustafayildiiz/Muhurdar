/*
 * Dialogs with a form: put the focus on the first field to fill in, send only once, and open again
 * when the server has refused the input. A button that opens a dialog for one of several things
 * carries the address (data-dialog-action) and the texts (data-dialog-<name>) of its own.
 */
(function () {
  'use strict';

  document.querySelectorAll('[data-dialog]').forEach(function (dialog) {
    var form = dialog.querySelector('form');
    var confirm = form.querySelector('[type="submit"]');

    dialog.addEventListener('show.bs.modal', function (event) {
      // Still disabled when a slow request was stopped.
      confirm.disabled = false;
      var button = event.relatedTarget;
      var action = button && button.getAttribute('data-dialog-action');
      if (!action || form.getAttribute('action') === action) {
        return;
      }
      // Another thing than before: the input and its error were not about it.
      form.setAttribute('action', action);
      dialog.querySelectorAll('[data-dialog-text]').forEach(function (text) {
        text.textContent = button.getAttribute('data-dialog-' + text.dataset.dialogText);
      });
      form.querySelectorAll('textarea').forEach(function (field) {
        field.value = '';
        field.classList.remove('is-invalid');
        field.removeAttribute('aria-invalid');
      });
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
