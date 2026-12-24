/*
 * System change form: adds checklist items. The server also accepts an item that was typed but not
 * added.
 */
(function () {
  'use strict';

  var form = document.querySelector('[data-change-form]');
  if (!form) {
    return;
  }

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
