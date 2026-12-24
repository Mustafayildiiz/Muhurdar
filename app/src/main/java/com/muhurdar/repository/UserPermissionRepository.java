package com.muhurdar.repository;

import com.muhurdar.model.UserPermission;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPermissionRepository extends JpaRepository<UserPermission, Long> {

  @EntityGraph(attributePaths = "permission")
  List<UserPermission> findByUserId(Long userId);

  List<UserPermission> findByUserIdAndRevokedAtIsNull(Long userId);

  @EntityGraph(attributePaths = "permission")
  List<UserPermission> findByUserIdAndRevokedAtIsNullAndValidUntilAfter(Long userId, Instant now);

  List<UserPermission> findByRevokedAtIsNullAndValidUntilBefore(Instant now);
}
