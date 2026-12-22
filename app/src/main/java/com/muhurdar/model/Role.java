package com.muhurdar.model;

/** Application roles defined in docs/06-authentication-authorization.md. */
public enum Role {
  EMPLOYEE,
  MANAGER,
  SYSTEM_OWNER,
  SECURITY,
  AUDITOR,
  ADMIN;

  public boolean isApproverRole() {
    return this == MANAGER || this == SYSTEM_OWNER || this == SECURITY;
  }
}
