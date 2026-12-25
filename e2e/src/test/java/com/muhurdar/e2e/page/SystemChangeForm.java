package com.muhurdar.e2e.page;

import com.muhurdar.e2e.support.Browser;

/** Form of a system change. */
public final class SystemChangeForm {

  private final Browser browser;

  public SystemChangeForm(Browser browser) {
    this.browser = browser;
  }

  public SystemChangeForm open() {
    browser.follow("nav-changes");
    browser.follow("btn-new-change");
    return this;
  }

  /** Fills in everything but the backout plan, without which nothing can be submitted (R5). */
  public SystemChangeForm fillWithoutBackoutPlan(String title, String systemId, String riskLevel) {
    browser.type("input-title", title);
    browser.type("textarea-description", "Yıllık bakım");
    browser.select("select-target-system", systemId);
    browser.select("select-risk", riskLevel);
    browser.type("textarea-steps", "Durdur, yükselt, başlat");
    browser.type("input-checklist-item", "Yedek alındı");
    browser.click("btn-add-item");
    return this;
  }

  public SystemChangeForm backoutPlan(String text) {
    browser.type("textarea-backout-plan", text);
    return this;
  }

  /** Stays on the form when the record is refused. */
  public void submit() {
    browser.follow("btn-submit");
  }
}
