package com.muhurdar.e2e.page;

import com.muhurdar.e2e.support.Browser;

/** Form of an access request. */
public final class AccessRequestForm {

  private final Browser browser;

  public AccessRequestForm(Browser browser) {
    this.browser = browser;
  }

  public AccessRequestForm open() {
    browser.follow("nav-changes");
    browser.follow("btn-new-access-request");
    return this;
  }

  public ChangePage submit(String targetUserId, String permissionId, int days, String riskLevel) {
    browser.select("user-picker-target", targetUserId);
    browser.select("select-permission", permissionId);
    browser.type("input-duration", String.valueOf(days));
    browser.select("select-risk", riskLevel);
    browser.type("textarea-justification", "Ay sonu kapanışı");
    browser.follow("btn-submit");
    return new ChangePage(browser);
  }
}
