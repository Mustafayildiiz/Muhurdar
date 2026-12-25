package com.muhurdar.e2e.page;

import com.muhurdar.e2e.support.Browser;
import com.muhurdar.e2e.support.Settings;

/** The login page. */
public final class LoginPage {

  private final Browser browser;

  public LoginPage(Browser browser) {
    this.browser = browser;
  }

  public LoginPage open() {
    browser.open("/login");
    return this;
  }

  public void signIn(String username) {
    browser.type("input-username", username);
    browser.type("input-password", Settings.PASSWORD);
    browser.follow("btn-login");
    browser.find("menu-user");
  }
}
