// Blocking <head> script: applies the "system" theme before the first paint and follows the
// operating system while the page is open. "light" and "dark" are already set by the server.
(function () {
  "use strict";

  var root = document.documentElement;
  var prefersDark = window.matchMedia("(prefers-color-scheme: dark)");

  function applySystemTheme() {
    if (root.getAttribute("data-theme-preference") === "system") {
      root.setAttribute("data-bs-theme", prefersDark.matches ? "dark" : "light");
    }
  }

  applySystemTheme();
  prefersDark.addEventListener("change", applySystemTheme);
})();
