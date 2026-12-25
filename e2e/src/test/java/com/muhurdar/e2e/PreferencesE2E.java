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

    browser.follow("btn-theme-dark");
    assertTheme("dark");
    browser.follow("nav-changes");
    assertTheme("dark");

    browser.forgetUser();
    new LoginPage(browser).open().signIn("emp1");
    assertTheme("dark");

    browser.follow("btn-theme-light");
    assertTheme("light");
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
