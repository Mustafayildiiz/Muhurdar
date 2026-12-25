package com.muhurdar.e2e;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.e2e.page.AccessRequestForm;
import com.muhurdar.e2e.page.ChangePage;
import com.muhurdar.e2e.support.BrowserTestBase;
import com.muhurdar.e2e.support.Language;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A permission from the request to its revocation. */
class AccessFlowE2E extends BrowserTestBase {

  private static final String PERMISSION = "CRM.CUSTOMER_EDIT";
  private static final Language TR = Language.TR;

  @Test
  @Tag("R3")
  @Tag("R10")
  void approvedPermissionIsGrantedAndRevokedFromTheDashboard() {
    actAs("emp2", TR);
    // Five days, because the dashboard shows what ends within a week.
    ChangePage request =
        new AccessRequestForm(browser)
            .open()
            .submit(api.userId("emp2"), api.permissionId(PERMISSION), 5, "LOW");
    assertEquals(TR.text("PENDING_APPROVAL"), request.status());
    String id = request.id();
    browser.follow("nav-dashboard");
    assertEquals(List.of(), rowsOfThePermission());

    actAs("mgr2", TR);
    request.openFromInbox(id).approve();
    actAs("owner1", TR);
    request.openFromInbox(id).approve();
    assertAll(
        () -> assertEquals(TR.text("CLOSED"), request.status()),
        () -> assertEquals(TR.text("SUCCESS"), request.outcome()));

    actAs("emp2", TR);
    List<String> rows = rowsOfThePermission();
    assertEquals(1, rows.size());
    browser.click(rows.getFirst().replace("row-permission-", "btn-revoke-permission-"));
    assertEquals(PERMISSION, browser.text("revoke-permission"));
    browser.type("input-revoke-reason", "Artık gerekmiyor");
    browser.follow("btn-revoke-confirm");

    // The user stays on the dashboard; the revocation is a record of its own.
    String confirmation = browser.text("toast-success");
    assertTrue(confirmation.contains(PERMISSION), confirmation);
    assertEquals(List.of(), rowsOfThePermission());
    browser.follow("nav-changes");
    assertTrue(
        browser.testIds("link-change-").stream()
            .anyMatch(link -> browser.text(link).startsWith("RVK-")));
  }

  private List<String> rowsOfThePermission() {
    browser.find("card-expiring-permissions");
    return browser.testIds("row-permission-").stream()
        .filter(row -> browser.text(row).contains(PERMISSION))
        .toList();
  }
}
