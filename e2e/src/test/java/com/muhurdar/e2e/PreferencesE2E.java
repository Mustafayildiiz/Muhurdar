package com.muhurdar.e2e;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.e2e.page.LoginPage;
import com.muhurdar.e2e.support.BrowserTestBase;
import org.junit.jupiter.api.Test;

/** Language and theme, which belong to the user and come back with the next login. */
class PreferencesE2E extends BrowserTestBase {

  @Test
  void chosenLanguageIsUsedOnEveryPageAndKeptForTheNextLogin() {
    new LoginPage(browser).open().signIn("emp1");
    browser.follow("nav-changes");
    assertPage("tr", "Kayıtlarım");

    browser.follow("btn-lang-en");
    assertPage("en", "My records");

    browser.forgetUser();
    new LoginPage(browser).open().signIn("emp1");
    browser.follow("nav-changes");
    assertPage("en", "My records");

    browser.follow("btn-lang-tr");
    assertPage("tr", "Kayıtlarım");
  }

  @Test
  void chosenThemeIsUsedOnEveryPageAndKeptForTheNextLogin() {
    new LoginPage(browser).open().signIn("emp1");

    chooseTheme("dark");
    assertTheme("dark");
    browser.follow("nav-changes");
    assertTheme("dark");

    browser.forgetUser();
    new LoginPage(browser).open().signIn("emp1");
    assertTheme("dark");

    chooseTheme("light");
    assertTheme("light");
  }

  @Test
  void changingTheThemeKeepsWhatWasTyped() {
    new LoginPage(browser).open();
    browser.type("input-username", "emp1");

    browser.click("radio-theme-dark");

    assertAll(
        () -> assertEquals("dark", browser.pageAttribute("data-bs-theme")),
        () -> assertEquals("true", browser.attribute("radio-theme-dark", "aria-pressed")),
        () -> assertEquals("emp1", browser.value("input-username")));
  }

  /** The page changes at once; the server has stored the theme when it answers with the cookie. */
  private void chooseTheme(String theme) {
    browser.click("btn-theme-" + theme);
    browser.awaitCookie("muhurdar_theme", theme);
  }

  private void assertPage(String language, String title) {
    assertAll(
        () -> assertEquals(language, browser.pageAttribute("lang")),
        () -> assertEquals("true", browser.attribute("btn-lang-" + language, "aria-pressed")),
        () -> assertEquals(title, browser.text("page-title")));
  }

  private void assertTheme(String theme) {
    assertAll(
        () -> assertEquals(theme, browser.pageAttribute("data-bs-theme")),
        () -> assertEquals("true", browser.attribute("btn-theme-" + theme, "aria-pressed")));
  }
}
