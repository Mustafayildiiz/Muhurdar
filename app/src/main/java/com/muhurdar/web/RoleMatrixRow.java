package com.muhurdar.web;

import java.util.Arrays;
import java.util.List;

/**
 * One activity of the role matrix in docs/06, with a cell for every role in the order of {@link
 * com.muhurdar.model.Role}. The page only explains the rules; the services enforce them.
 *
 * @param messageKey key of the translated activity
 */
public record RoleMatrixRow(String messageKey, List<Cell> cells) {

  /**
   * Whether a role may do it.
   *
   * @param note number of the footnote that limits it, or null
   */
  public record Cell(boolean allowed, Integer note) {}

  static final int FOOTNOTES = 5;

  /** "+" is allowed, "-" is not, a number is allowed as the footnote says. */
  static final List<RoleMatrixRow> ALL =
      List.of(
          row("dashboard", "+ + + + + +"),
          row("view_record", "4 4 4 5 5 -"),
          row("open_record", "+ + + + - -"),
          row("approve_manager", "- + - - - -"),
          row("approve_owner", "- - + - - -"),
          row("approve_security", "- - - + - -"),
          row("raise_risk", "- + + + - -"),
          row("delegate", "- + + + - -"),
          row("revoke", "1 2 3 + - -"),
          row("audit", "- - - + + -"),
          row("reports", "- - - + + -"),
          row("view_users", "- - - + + +"),
          row("manage_users", "- - - - - +"),
          row("manage_systems", "- - - - - +"));

  private static RoleMatrixRow row(String activity, String cells) {
    return new RoleMatrixRow(
        "roles.matrix." + activity,
        Arrays.stream(cells.split(" ")).map(RoleMatrixRow::cell).toList());
  }

  private static Cell cell(String sign) {
    return switch (sign) {
      case "+" -> new Cell(true, null);
      case "-" -> new Cell(false, null);
      default -> new Cell(true, Integer.valueOf(sign));
    };
  }
}
