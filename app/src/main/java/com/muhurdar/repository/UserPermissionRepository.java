package com.muhurdar.repository;

import com.muhurdar.model.UserPermission;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserPermissionRepository extends JpaRepository<UserPermission, Long> {

  @EntityGraph(attributePaths = "permission")
  List<UserPermission> findByUserId(Long userId);

  List<UserPermission> findByUserIdAndRevokedAtIsNull(Long userId);

  @EntityGraph(attributePaths = "permission")
  List<UserPermission> findByUserIdAndRevokedAtIsNullAndValidUntilAfter(Long userId, Instant now);

  /** The permission that an access request has led to. */
  Optional<UserPermission> findByGrantedByChangeId(Long changeId);

  /**
   * Like {@code findById}, but nobody else can change the permission until the transaction ends.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from UserPermission p where p.id = :id")
  Optional<UserPermission> findByIdForUpdate(@Param("id") Long id);

  /** Permissions that are over without anybody having recorded it; the rows are locked. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select p from UserPermission p where p.revokedAt is null and p.expiredAt is null"
          + " and p.validUntil <= :now order by p.id")
  List<UserPermission> findUnrecordedExpired(@Param("now") Instant now);
}
