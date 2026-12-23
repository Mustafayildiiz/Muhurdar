/*
 * Dialog for a new delegation. Users with several approver roles pick one first; the list of
 * delegates then offers only the people with that role. The server checks the role again.
 */
(function () {
  'use strict';

  var dialog = document.getElementById('modal-delegation');
  var form = dialog.querySelector('form');
  var role = document.getElementById('delegation-role');
  var delegate = document.getElementById('delegation-delegate');
  var confirm = form.querySelector('[type="submit"]');

  function offerDelegatesOfRole() {
    delegate.querySelectorAll('optgroup').forEach(function (group) {
      var other = group.getAttribute('data-role') !== role.value;
      group.disabled = other;
      group.hidden = other;
    });
    var chosen = delegate.selectedOptions[0];
    if (chosen && chosen.parentElement.disabled) {
      delegate.value = '';
    }
  }

  if (role) {
    role.addEventListener('change', offerDelegatesOfRole);
    offerDelegatesOfRole();
  }

  dialog.addEventListener('show.bs.modal', function () {
    // Still disabled when a slow request was stopped.
    confirm.disabled = false;
  });
  dialog.addEventListener('shown.bs.modal', function () {
    (form.querySelector('.is-invalid') || role || delegate).focus();
  });
  // A second click would answer that the delegations overlap.
  form.addEventListener('submit', function () {
    confirm.disabled = true;
  });

  if (dialog.hasAttribute('data-dialog-open')) {
    window.bootstrap.Modal.getOrCreateInstance(dialog).show();
  }
})();
