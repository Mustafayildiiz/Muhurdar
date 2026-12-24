/*
 * Dialog to raise the risk of a record: tells what the level HIGH leads to while it is chosen. The
 * server checks the level again.
 */
(function () {
  'use strict';

  var level = document.getElementById('raise-risk-level');
  var note = document.querySelector('#modal-raise-risk [data-high-risk-note]');

  function showNote() {
    note.hidden = level.value !== 'HIGH';
  }

  level.addEventListener('change', showNote);
  showNote();
})();
