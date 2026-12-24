package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.model.Role;
import com.muhurdar.model.Theme;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShellViewTest {

  @ParameterizedTest
  @CsvSource({"Can Yılmaz,CY", "Ayşe Nur Şahin,AŞ", "İrem,İ", "'  Ece   Polat ',EP"})
  void initialsComeFromFirstAndLastName(String fullName, String initials) {
    assertEquals(initials, shell(fullName, Role.EMPLOYEE).initials());
  }

  @Test
  void severalRolesSeeTheUnionOfTheirMenusOnce() {
    ShellView shell = shell("Can Yılmaz", Role.AUDITOR, Role.ADMIN);

    assertEquals(
        List.of("nav-dashboard", "nav-notifications", "nav-reports", "nav-audit"),
        shell.mainItems().stream().map(NavigationItem::getTestId).toList());
    assertEquals(
        List.of("nav-users", "nav-roles", "nav-systems", "nav-sod"),
        shell.administrationItems().stream().map(NavigationItem::getTestId).toList());
  }

  @Test
  void roleNamesDoNotDependOnTheTurkishLocale() {
    Locale previous = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr"));
    try {
      assertEquals("admin", RoleView.of(Role.ADMIN).slug());
      assertEquals("role.security", RoleView.of(Role.SECURITY).messageKey());
      assertEquals("system-owner", RoleView.of(Role.SYSTEM_OWNER).slug());
      assertEquals("light", WebModelAdvice.themeName(Theme.LIGHT));
    } finally {
      Locale.setDefault(previous);
    }
  }

  private static ShellView shell(String fullName, Role... roles) {
    return ShellView.of(
        new UserProfileResponse(1L, "user", fullName, List.of(roles), "tr", Theme.SYSTEM, false),
        0,
        new NotificationBell(0, List.of()));
  }
}
