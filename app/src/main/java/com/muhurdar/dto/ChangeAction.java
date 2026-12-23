package com.muhurdar.dto;

/** What a user may do with a record at the moment (docs/11-api-contract.md, allowedActions). */
public enum ChangeAction {
  EDIT,
  SUBMIT,
  CANCEL,
  APPROVE,
  REJECT,
  RAISE_RISK,
  START,
  RECORD_RESULT,
  CLOSE,
  REVOKE_PERMISSION
}
