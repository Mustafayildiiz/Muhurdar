/*
 * The detail panel of the audit log: every row carries its own detail in a template, and the
 * panel shows the one of the button that has opened it.
 */
(function () {
  'use strict';

  var panel = document.getElementById('audit-detail');
  panel.addEventListener('show.bs.offcanvas', function (event) {
    var detail = event.relatedTarget.parentElement.querySelector('template');
    var body = panel.querySelector('.offcanvas-body');
    body.replaceChildren(detail.content.cloneNode(true));
    body.scrollTop = 0;
  });
})();
