package com.muhurdar.web;

import com.muhurdar.model.Role;
import com.muhurdar.service.UserAdminService;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Read-only role matrix; roles are assigned in the user form (docs/05, screen 12). */
@Controller
@RequestMapping("/admin/roles")
public class RoleAdminController {

  /** Heading of a role with the number of its users. */
  public record RoleColumn(Role role, RoleView view, long users) {}

  private final UserAdminService userAdminService;

  public RoleAdminController(UserAdminService userAdminService) {
    this.userAdminService = userAdminService;
  }

  @GetMapping
  public String matrix(Model model) {
    Map<Role, Long> users = userAdminService.countByRole();
    model.addAttribute(
        "columns",
        Arrays.stream(Role.values())
            .map(role -> new RoleColumn(role, RoleView.of(role), users.get(role)))
            .toList());
    model.addAttribute("rows", RoleMatrixRow.ALL);
    model.addAttribute(
        "footnotes", IntStream.rangeClosed(1, RoleMatrixRow.FOOTNOTES).boxed().toList());
    return "admin/roles";
  }
}
