package com.muhurdar.web;

import com.muhurdar.dto.UserCreateRequest;
import com.muhurdar.dto.UserEditData;
import com.muhurdar.dto.UserRef;
import com.muhurdar.dto.UserUpdateRequest;
import com.muhurdar.model.Role;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Input of the user form. The edit form sends only the name, manager and status, because the API
 * offers no change of the username and language, and roles are assigned separately.
 *
 * @param managerId {@link #NO_MANAGER} for the top of the hierarchy, null while nothing is chosen
 */
public record UserForm(
    String fullName,
    String username,
    String password,
    @NotNull Long managerId,
    Set<Role> roles,
    String locale,
    Boolean active) {

  /** Value of the option "no manager", so that leaving out the manager is a deliberate choice. */
  public static final long NO_MANAGER = 0L;

  public UserForm {
    roles = roles == null ? Set.of() : Set.copyOf(roles);
  }

  static UserForm empty() {
    return new UserForm(null, null, null, null, Set.of(Role.EMPLOYEE), "tr", true);
  }

  static UserForm of(UserEditData data) {
    return new UserForm(
        data.user().fullName(),
        data.user().username(),
        null,
        data.user().manager() == null ? NO_MANAGER : data.user().manager().id(),
        Set.copyOf(data.user().roles()),
        data.locale(),
        data.user().active());
  }

  /** The input again after an error, on top of the values the edit form does not send. */
  UserForm withUnsentValuesOf(UserEditData data) {
    return new UserForm(
        fullName,
        data.user().username(),
        null,
        managerId,
        Set.copyOf(data.user().roles()),
        data.locale(),
        active);
  }

  /**
   * Forgets a manager that is not on offer. Otherwise the browser would show the first option, "no
   * manager", and saving again would remove the manager unnoticed.
   */
  UserForm withManagerFrom(List<UserRef> managers) {
    boolean offered =
        managerId == null
            || managerId == NO_MANAGER
            || managers.stream().anyMatch(manager -> manager.id().equals(managerId));
    return offered ? this : new UserForm(fullName, username, password, null, roles, locale, active);
  }

  UserCreateRequest toCreateRequest() {
    return new UserCreateRequest(username, fullName, password, chosenManager(), roles, locale);
  }

  UserUpdateRequest toUpdateRequest() {
    return new UserUpdateRequest(fullName, Optional.ofNullable(chosenManager()), active, null);
  }

  private Long chosenManager() {
    return managerId != null && managerId == NO_MANAGER ? null : managerId;
  }
}
