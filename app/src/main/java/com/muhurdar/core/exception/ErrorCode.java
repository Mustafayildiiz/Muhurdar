package com.muhurdar.core.exception;

import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * Catalog of business and technical error codes. Mirrors docs/12-error-codes.md one to one: adding
 * a code here requires updating that catalog and both message files.
 */
public enum ErrorCode {

  // General
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed"),
  UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Unauthenticated"),
  ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access denied"),
  NOT_FOUND(HttpStatus.NOT_FOUND, "Not found"),
  CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "Concurrent modification"),
  INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "Invalid state transition"),
  TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error"),

  // Identity and user
  USER_INACTIVE(HttpStatus.FORBIDDEN, "User inactive"),
  ACCOUNT_LOCKED(HttpStatus.LOCKED, "Account locked"),
  WEAK_PASSWORD(HttpStatus.UNPROCESSABLE_CONTENT, "Weak password"),
  USERNAME_TAKEN(HttpStatus.CONFLICT, "Username taken"),
  MANAGER_CYCLE(HttpStatus.UNPROCESSABLE_CONTENT, "Manager hierarchy cycle"),
  ADMIN_SELF_APPROVER_ROLE(HttpStatus.UNPROCESSABLE_CONTENT, "Admin self approver role forbidden"),
  DEMO_ACCOUNT_LOCKED(HttpStatus.FORBIDDEN, "Demo account locked"),

  // Record and approval (rules R1-R11)
  SELF_APPROVAL_FORBIDDEN(HttpStatus.FORBIDDEN, "Self approval forbidden"),
  NOT_YOUR_TURN(HttpStatus.CONFLICT, "Not your turn"),
  NOT_STEP_APPROVER(HttpStatus.FORBIDDEN, "Not step approver"),
  APPROVALS_INCOMPLETE(HttpStatus.CONFLICT, "Approvals incomplete"),
  BACKOUT_PLAN_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Backout plan required"),
  CHECKLIST_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Checklist required"),
  OUTCOME_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Outcome required"),
  SOD_CONFLICT(HttpStatus.CONFLICT, "Segregation of duties conflict"),
  DUPLICATE_APPROVER(HttpStatus.CONFLICT, "Duplicate approver"),
  APPROVER_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT, "Approver not found"),
  DELEGATION_EXPIRED(HttpStatus.FORBIDDEN, "Delegation expired"),
  PERMISSION_EXPIRED(HttpStatus.FORBIDDEN, "Permission expired"),
  DURATION_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_CONTENT, "Duration limit exceeded"),
  RISK_BELOW_FLOOR(HttpStatus.UNPROCESSABLE_CONTENT, "Risk below floor"),
  RISK_DOWNGRADE_FORBIDDEN(HttpStatus.UNPROCESSABLE_CONTENT, "Risk downgrade forbidden"),
  PENDING_EDIT_FORBIDDEN(HttpStatus.CONFLICT, "Pending edit forbidden"),
  CANCEL_FORBIDDEN(HttpStatus.FORBIDDEN, "Cancel forbidden"),
  REJECT_COMMENT_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Reject comment required"),
  PLANNED_AT_IN_PAST(HttpStatus.UNPROCESSABLE_CONTENT, "Planned date in past"),
  TARGET_SYSTEM_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT, "Target system not found"),
  PERMISSION_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT, "Permission not found"),

  // Delegation and permission revocation
  DELEGATION_INVALID_ROLE(HttpStatus.UNPROCESSABLE_CONTENT, "Delegation invalid role"),
  DELEGATION_TOO_LONG(HttpStatus.UNPROCESSABLE_CONTENT, "Delegation too long"),
  DELEGATION_SELF(HttpStatus.UNPROCESSABLE_CONTENT, "Self delegation forbidden"),
  DELEGATION_OVERLAP(HttpStatus.CONFLICT, "Delegation overlap"),
  REVOKE_FORBIDDEN(HttpStatus.FORBIDDEN, "Revoke forbidden"),
  PERMISSION_ALREADY_REVOKED(HttpStatus.CONFLICT, "Permission already revoked");

  private final HttpStatus httpStatus;
  private final String title;

  ErrorCode(HttpStatus httpStatus, String title) {
    this.httpStatus = httpStatus;
    this.title = title;
  }

  public HttpStatus getHttpStatus() {
    return httpStatus;
  }

  /** English title used as the ProblemDetail title and as the default message. */
  public String getTitle() {
    return title;
  }

  /** Message key of the form {@code error.<lowercase code>}. */
  public String getMessageKey() {
    return "error." + name().toLowerCase(Locale.ROOT);
  }
}
