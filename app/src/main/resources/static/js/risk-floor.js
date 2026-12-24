/*
 * Explains the risk floor on the forms of a record. The floor is the risk of the chosen system or
 * permission, or the level an approver has raised the record to. The server checks the risk again.
 */
(function () {
  'use strict';

  var LEVELS = ['LOW', 'MEDIUM', 'HIGH'];
  var source = document.querySelector('[data-risk-source]');
  var risk = document.querySelector('[data-risk-target]');
  var hint = document.querySelector('[data-risk-hint-text]');
  if (!source || !risk || !hint) {
    return;
  }

  var labels = new Map(
    Array.from(risk.options, function (option) {
      return [option, option.textContent];
    })
  );

  // -1 where there is no level.
  var raisedFloor = LEVELS.indexOf(risk.getAttribute('data-raised-floor'));

  function sourceFloor() {
    return LEVELS.indexOf(source.selectedOptions[0].getAttribute('data-risk'));
  }

  function applyFloor() {
    var floor = Math.max(sourceFloor(), raisedFloor);
    hint.textContent = raisedFloor > sourceFloor()
      ? risk.getAttribute('data-raised-hint')
      : source.selectedOptions[0].getAttribute('data-risk-hint');
    labels.forEach(function (label, option) {
      var level = LEVELS.indexOf(option.value);
      option.disabled = level >= 0 && level < floor;
      option.textContent = option.disabled
        ? label + ' — ' + risk.getAttribute('data-below-floor')
        : label;
    });
  }

  // The risk follows the choice until the user picks a level.
  var picked = risk.value !== '';
  risk.addEventListener('change', function () {
    picked = risk.value !== '';
  });
  source.addEventListener('change', function () {
    applyFloor();
    if (!picked || risk.selectedOptions[0].disabled) {
      risk.value = LEVELS[Math.max(sourceFloor(), raisedFloor)] || '';
      picked = false;
    }
  });
  applyFloor();
  // A browser may restore the input after this script has run, for example when it goes back.
  window.addEventListener('pageshow', applyFloor);
})();
