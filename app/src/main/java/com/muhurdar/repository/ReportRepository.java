package com.muhurdar.repository;

import com.muhurdar.dto.ApprovalPeriod;
import com.muhurdar.dto.DecisionCount;
import com.muhurdar.dto.OutcomeCount;
import com.muhurdar.dto.StatusCount;
import com.muhurdar.model.Change;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Numbers and rows of the reports. All of them are about the same records. */
public interface ReportRepository extends Repository<Change, Long> {

  /** The records of a report: created from the start of the period until before its end. */
  String IN_PERIOD = " c.createdAt >= :start and c.createdAt < :end";

  @Query(
      "select new com.muhurdar.dto.StatusCount(c.status, count(c)) from Change c where"
          + IN_PERIOD
          + " group by c.status")
  List<StatusCount> countByStatus(@Param("start") Instant start, @Param("end") Instant end);

  @Query(
      "select new com.muhurdar.dto.OutcomeCount(c.outcome, count(c)) from Change c"
          + " where c.outcome is not null and"
          + IN_PERIOD
          + " group by c.outcome")
  List<OutcomeCount> countByOutcome(@Param("start") Instant start, @Param("end") Instant end);

  /** Decisions of people, in every revision; steps that nobody decided do not count. */
  @Query(
      "select new com.muhurdar.dto.DecisionCount(s.decision, count(s))"
          + " from ApprovalStep s join s.change c"
          + " where s.decision in (com.muhurdar.model.Decision.APPROVED,"
          + " com.muhurdar.model.Decision.REJECTED) and"
          + IN_PERIOD
          + " group by s.decision")
  List<DecisionCount> countDecisions(@Param("start") Instant start, @Param("end") Instant end);

  /**
   * The records whose present revision has all its approvals. A step added by a raised risk is
   * younger than the submission, so it does not tell when that was.
   */
  @Query(
      "select new com.muhurdar.dto.ApprovalPeriod(c.createdAt,"
          + " min(case when s.addedByRiskRaise = false then s.createdAt end), max(s.decidedAt))"
          + " from ApprovalStep s join s.change c where s.revision = c.revision and"
          + IN_PERIOD
          + " group by c.id, c.createdAt"
          + " having sum(case when s.decision = com.muhurdar.model.Decision.APPROVED"
          + " then 0 else 1 end) = 0"
          + " order by c.createdAt, c.id")
  List<ApprovalPeriod> findApprovalPeriods(
      @Param("start") Instant start, @Param("end") Instant end);

  @Query("select c from Change c join fetch c.requester where" + IN_PERIOD + " order by c.id")
  List<Change> findRecords(@Param("start") Instant start, @Param("end") Instant end);
}
