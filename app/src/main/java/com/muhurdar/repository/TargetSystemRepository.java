package com.muhurdar.repository;

import com.muhurdar.model.TargetSystem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TargetSystemRepository extends JpaRepository<TargetSystem, Long> {

  Optional<TargetSystem> findByName(String name);

  @EntityGraph(attributePaths = "owner")
  @Query("select s from TargetSystem s")
  List<TargetSystem> findAllWithOwner();

  /** Locks the row so that parallel changes keep each other's fields and audit values. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from TargetSystem s where s.id = :id")
  Optional<TargetSystem> findByIdForUpdate(@Param("id") Long id);
}
