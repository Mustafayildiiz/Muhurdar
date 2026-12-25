package com.muhurdar.e2e.support;

import com.muhurdar.e2e.page.LoginPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;

/** Starts every test with the seed data and a new browser. */
@ExtendWith(ScreenshotOnFailure.class)
public abstract class BrowserTestBase {

  protected final TestApi api = new TestApi(Settings.baseUrl());
  protected Browser browser;

  @BeforeEach
  final void start() {
    api.reset();
    browser = new Browser(Settings.baseUrl());
  }

  @AfterEach
  final void stop() {
    if (browser != null) {
      browser.close();
    }
  }

  /** Signs in as another user, who works in the given language. */
  protected void actAs(String username, Language language) {
    browser.forgetUser();
    new LoginPage(browser).open().signIn(username);
    browser.follow("btn-lang-" + language.code());
  }
}
