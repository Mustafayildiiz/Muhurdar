/*
 * Side menu width. From 992 to 1199 px the menu starts collapsed (docs/05); from 1200 px it is open
 * unless the user collapsed it, which this browser remembers.
 */
(function () {
  'use strict';

  var STORAGE_KEY = 'muhurdar.sidebar';
  var COLLAPSED = 'collapsed';
  var EXPANDED = 'expanded';
  var root = document.documentElement;
  var wide = window.matchMedia('(min-width: 1200px)');
  var toggle = document.querySelector('[data-sidebar-toggle]');

  function stored() {
    try {
      return window.localStorage.getItem(STORAGE_KEY);
    } catch (error) {
      return null;
    }
  }

  function store(state) {
    try {
      window.localStorage.setItem(STORAGE_KEY, state);
    } catch (error) {
      // Private windows may refuse storage; the menu still works for this page.
    }
  }

  function apply(state) {
    root.setAttribute('data-sidebar', state);
    if (toggle) {
      toggle.setAttribute('aria-expanded', String(state === EXPANDED));
    }
  }

  function applyDefault() {
    apply(!wide.matches || stored() === COLLAPSED ? COLLAPSED : EXPANDED);
  }

  applyDefault();
  wide.addEventListener('change', applyDefault);
  if (toggle) {
    toggle.addEventListener('click', function () {
      var next = root.getAttribute('data-sidebar') === COLLAPSED ? EXPANDED : COLLAPSED;
      apply(next);
      if (wide.matches) {
        store(next);
      }
    });
  }
})();
