package com.muhurdar.web;

import com.muhurdar.model.Role;
import java.nio.charset.StandardCharsets;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** Filters of the user list as they appear in the address; every value may be missing. */
public record UserListFilter(String q, Role role, Boolean active) {

  boolean isSet() {
    return StringUtils.hasText(q) || role != null || active != null;
  }

  /** Address of the list with these filters, already encoded. */
  String listUrl() {
    UriComponentsBuilder url = UriComponentsBuilder.fromPath(UserAdminController.LIST_PATH);
    if (StringUtils.hasText(q)) {
      url.queryParam("q", UriUtils.encode(q, StandardCharsets.UTF_8));
    }
    if (role != null) {
      url.queryParam("role", role);
    }
    if (active != null) {
      url.queryParam("active", active);
    }
    return url.build(true).toUriString();
  }
}
