package com.muhurdar.service;

/**
 * Published inside the transaction that makes a submitted record the draft of a new revision, so
 * that its requester can be told.
 */
public record ChangeReturnedToDraftEvent(Long changeId, Reason reason) {

  /** The reasons of docs/13-audit-events.md. */
  public enum Reason {
    REJECTED,
    EDITED_AFTER_APPROVAL,
    RISK_RAISED_DURATION
  }
}
