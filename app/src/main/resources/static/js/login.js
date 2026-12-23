/* Demo profile only: fills the login form with the chosen demo account. */
(function () {
  'use strict';

  var panel = document.querySelector('[data-demo-password]');
  if (!panel) {
    return;
  }
  panel.addEventListener('click', function (event) {
    var button = event.target.closest('[data-demo-username]');
    if (!button) {
      return;
    }
    document.getElementById('username').value = button.getAttribute('data-demo-username');
    document.getElementById('password').value = panel.getAttribute('data-demo-password');
    document.querySelector('[data-testid="btn-login"]').focus();
  });
})();
