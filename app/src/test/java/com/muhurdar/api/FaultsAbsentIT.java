package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

/** Outside the fault lab none of its faults can be triggered. */
@ActiveProfiles("test")
class FaultsAbsentIT extends FaultAttacks {

  @Test
  void faultLabDoesNotExist() {
    assertFalse(context.containsBean("faultLab"));
  }

  @Test
  @Tag("R1")
  void delegateCannotApproveAnOwnRecord() throws Exception {
    assertRefused(403, "SELF_APPROVAL_FORBIDDEN", approveOwnRecordAsDelegate());
  }

  @Test
  @Tag("R2")
  void nobodyApprovesBeforeTheirTurn() throws Exception {
    assertRefused(409, "NOT_YOUR_TURN", approveBeforeOnesTurn());
  }

  @Test
  @Tag("R4")
  void editedRecordLosesItsApprovals() throws Exception {
    assertRefused(409, "APPROVALS_INCOMPLETE", startWithApprovalsOfOldContent());
  }

  @Test
  @Tag("R8")
  void secondOfTwoConflictingRequestsGrantsNothing() throws Exception {
    assertEquals(
        "FAILED_ROLLED_BACK",
        ok(grantConflictingPermissionsOfTwoOpenRequests()).get("outcome").asString());
  }

  @Test
  @Tag("R10")
  void expiredDelegationIsRefused() throws Exception {
    assertRefused(403, "DELEGATION_EXPIRED", approveWithAnExpiredDelegation());
  }
}
