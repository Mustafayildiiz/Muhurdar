/*
 * System change form: explains the risk floor and adds checklist items. The floor is the risk of the
 * chosen system or the level an approver has raised the record to. The server checks the risk again,
 * and it also accepts an item that was typed but not added.
 */
(function () {
  'use strict';

  var LEVELS = ['LOW', 'MEDIUM', 'HIGH'];
  var form = document.querySelector('[data-change-form]');
  if (!form) {
    return;
  }

  var system = document.getElementById('change-system');
  var risk = document.getElementById('change-risk');
  var hint = document.getElementById('change-risk-hint');
  var labels = new Map(
    Array.from(risk.options, function (option) {
      return [option, option.textContent];
    })
  );

  // -1 where there is no level.
  var raisedFloor = LEVELS.indexOf(risk.getAttribute('data-raised-floor'));

  function systemFloor() {
    return LEVELS.indexOf(system.selectedOptions[0].getAttribute('data-risk'));
  }

  function applyFloor() {
    var floor = Math.max(systemFloor(), raisedFloor);
    hint.textContent = raisedFloor > systemFloor()
      ? risk.getAttribute('data-raised-hint')
      : system.selectedOptions[0].getAttribute('data-risk-hint');
    labels.forEach(function (label, option) {
      var level = LEVELS.indexOf(option.value);
      option.disabled = level >= 0 && level < floor;
      option.textContent = option.disabled
        ? label + ' — ' + risk.getAttribute('data-below-floor')
        : label;
    });
  }

  // The risk follows the system until the user picks a level.
  var picked = risk.value !== '';
  risk.addEventListener('change', function () {
    picked = risk.value !== '';
  });
  system.addEventListener('change', function () {
    applyFloor();
    if (!picked || risk.selectedOptions[0].disabled) {
      risk.value = LEVELS[Math.max(systemFloor(), raisedFloor)] || '';
      picked = false;
    }
  });
  applyFloor();

  var list = form.querySelector('[data-checklist]');
  var template = form.querySelector('[data-checklist-template]');
  var input = document.getElementById('checklist-item');
  var added = 0;

  function addItem() {
    var text = input.value.trim();
    if (text) {
      var existing = Array.from(list.querySelectorAll('input')).find(function (item) {
        return item.value === text;
      });
      if (existing) {
        existing.checked = true;
      } else {
        added += 1;
        var item = template.content.cloneNode(true);
        var checkbox = item.querySelector('input');
        var label = item.querySelector('label');
        checkbox.id = 'checklist-added-' + added;
        checkbox.value = text;
        checkbox.setAttribute('data-testid', 'checkbox-checklist-added-' + added);
        label.htmlFor = checkbox.id;
        label.textContent = text;
        list.appendChild(item);
      }
      input.value = '';
    }
    input.focus();
  }

  form.querySelector('[data-checklist-add]').addEventListener('click', addItem);
  input.addEventListener('keydown', function (event) {
    if (event.key === 'Enter') {
      // Enter would save the whole form.
      event.preventDefault();
      addItem();
    }
  });
})();
