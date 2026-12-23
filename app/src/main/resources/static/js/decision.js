/*
 * Decision dialogs: a page has one to approve and one to reject. The button that opens a dialog
 * carries the address, the version and the text of its record.
 */
(function () {
  'use strict';

  document.querySelectorAll('[data-decision-dialog]').forEach(function (dialog) {
    var form = dialog.querySelector('form');
    var comment = form.elements.namedItem('comment');
    var version = form.elements.namedItem('version');
    var confirm = form.querySelector('[type="submit"]');

    dialog.addEventListener('show.bs.modal', function (event) {
      // Still disabled when a slow request was stopped.
      confirm.disabled = false;
      var button = event.relatedTarget;
      if (!button) {
        return;
      }
      var action = button.getAttribute('data-decision-action');
      if (form.getAttribute('action') !== action) {
        // Another record. A refused rejection keeps its input and the version it was made on.
        form.setAttribute('action', action);
        version.value = button.getAttribute('data-decision-version');
        comment.value = '';
        comment.classList.remove('is-invalid');
        comment.removeAttribute('aria-invalid');
      }
      dialog.querySelector('[data-decision-text]').textContent =
        button.getAttribute('data-decision-text');
    });
    dialog.addEventListener('shown.bs.modal', function () {
      comment.focus();
    });
    // A second click would answer that the record has changed.
    form.addEventListener('submit', function () {
      confirm.disabled = true;
    });

    if (dialog.hasAttribute('data-decision-open')) {
      window.bootstrap.Modal.getOrCreateInstance(dialog).show(
        document.querySelector(
          '[data-decision-action="' + CSS.escape(form.getAttribute('action')) + '"]'
        )
      );
    }
  });
})();
