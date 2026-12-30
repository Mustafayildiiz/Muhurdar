package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

/**
 * In the fault lab every attack succeeds, so {@link FaultsAbsentIT} really tries what the faults
 * allow. The tests have no rule as a tag: they show broken rules, not kept ones.
 */
@ActiveProfiles("faultlab")
class FaultLabIT extends FaultAttacks {

  @Test
  void delegateApprovesAnOwnRecord() throws Exception {
    ok(approveOwnRecordAsDelegate());
  }

  @Test
  void laterApproverDoesNotWait() throws Exception {
    ok(approveBeforeOnesTurn());
  }

  @Test
  void editedRecordKeepsItsApprovals() throws Exception {
    assertEquals("IN_PROGRESS", ok(startWithApprovalsOfOldContent()).get("status").asString());
  }

  @Test
  void bothConflictingRequestsAreGranted() throws Exception {
    assertEquals(
        "SUCCESS", ok(grantConflictingPermissionsOfTwoOpenRequests()).get("outcome").asString());
  }

  @Test
  void expiredDelegationIsAccepted() throws Exception {
    ok(approveWithAnExpiredDelegation());
  }
}
