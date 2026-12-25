package com.muhurdar.repository;

import com.muhurdar.dto.OutcomeCount;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for change, access request and access revoke records. */
public interface ChangeRepository
    extends JpaRepository<Change, Long>, JpaSpecificationExecutor<Change> {

  List<Change> findByRequesterId(Long requesterId);

  List<Change> findByStatus(ChangeStatus status);

  @Override
  @EntityGraph(attributePaths = "requester")
  Page<Change> findAll(Specification<Change> filter, Pageable pageable);

  /** How many records got their result at or after a time, by outcome. */
  @Query(
      "select new com.muhurdar.dto.OutcomeCount(c.outcome, count(c)) from Change c"
          + " where c.outcome is not null and exists (select a.id from AuditLog a"
          + " where a.entityType = 'CHANGE' and a.entityId = c.id"
          + " and a.action = com.muhurdar.model.AuditAction.RESULT_RECORDED"
          + " and a.createdAt >= :from)"
          + " group by c.outcome")
  List<OutcomeCount> countOutcomesRecordedSince(@Param("from") Instant from);

  /**
   * Locks the row, so that a parallel edit waits and then finds the new version instead of failing
   * at the end of its transaction.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Change c where c.id = :id")
  Optional<Change> findByIdForUpdate(@Param("id") Long id);
}
