package com.muhurdar.web;

import com.muhurdar.model.Role;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Demo accounts offered on the login page, one per role (docs/14). The password is public by design
 * (docs/06) and reaches the page only in the demo profile.
 */
@Component
@Profile("demo")
public class DemoLoginPanel {

  private static final List<Account> ACCOUNTS =
      List.of(
          new Account(RoleView.of(Role.EMPLOYEE), "emp1"),
          new Account(RoleView.of(Role.MANAGER), "mgr1"),
          new Account(RoleView.of(Role.SYSTEM_OWNER), "owner1"),
          new Account(RoleView.of(Role.SECURITY), "sec1"),
          new Account(RoleView.of(Role.AUDITOR), "auditor1"),
          new Account(RoleView.of(Role.ADMIN), "admin1"));

  private final String password;

  public DemoLoginPanel(@Value("${muhurdar.demo.password:}") String password) {
    this.password = password;
  }

  public String getPassword() {
    return password;
  }

  public List<Account> getAccounts() {
    return ACCOUNTS;
  }

  /** One card of the panel. */
  public record Account(RoleView role, String username) {}
}
