package com.muhurdar.e2e.page;

import com.muhurdar.e2e.support.Browser;

/** Page of a record with the acts that its present state offers to the user. */
public final class ChangePage {

  private final Browser browser;

  public ChangePage(Browser browser) {
    this.browser = browser;
  }

  /** An approver gets to the record through the approval inbox. */
  public ChangePage openFromInbox(String id) {
    browser.follow("nav-approvals");
    browser.follow("link-approval-" + id);
    return this;
  }

  public ChangePage openFromList(String id) {
    browser.follow("nav-changes");
    browser.follow("link-change-" + id);
    return this;
  }

  public String id() {
    browser.find("record-no");
    return browser.path().replaceFirst("^/changes/(\\d+).*$", "$1");
  }

  public String status() {
    return browser.text("badge-status");
  }

  public String risk() {
    return browser.text("badge-risk");
  }

  public String outcome() {
    return browser.text("badge-outcome");
  }

  /** Number of steps in the chain of the present revision. */
  public int steps() {
    browser.find("card-timeline");
    return (int)
        browser.testIds("approval-step-").stream()
            .filter(id -> id.matches("approval-step-\\d+"))
            .count();
  }

  public void approve() {
    browser.click("btn-approve");
    browser.type("textarea-approve-comment", "Uygun");
    browser.follow("btn-approve-confirm");
  }

  public void reject(String reason) {
    browser.click("btn-reject");
    browser.type("input-reject-reason", reason);
    browser.follow("btn-reject-confirm");
  }

  public void raiseRiskToHigh() {
    browser.click("btn-raise-risk");
    browser.select("select-new-risk", "HIGH");
    browser.find("alert-raise-risk-security");
    browser.follow("btn-raise-risk-confirm");
  }

  public void start() {
    browser.follow("btn-start");
  }

  public void recordSuccess(String note) {
    browser.click("btn-result");
    browser.click("radio-outcome-success");
    browser.type("input-result-note", note);
    browser.follow("btn-result-confirm");
  }

  public void close() {
    browser.follow("btn-close");
  }
}
