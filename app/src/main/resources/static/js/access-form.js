/*
 * Access request form: limits the period by the risk, and shows the approval chain and a conflict of
 * the chosen permission. The server checks everything again.
 */
(function () {
  'use strict';

  var form = document.querySelector('[data-access-form]');
  if (!form) {
    return;
  }

  var target = document.getElementById('access-target');
  var permission = document.getElementById('access-permission');
  var info = document.getElementById('access-permission-info');
  var risk = document.getElementById('access-risk');
  var days = document.getElementById('access-duration');
  var duration = form.querySelector('[data-duration]');
  var limitError = document.getElementById('access-duration-limit');
  var hint = document.getElementById('access-duration-hint');
  var highHint = document.getElementById('access-duration-high');
  var submit = form.querySelector('[data-access-submit]');

  function part(root, name) {
    return root.querySelector('[data-preview="' + name + '"]');
  }

  /** @param edited whether the user has changed something since the server checked the input */
  function applyLimits(edited) {
    var high = risk.value === 'HIGH';
    var max = Number(days.getAttribute(high ? 'data-max-high' : 'data-max'));
    var tooLong = Number(days.value) > max;
    days.max = max;
    var serverError = document.getElementById('access-duration-error');
    if (serverError && (edited || tooLong)) {
      serverError.remove();
      serverError = null;
    }
    var invalid = tooLong || serverError !== null;
    [duration, days].forEach(function (element) {
      element.classList.toggle('is-invalid', invalid);
    });
    if (invalid) {
      days.setAttribute('aria-invalid', 'true');
    } else {
      days.removeAttribute('aria-invalid');
    }
    limitError.hidden = !tooLong;
    hint.hidden = invalid || high;
    highHint.hidden = invalid || !high;
    submit.disabled = tooLong || part(document, 'conflict').childElementCount > 0;
  }

  function showPermission() {
    info.textContent = permission.selectedOptions[0].getAttribute('data-info') || '';
  }

  var request = null;

  function show(answer) {
    ['chain', 'conflict'].forEach(function (name) {
      var fresh = answer && part(answer, name);
      part(document, name).replaceChildren.apply(
        part(document, name),
        fresh ? Array.from(fresh.childNodes) : []
      );
    });
    applyLimits(true);
  }

  function loadPreview() {
    if (request) {
      request.abort();
    }
    var current = new AbortController();
    request = current;
    var query = new URLSearchParams();
    [target, permission, risk].forEach(function (field) {
      if (field.value) {
        query.set(field.name, field.value);
      }
    });
    fetch(form.getAttribute('data-preview-url') + '?' + query, { signal: current.signal })
      .then(function (response) {
        if (!response.ok) {
          throw new Error(String(response.status));
        }
        return response.text();
      })
      .then(function (html) {
        show(new DOMParser().parseFromString(html, 'text/html'));
      })
      .catch(function () {
        // An outdated chain or conflict would mislead; submitting still checks everything.
        if (request === current) {
          show(null);
        }
      });
  }

  // On the form, so that the risk has already followed a chosen permission.
  form.addEventListener('change', function (event) {
    if (event.target === permission) {
      showPermission();
    }
    if ([target, permission, risk].indexOf(event.target) >= 0) {
      applyLimits(true);
      loadPreview();
    }
  });
  days.addEventListener('input', function () {
    applyLimits(true);
  });
  duration.querySelectorAll('[data-days]').forEach(function (button) {
    button.hidden = false;
    button.addEventListener('click', function () {
      days.value = button.getAttribute('data-days');
      applyLimits(true);
    });
  });

  function isRestored(field) {
    return Array.from(field.options).some(function (option) {
      return option.selected !== option.defaultSelected && (option.selected ? option.value : true);
    });
  }

  showPermission();
  applyLimits(false);
  // A browser may restore the input when it goes back; the server has made the parts without it.
  window.addEventListener('pageshow', function () {
    showPermission();
    if ([target, permission, risk].some(isRestored)) {
      loadPreview();
    }
  });
})();
