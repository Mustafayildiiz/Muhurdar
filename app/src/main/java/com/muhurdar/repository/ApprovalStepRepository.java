package com.muhurdar.repository;

import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Decision;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, Long> {

  List<ApprovalStep> findByChangeIdAndRevisionOrderByStepOrderAsc(Long changeId, int revision);

  @EntityGraph(attributePaths = {"approver", "actedBy"})
  List<ApprovalStep> findByChangeIdOrderByRevisionAscStepOrderAsc(Long changeId);

  List<ApprovalStep> findByApproverIdAndDecision(Long approverId, Decision decision);

  long countByApproverIdAndDecision(Long approverId, Decision decision);
}
