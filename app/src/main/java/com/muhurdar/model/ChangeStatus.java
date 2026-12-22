package com.muhurdar.model;

/** Lifecycle status of a change record. */
public enum ChangeStatus {
  DRAFT,
  PENDING_APPROVAL,
  APPROVED,
  IN_PROGRESS,
  IMPLEMENTED,
  CLOSED,
  CANCELLED
}
