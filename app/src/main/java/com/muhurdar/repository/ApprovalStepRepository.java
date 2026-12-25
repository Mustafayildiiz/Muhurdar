package com.muhurdar.repository;

import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, Long> {

  /**
   * Steps whose turn it is and that the user may decide, by the rules of {@code DecisionPolicy}:
   * own steps and the ones of people the user stands in for, but no records of the user (R1) and no
   * chains the user has already decided in (R9).
   */
  String DECIDABLE =
      " where s.decision = com.muhurdar.model.Decision.PENDING and s.revision = c.revision"
          + " and c.status = com.muhurdar.model.ChangeStatus.PENDING_APPROVAL"
          + " and s.requiredRole in :roles and c.requester.id <> :userId"
          + " and not exists (select a.changeId from AccessRequestDetail a"
          + " where a.changeId = c.id and a.targetUser.id = :userId)"
          + " and not exists (select o.id from ApprovalStep o"
          + " where o.change = c and o.revision = s.revision and (o.actedBy.id = :userId"
          + " or o.decision = com.muhurdar.model.Decision.PENDING and o.stepOrder < s.stepOrder))"
          + " and (s.approver.id = :userId or exists (select d.id from Delegation d"
          + " where d.fromUser = s.approver and d.toUser.id = :userId and d.role = s.requiredRole"
          + " and d.startsAt <= :now and d.endsAt > :now))";

  /** The longest waiting step first: since the step before it was decided, or the submission. */
  @Query(
      value =
          "select s from ApprovalStep s join fetch s.change c join fetch c.requester"
              + " join fetch s.approver"
              + DECIDABLE
              + " order by coalesce((select max(p.decidedAt) from ApprovalStep p where p.change = c"
              + " and p.revision = s.revision and p.stepOrder < s.stepOrder), s.createdAt), c.id",
      countQuery = "select count(s) from ApprovalStep s join s.change c" + DECIDABLE)
  Page<ApprovalStep> findDecidable(
      @Param("userId") Long userId,
      @Param("roles") Collection<Role> roles,
      @Param("now") Instant now,
      Pageable pageable);

  @Query("select count(s) from ApprovalStep s join s.change c" + DECIDABLE)
  long countDecidable(
      @Param("userId") Long userId,
      @Param("roles") Collection<Role> roles,
      @Param("now") Instant now);

  List<ApprovalStep> findByChangeIdInOrderByStepOrderAsc(Collection<Long> changeIds);

  List<ApprovalStep> findByChangeIdAndRevisionOrderByStepOrderAsc(Long changeId, int revision);

  @EntityGraph(attributePaths = {"approver", "actedBy"})
  List<ApprovalStep> findByChangeIdOrderByRevisionAscStepOrderAsc(Long changeId);

  /** The records in which somebody has still a step to decide, in the order of their ids. */
  @Query(
      "select distinct s.change.id from ApprovalStep s where s.approver.id = :approverId"
          + " and s.decision = com.muhurdar.model.Decision.PENDING order by s.change.id")
  List<Long> findChangeIdsWaitingFor(@Param("approverId") Long approverId);

  /** The records with an open step nobody could take over from its deactivated approver. */
  @Query(
      "select distinct c.id from ApprovalStep s join s.change c"
          + " where s.decision = com.muhurdar.model.Decision.PENDING and s.revision = c.revision"
          + " and c.status = com.muhurdar.model.ChangeStatus.PENDING_APPROVAL"
          + " and s.approver.active = false order by c.id")
  List<Long> findChangeIdsWithInactiveApprover();

  long countByApproverIdAndDecision(Long approverId, Decision decision);
}
