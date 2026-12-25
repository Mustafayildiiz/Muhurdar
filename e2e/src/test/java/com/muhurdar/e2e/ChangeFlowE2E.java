package com.muhurdar.e2e;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.e2e.page.ChangePage;
import com.muhurdar.e2e.page.SystemChangeForm;
import com.muhurdar.e2e.support.BrowserTestBase;
import com.muhurdar.e2e.support.Language;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A system change from the form to its end, as the people involved see it. */
class ChangeFlowE2E extends BrowserTestBase {

  /** LOW, so its records need two approvals: mgr1 and owner1. */
  private static final String CRM = "Müşteri Yönetimi (CRM)";

  @ParameterizedTest
  @EnumSource(Language.class)
  @Tag("R5")
  void changeWithoutBackoutPlanIsSubmittedOnlyAfterItIsCorrected(Language language) {
    actAs("emp1", language);
    SystemChangeForm form =
        new SystemChangeForm(browser)
            .open()
            .fillWithoutBackoutPlan("CRM bakımı", api.systemId(CRM), "LOW");

    form.submit();

    assertEquals("BACKOUT_PLAN_REQUIRED", browser.text("error-code"));
    assertTrue(browser.shows("error-change-backout"));
    assertEquals("CRM bakımı", browser.find("input-title").getDomProperty("value"));

    form.backoutPlan("Yedekten dön").submit();

    ChangePage change = new ChangePage(browser);
    assertAll(
        () -> assertEquals(language.text("PENDING_APPROVAL"), change.status()),
        () -> assertEquals(language.text("LOW"), change.risk()),
        () -> assertEquals(2, change.steps()),
        () -> assertEquals("CRM bakımı", browser.text("page-title")));
  }

  @ParameterizedTest
  @EnumSource(Language.class)
  @Tag("R3")
  @Tag("R6")
  @Tag("R9")
  void changeWithARaisedRiskIsApprovedImplementedAndClosed(Language language) {
    actAs("emp1", language);
    ChangePage change = submitChange();
    String id = change.id();
    assertFalse(browser.shows("btn-start"));

    actAs("mgr1", language);
    change.openFromInbox(id).approve();

    actAs("owner1", language);
    change.openFromInbox(id).raiseRiskToHigh();
    assertEquals(language.text("HIGH"), change.risk());
    assertEquals(3, change.steps());
    change.approve();
    assertEquals(language.text("PENDING_APPROVAL"), change.status());

    actAs("sec1", language);
    change.openFromInbox(id).approve();
    assertEquals(language.text("APPROVED"), change.status());

    actAs("emp1", language);
    change.openFromList(id).start();
    assertEquals(language.text("IN_PROGRESS"), change.status());
    assertFalse(browser.shows("btn-close"));
    change.recordSuccess("Sorunsuz tamamlandı");
    assertEquals(language.text("IMPLEMENTED"), change.status());
    change.close();
    assertAll(
        () -> assertEquals(language.text("CLOSED"), change.status()),
        () -> assertEquals(language.text("SUCCESS"), change.outcome()),
        () -> assertEquals("Sorunsuz tamamlandı", browser.text("record-result-note")));
  }

  @Test
  @Tag("R4")
  void rejectedChangeIsSubmittedAgainAsItsSecondRevision() {
    actAs("emp1", Language.TR);
    ChangePage change = submitChange();
    String id = change.id();

    actAs("mgr1", Language.TR);
    change.openFromInbox(id).reject("Geri dönüş adımları eksik");

    actAs("emp1", Language.TR);
    change.openFromList(id);
    assertEquals(Language.TR.text("DRAFT"), change.status());
    assertTrue(browser.text("alert-rejected").contains("Geri dönüş adımları eksik"));

    browser.follow("btn-edit");
    new SystemChangeForm(browser).backoutPlan("Durdur, yedekten dön, sına").submit();

    assertAll(
        () -> assertEquals(Language.TR.text("PENDING_APPROVAL"), change.status()),
        () -> assertEquals(2, change.steps()),
        () -> assertEquals("Durdur, yedekten dön, sına", browser.text("record-backout-plan")));
    browser.follow("tab-revisions");
    assertTrue(browser.shows("revision-1"));
    assertTrue(browser.shows("revision-2"));
  }

  private ChangePage submitChange() {
    new SystemChangeForm(browser)
        .open()
        .fillWithoutBackoutPlan("CRM bakımı", api.systemId(CRM), "LOW")
        .backoutPlan("Yedekten dön")
        .submit();
    return new ChangePage(browser);
  }
}
