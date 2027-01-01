// Blocking <head> script: applies the theme before the first paint, follows the operating system
// while the page is open, and changes the theme at once when it is chosen. The choice is sent to
// the server in the background, so nobody waits for a new page and a half-filled form is kept.
// Without JavaScript the switches are plain forms.
(function () {
  "use strict";

  var STORAGE_KEY = "muhurdar.theme";
  var SAVED = "saved:";
  var ICONS = { light: "md-icon-sun", dark: "md-icon-moon", system: "md-icon-monitor" };
  var root = document.documentElement;
  var prefersDark = window.matchMedia("(prefers-color-scheme: dark)");
  var serverTheme = root.getAttribute("data-theme-preference");
  // The theme chosen in this tab that the server may not know yet; "saved:" once it does.
  var choice = restoredChoice();
  var sending = false;

  function restoredChoice() {
    try {
      return window.sessionStorage.getItem(STORAGE_KEY);
    } catch (error) {
      return null;
    }
  }

  function remember(value) {
    choice = value;
    try {
      if (value) {
        window.sessionStorage.setItem(STORAGE_KEY, value);
      } else {
        window.sessionStorage.removeItem(STORAGE_KEY);
      }
    } catch (error) {
      // Private windows may refuse storage; the choice still works on this page.
    }
  }

  function isSaved() {
    return choice.indexOf(SAVED) === 0;
  }

  /** A page that the browser loaded in advance may still show the theme of that moment. */
  function isPrefetched() {
    var navigation = window.performance.getEntriesByType("navigation")[0];
    return Boolean(navigation) && navigation.deliveryType === "navigational-prefetch";
  }

  function apply(theme) {
    var dark = theme === "dark" || (theme === "system" && prefersDark.matches);
    root.setAttribute("data-theme-preference", theme);
    root.setAttribute("data-bs-theme", dark ? "dark" : "light");
  }

  function applySystemTheme() {
    if (root.getAttribute("data-theme-preference") === "system") {
      apply("system");
    }
  }

  function markSwitches() {
    var theme = root.getAttribute("data-theme-preference");
    document.querySelectorAll("[data-theme-switch] [name='theme']").forEach(function (option) {
      option.setAttribute("aria-pressed", String(option.value === theme));
    });
    document.querySelectorAll("[data-theme-icon]").forEach(function (icon) {
      Object.keys(ICONS).forEach(function (name) {
        icon.classList.toggle(ICONS[name], name === theme);
      });
    });
  }

  /** Sends one choice at a time, so the last one wins. */
  function save() {
    var form = document.querySelector("[data-theme-switch]");
    if (sending || !form || !choice || isSaved()) {
      return;
    }
    var theme = choice;
    var body = new URLSearchParams(new FormData(form));
    body.set("theme", theme);
    sending = true;
    // The answer is a redirect to this page, which is already up to date.
    fetch(form.action, { method: "POST", body: body, keepalive: true, redirect: "manual" }).then(
      function (response) {
        sending = false;
        if (choice !== theme) {
          save();
        } else if (response.type === "opaqueredirect") {
          serverTheme = theme;
          remember(SAVED + theme);
        } else {
          // Refused, for example because the session is over: show what is really stored.
          remember(null);
          apply(serverTheme);
          markSwitches();
        }
      },
      function () {
        // No connection: the next page tries again.
        sending = false;
      }
    );
  }

  if (choice) {
    var chosen = choice.replace(SAVED, "");
    if (chosen !== serverTheme && ICONS[chosen] && (!isSaved() || isPrefetched())) {
      apply(chosen);
    } else {
      remember(null);
    }
  }
  applySystemTheme();
  prefersDark.addEventListener("change", applySystemTheme);

  document.addEventListener("DOMContentLoaded", function () {
    if (choice) {
      markSwitches();
      save();
    }
  });
  document.addEventListener("submit", function (event) {
    if (!event.target.matches("[data-theme-switch]") || !event.submitter) {
      return;
    }
    event.preventDefault();
    remember(event.submitter.value);
    apply(choice);
    markSwitches();
    save();
  });
})();
