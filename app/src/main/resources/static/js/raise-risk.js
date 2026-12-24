/*
 * Dialog to raise the risk of a record: tells what the level HIGH leads to while it is chosen. The
 * server checks the level again.
 */
(function () {
  'use strict';

  var dialog = document.getElementById('modal-raise-risk');
  var form = dialog.querySelector('form');
  var level = document.getElementById('raise-risk-level');
  var note = dialog.querySelector('[data-high-risk-note]');
  var confirm = form.querySelector('[type="submit"]');

  function showNote() {
    note.hidden = level.value !== 'HIGH';
  }

  level.addEventListener('change', showNote);
  showNote();

  dialog.addEventListener('show.bs.modal', function () {
    // Still disabled when a slow request was stopped.
    confirm.disabled = false;
  });
  dialog.addEventListener('shown.bs.modal', function () {
    (form.querySelector('.is-invalid') || level).focus();
  });
  // A second click would answer that the record has changed.
  form.addEventListener('submit', function () {
    confirm.disabled = true;
  });

  if (dialog.hasAttribute('data-dialog-open')) {
    window.bootstrap.Modal.getOrCreateInstance(dialog).show();
  }
})();
