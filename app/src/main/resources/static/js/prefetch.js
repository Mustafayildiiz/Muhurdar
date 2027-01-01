/*
 * Browsers that know speculation rules load a page as soon as the pointer rests on its link, so the
 * click does not wait for the server. Others load it with the click. Left out are the open page and
 * the logo, because such a click may be meant as a reload, and downloads.
 */
(function () {
  'use strict';

  if (!window.HTMLScriptElement.supports || !HTMLScriptElement.supports('speculationrules')) {
    return;
  }
  var skipped = "[aria-current], .md-logo-link, [href^='#'], [data-download]";
  var rules = document.createElement('script');
  rules.type = 'speculationrules';
  rules.textContent = JSON.stringify({
    prefetch: [
      {
        where: { and: [{ href_matches: '/*' }, { not: { selector_matches: skipped } }] },
        eagerness: 'moderate'
      }
    ]
  });
  document.head.append(rules);
})();
